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
    // Core's evaluation and printing recurse over the expression tree: a deep stack keeps a deeply
    // nested input a reported error rather than a StackOverflowError on a small default stack.
    private val io = Executors.newSingleThreadExecutor { task -> Thread(null, task, "math-worker", 16L shl 20) }
    private val sessions = ConcurrentHashMap<String, Session>()
    @Volatile private var destroyed = false
    private class Lane {
        @Volatile var generation = -1L
        /** cancel/cancelExact stop work up to and including this generation, also the one running. */
        @Volatile var canceledThrough = -1L
        var pending: Request? = null
        var scheduled = false
    }
    private inner class Session(val id: String, val events: IMathEvents) {
        @Volatile var closed = false
        val plot = Lane()
        val exact = Lane()
        val death = IBinder.DeathRecipient { close(id) }
    }
    private data class Plot(val minX: Double, val maxX: Double, val minY: Double, val maxY: Double, val count: Int)
    private data class Graph(val variable: String, val minAxis: Double, val maxAxis: Double, val minValue: Double,
        val maxValue: Double, val domainMin: Double, val domainMax: Double, val count: Int)
    private data class Curve(val parameterMin: Double, val parameterMax: Double, val minX: Double, val maxX: Double,
        val minY: Double, val maxY: Double, val unitsPerPixelX: Double, val unitsPerPixelY: Double, val maxPoints: Int)
    private data class Request(val generation: Long, val revision: Long, val expression: String,
        val output: ParcelFileDescriptor, val plot: Plot? = null, val budgetMillis: Int = 0, val inputs: Array<String>? = null,
        val graph: Graph? = null, val solve: ByteArray? = null, val geometry: ByteArray? = null,
        val analyzeVariable: String? = null, val curve: Curve? = null, val derivative: ByteArray? = null,
        val exactSolve: ByteArray? = null)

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
                    events.onOpened(id, Process.myPid(), CoreRuntime.ENGINE)
                } catch (_: RemoteException) { close(id) }
            }
        }
        override fun evaluate(id: String, generation: Long, sourceRevision: Long, expression: String,
            minX: Double, maxX: Double, minY: Double, maxY: Double, sampleCount: Int, output: ParcelFileDescriptor) {
            caller()
            val session = sessions[id]
            if (session == null) { output.close(); return }
            enqueue(session, session.plot, Request(generation, sourceRevision, expression, output, Plot(minX, maxX, minY, maxY, sampleCount)))
        }
        override fun evaluateExact(id: String, generation: Long, sourceRevision: Long, expression: String,
            budgetMillis: Int, output: ParcelFileDescriptor) {
            caller()
            val session = sessions[id]
            if (session == null) { output.close(); return }
            enqueue(session, session.exact, Request(generation, sourceRevision, expression, output, budgetMillis = budgetMillis))
        }
        override fun cancel(id: String, generation: Long) { caller(); sessions[id]?.plot?.let { cancel(it, generation) } }
        override fun evaluateInputs(id: String, generation: Long, sourceRevision: Long, inputs: Array<String>,
            budgetMillis: Int, output: ParcelFileDescriptor) {
            caller()
            val session = sessions[id]
            if (session == null) { output.close(); return }
            enqueue(session, session.exact, Request(generation, sourceRevision, "", output,
                budgetMillis = budgetMillis, inputs = inputs.copyOf()))
        }
        override fun cancelExact(id: String, generation: Long) { caller(); sessions[id]?.exact?.let { cancel(it, generation) } }
        override fun evaluateGraph(id: String, generation: Long, sourceRevision: Long, input: String, defaultVariable: String,
            minAxis: Double, maxAxis: Double, minValue: Double, maxValue: Double, domainMin: Double, domainMax: Double,
            sampleCount: Int, budgetMillis: Int, output: ParcelFileDescriptor) {
            caller()
            val session = sessions[id]
            if (session == null) { output.close(); return }
            enqueue(session, session.plot, Request(generation, sourceRevision, input, output, budgetMillis = budgetMillis,
                graph = Graph(defaultVariable, minAxis, maxAxis, minValue, maxValue, domainMin, domainMax, sampleCount)))
        }
        override fun solveGraphs(id: String, generation: Long, sourceRevision: Long, request: ByteArray,
            budgetMillis: Int, output: ParcelFileDescriptor) {
            caller()
            val session = sessions[id]
            if (session == null) { output.close(); return }
            // Decoded on the worker so a malformed batch reports a transport error through onEvaluated.
            enqueue(session, session.plot, Request(generation, sourceRevision, "", output, budgetMillis = budgetMillis,
                solve = request.copyOf()))
        }
        override fun evaluateGeometry(id: String, generation: Long, sourceRevision: Long, request: ByteArray,
            budgetMillis: Int, output: ParcelFileDescriptor) {
            caller()
            val session = sessions[id]
            if (session == null) { output.close(); return }
            // Exact lane: shares generations and cancelExact with evaluateExact/evaluateInputs.
            enqueue(session, session.exact, Request(generation, sourceRevision, "", output, budgetMillis = budgetMillis,
                geometry = request.copyOf()))
        }
        override fun analyzeGraph(id: String, generation: Long, sourceRevision: Long, input: String, defaultVariable: String,
            budgetMillis: Int, output: ParcelFileDescriptor) {
            caller()
            val session = sessions[id]
            if (session == null) { output.close(); return }
            // Exact lane: exact conditions and holes, reported through onExactEvaluated.
            enqueue(session, session.exact, Request(generation, sourceRevision, input, output, budgetMillis = budgetMillis,
                analyzeVariable = defaultVariable))
        }
        override fun evaluateCurve(id: String, generation: Long, sourceRevision: Long, input: String,
            parameterMin: Double, parameterMax: Double, minX: Double, maxX: Double, minY: Double, maxY: Double,
            unitsPerPixelX: Double, unitsPerPixelY: Double, maxPoints: Int, budgetMillis: Int, output: ParcelFileDescriptor) {
            caller()
            val session = sessions[id]
            if (session == null) { output.close(); return }
            // Plot lane, like evaluateGraph: reported through onEvaluated, cancelled with cancel.
            enqueue(session, session.plot, Request(generation, sourceRevision, input, output, budgetMillis = budgetMillis,
                curve = Curve(parameterMin, parameterMax, minX, maxX, minY, maxY, unitsPerPixelX, unitsPerPixelY, maxPoints)))
        }
        override fun differentiate(id: String, generation: Long, sourceRevision: Long, request: ByteArray,
            budgetMillis: Int, output: ParcelFileDescriptor) {
            caller()
            val session = sessions[id]
            if (session == null) { output.close(); return }
            // Exact lane (math2/8): decoded on the worker, reported through onExactEvaluated.
            enqueue(session, session.exact, Request(generation, sourceRevision, "", output, budgetMillis = budgetMillis,
                derivative = request.copyOf()))
        }
        override fun solveExact(id: String, generation: Long, sourceRevision: Long, request: ByteArray,
            budgetMillis: Int, output: ParcelFileDescriptor) {
            caller()
            val session = sessions[id]
            if (session == null) { output.close(); return }
            // Exact lane (math2/9): decoded on the worker, reported through onExactEvaluated.
            enqueue(session, session.exact, Request(generation, sourceRevision, "", output, budgetMillis = budgetMillis,
                exactSolve = request.copyOf()))
        }
        override fun closeSession(id: String) { caller(); close(id) }
    }
    private fun caller() = PeerIdentity.requireCaller(this, HostConfig.HOST_PACKAGE)
    private fun cancel(lane: Lane, generation: Long) = synchronized(lane) {
        if (generation > lane.canceledThrough) lane.canceledThrough = generation
        if (generation >= lane.generation) {
            lane.generation = generation
            lane.pending?.output?.close(); lane.pending = null
        }
    }
    private fun enqueue(session: Session, lane: Lane, request: Request) = synchronized(lane) {
        if (session.closed || request.generation <= lane.generation) { request.output.close(); return }
        lane.generation = request.generation
        lane.pending?.output?.close(); lane.pending = request
        schedule(session, lane)
    }
    private fun schedule(session: Session, lane: Lane) {
        if (lane.scheduled || session.closed) return
        lane.scheduled = true
        try { io.execute { drain(session, lane) } }
        catch (_: RejectedExecutionException) {
            lane.scheduled = false
            lane.pending?.output?.close(); lane.pending = null
        }
    }
    private fun drain(session: Session, lane: Lane) {
        val request = synchronized(lane) { lane.pending.also { lane.pending = null } }
        if (request != null) {
            var error = ""
            try {
                require(OsConstants.S_ISREG(Os.fstat(request.output.fileDescriptor).st_mode)) { "Output must be a regular host file" }
                require(request.expression.length <= (if (request.graph != null || request.analyzeVariable != null || request.curve != null) MathProtocol.MAX_INPUT_CHARS else MathProtocol.MAX_EXPRESSION_CHARS) && request.revision >= 0)
                val canceled = { session.closed || lane.generation != request.generation || request.generation <= lane.canceledThrough }
                ParcelFileDescriptor.AutoCloseOutputStream(request.output).use { output ->
                    val plot = request.plot
                    val graph = request.graph
                    val solve = request.solve
                    val geometry = request.geometry
                    val analyzeVariable = request.analyzeVariable
                    val curve = request.curve
                    val derivative = request.derivative
                    val exactSolve = request.exactSolve
                    if (exactSolve != null) {
                        require(exactSolve.size <= SolveEval.MAX_REQUEST_BYTES && request.budgetMillis in 0..2000) { "Invalid solve request" }
                        MathSolutionSetEvaluator.evaluate(SolveEval.Request.decode(exactSolve), request.revision, request.budgetMillis, canceled).write(output)
                    } else if (derivative != null) {
                        require(derivative.size <= DerivativeEval.MAX_REQUEST_BYTES && request.budgetMillis in 0..2000) { "Invalid derivative request" }
                        MathDerivativeEvaluator.evaluate(DerivativeEval.Request.decode(derivative), request.revision, request.budgetMillis, canceled).write(output)
                    } else if (curve != null) {
                        MathCurveEvaluator.evaluate(request.expression, request.revision, curve.parameterMin, curve.parameterMax,
                            curve.minX, curve.maxX, curve.minY, curve.maxY, curve.unitsPerPixelX, curve.unitsPerPixelY,
                            curve.maxPoints, request.budgetMillis, canceled).write(output)
                    } else if (analyzeVariable != null) {
                        MathGraphAnalyzer.analyze(request.expression, analyzeVariable, request.revision, request.budgetMillis, canceled).write(output)
                    } else if (geometry != null) {
                        require(geometry.size <= GeometryEval.MAX_REQUEST_BYTES && request.budgetMillis in 0..2000) { "Invalid geometry request" }
                        MathGeometryEvaluator.evaluate(GeometryEval.Request.decode(geometry), request.revision, request.budgetMillis, canceled).write(output)
                    } else if (solve != null) {
                        require(solve.size <= GraphSolve.MAX_REQUEST_BYTES && request.budgetMillis in 0..2000) { "Invalid solve request" }
                        MathGraphSolver.solve(GraphSolve.Request.decode(solve), request.revision, request.budgetMillis, canceled).write(output)
                    } else if (graph != null) MathGraphEvaluator.evaluate(request.expression, graph.variable, request.revision,
                        graph.minAxis, graph.maxAxis, graph.minValue, graph.maxValue, graph.domainMin, graph.domainMax,
                        graph.count, request.budgetMillis, canceled).write(output)
                    else if (plot != null) MathCurveSampler.sample(request.expression, request.revision, plot.minX,
                        plot.maxX, plot.minY, plot.maxY, plot.count, canceled).write(output)
                    else if (request.inputs != null) MathScalarEvaluator.evaluate(request.inputs, request.revision, request.budgetMillis, canceled).write(output)
                    else MathExactEvaluator.evaluate(request.expression, request.revision, request.budgetMillis, canceled).write(output)
                }
            } catch (_: CancellationException) { error = "CANCELED"
            } catch (failure: Exception) { error = failure.message ?: failure.javaClass.simpleName
            } catch (failure: StackOverflowError) { error = "Expression too deep"
            } catch (failure: OutOfMemoryError) { error = "Expression too large"
            } finally { runCatching { request.output.close() } }
            if (!session.closed && lane.generation == request.generation && request.generation > lane.canceledThrough) runCatching {
                if (request.plot == null && request.graph == null && request.solve == null && request.curve == null) session.events.onExactEvaluated(session.id, request.generation, error)
                else session.events.onEvaluated(session.id, request.generation, error)
            }
        }
        synchronized(lane) {
            lane.scheduled = false
            if (lane.pending != null) schedule(session, lane)
        }
    }
    private fun close(id: String) {
        sessions.remove(id)?.let { session ->
            session.closed = true
            listOf(session.plot, session.exact).forEach { cancel(it, Long.MAX_VALUE) }
            runCatching { session.events.asBinder().unlinkToDeath(session.death, 0) }
        }
    }
    override fun onBind(intent: Intent): IBinder = binder
    override fun onCreate() {
        super.onCreate()
        io.execute { CoreRuntime.initialize() }
    }
    override fun onDestroy() {
        // closeSession and binder death remove sessions on other threads without this lock. Kotlin's
        // toList() reads size() and then iterates, so a removal in between threw NoSuchElementException
        // and crashed the process while the system stopped the service; ArrayList copies via toArray().
        synchronized(sessions) { destroyed = true; ArrayList(sessions.keys).forEach(::close) }
        io.shutdown()
        super.onDestroy()
    }
}
