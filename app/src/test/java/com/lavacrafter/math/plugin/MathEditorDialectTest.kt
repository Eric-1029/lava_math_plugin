// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.CurveResult
import com.lavacrafter.plugin.math.GraphResult
import com.lavacrafter.plugin.math.MathResult
import org.junit.Assert.*
import org.junit.Test

/**
 * P7-D: every raw text the host's native math field writes (editor-dialect.tsv, shared with lava_note) is
 * read by the plugin, and means the same as an independent reference written in the dialect.
 */
class MathEditorDialectTest {
    private data class Row(val id: String, val lane: String, val raw: String, val reference: String)

    private val rows = javaClass.classLoader!!.getResource("editor-dialect.tsv")!!.readText().lines()
        .filter { it.isNotBlank() && !it.startsWith("#") }
        .map { line -> line.split('\t').also { require(it.size == 4) { line } }.let { Row(it[0], it[1], it[2], it[3]) } }

    @Test fun everyLaneIsCovered() {
        assertEquals(setOf("graph", "curve", "scalar"), rows.map { it.lane }.toSet())
        assertEquals(rows.size, rows.map { it.id }.toSet().size)
    }

    @Test fun functionsReadTheSameAsTheirReference() {
        rows.filter { it.lane == "graph" }.forEach { row ->
            val raw = graph(row.raw); val reference = graph(row.reference)
            assertEquals("${row.id}: ${row.raw}", GraphResult.READY, raw.status)
            assertEquals("${row.id}: reference ${row.reference}", GraphResult.READY, reference.status)
            assertEquals(row.id, reference.orientation, raw.orientation)
            raw.points.zip(reference.points).forEach { (a, b) ->
                assertEquals(row.id, b.x, a.x, 0.0)
                if (b.y.isNaN()) assertTrue("${row.id} at ${a.x}: ${a.y}", a.y.isNaN())
                else assertEquals("${row.id} at ${a.x}", b.y, a.y, 1e-9 * maxOf(1.0, kotlin.math.abs(b.y)))
            }
        }
    }

    @Test fun curvesReadTheSameAsTheirReference() {
        rows.filter { it.lane == "curve" }.forEach { row ->
            val raw = curve(row.raw); val reference = curve(row.reference)
            assertEquals("${row.id}: ${row.raw}", CurveResult.READY, raw.status)
            assertEquals("${row.id}: reference", CurveResult.READY, reference.status)
            assertEquals(row.id, reference.kind, raw.kind)
            assertEquals(row.id, reference.points.size, raw.points.size)
            raw.points.zip(reference.points).forEach { (a, b) ->
                assertEquals(row.id, b.x, a.x, 1e-9); assertEquals(row.id, b.y, a.y, 1e-9)
            }
        }
    }

    @Test fun numbersReadTheSameAsTheirReference() {
        val scalars = rows.filter { it.lane == "scalar" }
        val raw = MathScalarEvaluator.evaluate(scalars.map { it.raw }.toTypedArray(), 1, 2000) { false }.results
        val reference = MathScalarEvaluator.evaluate(scalars.map { it.reference }.toTypedArray(), 1, 2000) { false }.results
        scalars.forEachIndexed { i, row ->
            assertEquals("${row.id}: ${raw[i].message}", MathResult.Status.EXACT, raw[i].status)
            assertEquals(row.id, reference[i].value, raw[i].value)
        }
    }

    // Both signs, no sample at 0 (poles), and the default view of an x = f(y) function.
    private fun graph(input: String) = MathGraphEvaluator.evaluate(input, "x", 1, -2.3, 2.7, -1e6, 1e6, Double.NaN, Double.NaN, 11, 2000) { false }

    private fun curve(input: String) = MathCurveEvaluator.evaluate(input, 1, 0.0, 6.0, -3.0, 3.0, -3.0, 3.0, .02, .02, 400, 2000) { false }
}
