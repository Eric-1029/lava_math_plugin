// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import android.app.Service
import android.content.Intent
import android.os.*
import android.system.Os
import android.system.OsConstants
import com.lavacrafter.plugin.api.*
import com.lavacrafter.plugin.math.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.CancellationException
import java.util.concurrent.RejectedExecutionException

class MathPluginService : Service() {
    private val io = Executors.newSingleThreadExecutor()
    private val sessions = ConcurrentHashMap<String, Session>()
    @Volatile private var destroyed = false

    private inner class Session(val id: String, val events: IMathEvents) {
        @Volatile var generation = -1L
        @Volatile var closed = false
        var pending: Request? = null
        var scheduled = false
        val death = IBinder.DeathRecipient { close(id) }
    }
    private data class Request(val generation: Long, val revision: Long, val expression: String,
        val minX: Double, val maxX: Double, val minY: Double, val maxY: Double, val count: Int,
        val output: ParcelFileDescriptor)

    private val binder = object : ILavaPlugin.Stub() {
        override fun negotiate(major: Int, minor: Int): Int {
            caller()
            return if (major == PluginProtocol.MAJOR && minor >= 0) PluginProtocol.MINOR else -1
        }
        override fun getCapability(id: String, major: Int, minor: Int): IBinder? {
            caller()
            return if (id == MathProtocol.CAPABILITY && major == MathProtocol.MAJOR && minor in 0..MathProtocol.MINOR) mathBinder else null
        }
    }
    private val mathBinder = object : IMathPlugin.Stub() {
        override fun openSession(id: String, events: IMathEvents) {
            caller()
            synchronized(sessions) {
                if (destroyed || id.length !in 1..80 || sessions.containsKey(id) || sessions.size >= 4) {
                    runCatching { events.onError(id, "SESSION", "Invalid, duplicate or excessive session") }
                    return
                }
                val session = Session(id, events)
                try {
                    events.asBinder().linkToDeath(session.death, 0)
                    sessions[id] = session
                    events.onOpened(id, Process.myPid(), MathCurveSampler.ENGINE)
                } catch (_: RemoteException) { close(id) }
            }
        }
        override fun evaluate(id: String, generation: Long, sourceRevision: Long, expression: String,
            minX: Double, maxX: Double, minY: Double, maxY: Double, sampleCount: Int, output: ParcelFileDescriptor) {
            caller()
            val session = sessions[id]
            if (session == null) { output.close(); return }
            synchronized(session) {
                if (session.closed || generation <= session.generation) { output.close(); return }
                session.generation = generation
                session.pending?.output?.close()
                session.pending = Request(generation, sourceRevision, expression, minX, maxX, minY, maxY, sampleCount, output)
                if (session.scheduled) return
                session.scheduled = true
                try { io.execute { drain(session) } }
                catch (_: RejectedExecutionException) {
                    session.scheduled = false
                    session.pending?.output?.close(); session.pending = null
                }
            }
        }
        override fun cancel(id: String, generation: Long) {
            caller()
            sessions[id]?.let { session -> synchronized(session) {
                if (generation < session.generation) return
                session.generation = generation
                session.pending?.output?.close(); session.pending = null
            } }
        }
        override fun closeSession(id: String) { caller(); close(id) }
    }
    private fun caller() = PeerIdentity.requireCaller(this, HostConfig.HOST_PACKAGE)
    private fun drain(session: Session) {
        while (true) {
            val request = synchronized(session) {
                session.pending.also {
                    session.pending = null
                    if (it == null) session.scheduled = false
                }
            } ?: return
            var error = ""
            try {
                require(OsConstants.S_ISREG(Os.fstat(request.output.fileDescriptor).st_mode)) { "Output must be a regular host file" }
                require(request.expression.length <= MathProtocol.MAX_EXPRESSION_CHARS && request.revision >= 0)
                val batch = MathCurveSampler.sample(request.expression, request.revision, request.minX,
                    request.maxX, request.minY, request.maxY, request.count) {
                    session.closed || session.generation != request.generation
                }
                ParcelFileDescriptor.AutoCloseOutputStream(request.output).use(batch::write)
            } catch (_: CancellationException) {
                error = "CANCELED"
            } catch (failure: Exception) {
                error = failure.message ?: failure.javaClass.simpleName
            } finally { runCatching { request.output.close() } }
            if (!session.closed && session.generation == request.generation) {
                runCatching { session.events.onEvaluated(session.id, request.generation, error) }
            }
        }
    }
    private fun close(id: String) {
        sessions.remove(id)?.let { session ->
            synchronized(session) {
                session.closed = true
                session.pending?.output?.close(); session.pending = null
            }
            runCatching { session.events.asBinder().unlinkToDeath(session.death, 0) }
        }
    }
    override fun onBind(intent: Intent): IBinder = binder
    override fun onDestroy() {
        synchronized(sessions) {
            destroyed = true
            sessions.keys.toList().forEach(::close)
        }
        io.shutdown()
        super.onDestroy()
    }
}
