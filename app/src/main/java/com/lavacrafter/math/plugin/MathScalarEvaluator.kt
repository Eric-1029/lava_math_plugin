// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.*
import java.util.concurrent.CancellationException

internal object MathScalarEvaluator {
    fun evaluate(inputs: Array<String>, revision: Long, budgetMillis: Int, canceled: () -> Boolean): ScalarBatch {
        MathProtocol.validateInputs(inputs)
        require(revision >= 0 && budgetMillis in 0..2000)
        if (canceled()) throw CancellationException("Superseded scalar batch")
        if (budgetMillis > 0) CoreRuntime.initialize()
        val deadline = System.nanoTime() + budgetMillis * 1_000_000L
        return ScalarBatch(inputs.map { input ->
            if (canceled()) throw CancellationException("Superseded scalar batch")
            val remaining = ((deadline - System.nanoTime()) / 1_000_000L).coerceIn(0, budgetMillis.toLong()).toInt()
            MathExactEvaluator.evaluateInput(input, revision, remaining, canceled)
        })
    }
}
