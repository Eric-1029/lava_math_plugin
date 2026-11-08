// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import android.app.Service
import android.content.Intent
import android.os.*
import com.lavacrafter.plugin.api.*
import com.lavacrafter.plugin.api.poc.PocMathDocument
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.RejectedExecutionException

class MathPluginService : Service() {
    private val io = Executors.newSingleThreadExecutor()
    private val sessions = ConcurrentHashMap<String, Session>()
    @Volatile private var negotiated = false
    @Volatile private var destroyed = false

    private inner class Session(val id: String, @Volatile var revision: Long,
        val host: IHostBridge, val events: IPluginEvents) {
        @Volatile var generation = -1L
        @Volatile var closed = false
        val pending = AtomicReference<SamplingRequest?>()
        val scheduled = AtomicBoolean(false)
        val death = IBinder.DeathRecipient { close(id) }
    }

    private data class SamplingRequest(val generation: Long, val revision: Long, val draft: ParcelFileDescriptor,
        val minX: Double, val maxX: Double, val minY: Double, val maxY: Double, val count: Int)

    private val binder = object : ILavaPlugin.Stub() {
        override fun negotiate(major: Int, minor: Int): Int {
            caller()
            if (major != PluginProtocol.MAJOR || minor < 0) return -1
            negotiated = true
            return PluginProtocol.MINOR
        }

        override fun openSession(id: String, source: ParcelFileDescriptor, revision: Long,
            host: IHostBridge, events: IPluginEvents) {
            caller()
            if (!negotiated || id.length !in 1..80 || revision < 0) {
                source.close()
                runCatching { events.onError(id, "PROTOCOL", "Handshake required") }
                return
            }
            io.execute {
                runCatching {
                    read(source)
                    check(!destroyed) { "Service closed" }
                    close(id)
                    check(sessions.size < 4) { "Session budget exceeded" }
                    val session = Session(id, revision, host, events)
                    host.asBinder().linkToDeath(session.death, 0)
                    sessions[id] = session
                    events.onOpened(id, revision, Process.myPid(), MathCurveSampler.ENGINE)
                }.onFailure { runCatching { events.onError(id, "DOCUMENT", it.message.orEmpty()) } }
            }
        }

        override fun evaluate(id: String, generation: Long, sourceRevision: Long, draft: ParcelFileDescriptor,
            minX: Double, maxX: Double, minY: Double, maxY: Double, sampleCount: Int) {
            caller()
            val session = sessions[id]
            if (session == null || generation < session.generation) { draft.close(); return }
            synchronized(session) {
                if (session.closed || sessions[id] !== session || generation < session.generation) { draft.close(); return }
                session.generation = generation
                session.pending.getAndSet(SamplingRequest(generation, sourceRevision, draft,
                    minX, maxX, minY, maxY, sampleCount))?.draft?.close()
            }
            schedule(session)
        }

        override fun requestSave(id: String, requestId: Long, draft: ParcelFileDescriptor) {
            caller()
            val session = sessions[id]
            if (session == null) { draft.close(); return }
            io.execute {
                val result = runCatching {
                    val document = read(draft)
                    check(sessions[id] === session) { "Session closed" }
                    val bytes = document.encode()
                    val base = session.revision
                    val fd = session.host.beginWrite(id, base, requestId)
                    ParcelFileDescriptor.AutoCloseOutputStream(fd).use { it.write(bytes) }
                    val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
                        .joinToString("") { "%02x".format(it.toInt() and 255) }
                    session.host.finishWrite(id, base, requestId, bytes.size, hash)
                }
                result.onSuccess {
                    session.revision = it
                    runCatching { session.events.onSaveResult(id, requestId, it, "") }
                }.onFailure {
                    runCatching { session.events.onSaveResult(id, requestId, session.revision, it.message.orEmpty()) }
                }
            }
        }

        override fun closeSession(id: String) { caller(); close(id) }
    }

    private fun caller() = PeerIdentity.requireCaller(this, PluginProtocol.HOST_PACKAGE)
    private fun read(fd: ParcelFileDescriptor): PocMathDocument =
        ParcelFileDescriptor.AutoCloseInputStream(fd).use { PocMathDocument.decode(PocMathDocument.readBytes(it)) }

    private fun schedule(session: Session) {
        if (session.closed) return
        if (!session.scheduled.compareAndSet(false, true)) return
        try { io.execute {
            try {
                while (true) {
                    val request = session.pending.getAndSet(null) ?: break
                    compute(session, request)
                }
            } finally {
                session.scheduled.set(false)
                if (!session.closed && session.pending.get() != null) schedule(session)
            }
        } } catch (_: RejectedExecutionException) {
            session.scheduled.set(false)
            session.pending.getAndSet(null)?.draft?.close()
        }
    }

    private fun compute(session: Session, request: SamplingRequest) {
        var resultFile: File? = null
        try {
            val document = read(request.draft)
            val batch = MathCurveSampler.sample(document.expression, request.revision,
                request.minX, request.maxX, request.minY, request.maxY, request.count) {
                sessions[session.id] !== session || session.generation != request.generation
            }
            resultFile = File.createTempFile("math-samples-", ".bin", cacheDir)
            resultFile.outputStream().use(batch::write)
            if (sessions[session.id] === session && session.generation == request.generation) {
                ParcelFileDescriptor.open(resultFile, ParcelFileDescriptor.MODE_READ_ONLY).use {
                    session.events.onEvaluated(session.id, request.generation, it, "")
                }
            }
        } catch (_: CancellationException) {
        } catch (error: Exception) {
            runCatching { session.events.onEvaluated(session.id, request.generation, null, error.message.orEmpty()) }
        } finally { resultFile?.delete() }
    }
    private fun close(id: String) {
        sessions.remove(id)?.let {
            synchronized(it) {
                it.closed = true
                it.pending.getAndSet(null)?.draft?.close()
            }
            runCatching { it.host.asBinder().unlinkToDeath(it.death, 0) }
        }
    }
    override fun onBind(intent: Intent): IBinder = binder
    override fun onDestroy() {
        destroyed = true
        sessions.keys.toList().forEach(::close)
        io.shutdown()
        super.onDestroy()
    }
}
