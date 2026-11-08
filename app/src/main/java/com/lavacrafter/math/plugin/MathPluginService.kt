// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import android.app.Service
import android.content.Intent
import android.os.*
import com.lavacrafter.plugin.api.*
import com.lavacrafter.plugin.api.poc.PocMathDocument
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import net.objecthunter.exp4j.ExpressionBuilder

class MathPluginService : Service() {
    private val io = Executors.newSingleThreadExecutor()
    private val sessions = ConcurrentHashMap<String, Session>()
    @Volatile private var negotiated = false

    private inner class Session(val id: String, @Volatile var revision: Long,
        val host: IHostBridge, val events: IPluginEvents) {
        @Volatile var generation = -1L
        val death = IBinder.DeathRecipient { close(id) }
    }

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
                    close(id)
                    val session = Session(id, revision, host, events)
                    host.asBinder().linkToDeath(session.death, 0)
                    sessions[id] = session
                    events.onOpened(id, revision, Process.myPid())
                }.onFailure { runCatching { events.onError(id, "DOCUMENT", it.message.orEmpty()) } }
            }
        }

        override fun evaluate(id: String, generation: Long, draft: ParcelFileDescriptor,
            minX: Double, maxX: Double, sampleCount: Int) {
            caller()
            val session = sessions[id]
            if (session == null || generation < session.generation) { draft.close(); return }
            session.generation = generation
            io.execute {
                var resultFile: File? = null
                try {
                    val document = read(draft)
                    require(minX.isFinite() && maxX.isFinite() && minX < maxX && maxX - minX <= 1e6)
                    require(kotlin.math.abs(minX) <= 1e6 && kotlin.math.abs(maxX) <= 1e6)
                    require(sampleCount in 2..PluginProtocol.MAX_SAMPLES)
                    val expression = ExpressionBuilder(document.expression).variable("x").build()
                    resultFile = File.createTempFile("math-samples-", ".bin", cacheDir)
                    DataOutputStream(resultFile.outputStream()).use { stream ->
                        stream.writeInt(1)
                        stream.writeInt(sampleCount)
                        repeat(sampleCount) { index ->
                            if (sessions[id] !== session || session.generation != generation) return@execute
                            val x = minX + (maxX - minX) * index / (sampleCount - 1)
                            val value = runCatching { expression.setVariable("x", x).evaluate() }.getOrDefault(Double.NaN)
                            val y = if (value.isFinite()) value else Double.NaN
                            stream.writeDouble(x)
                            stream.writeDouble(y)
                        }
                    }
                    if (sessions[id] === session && session.generation == generation) {
                        ParcelFileDescriptor.open(resultFile, ParcelFileDescriptor.MODE_READ_ONLY).use {
                            session.events.onEvaluated(id, generation, it, "")
                        }
                    }
                } catch (error: Exception) {
                    runCatching { session.events.onEvaluated(id, generation, null, error.message.orEmpty()) }
                } finally { resultFile?.delete() }
            }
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
    private fun close(id: String) {
        sessions.remove(id)?.let { runCatching { it.host.asBinder().unlinkToDeath(it.death, 0) } }
    }
    override fun onBind(intent: Intent): IBinder = binder
    override fun onDestroy() {
        sessions.keys.toList().forEach(::close)
        io.shutdown()
        super.onDestroy()
    }
}
