package com.patternguard.isolationforest

import kotlin.math.ln
import kotlin.test.Test
import kotlin.test.assertEquals

class PathLengthTest {

    private fun expectedHarmonic(n: Int) = ln(n.toDouble()) + 0.5772156649

    @Test
    fun cOfZeroAndOneIsZero() {
        assertEquals(0.0, averagePathLength(0))
        assertEquals(0.0, averagePathLength(1))
    }

    @Test
    fun cOfTwoIsOne() {
        assertEquals(1.0, averagePathLength(2))
    }

    @Test
    fun cOfLargeNMatchesFormula() {
        val n = 256
        val expected = 2.0 * expectedHarmonic(n - 1) - 2.0 * (n - 1) / n
        assertEquals(expected, averagePathLength(n), 1e-12)
    }

    @Test
    fun cIsMonotonicallyIncreasing() {
        val values = (2..50).map { averagePathLength(it) }
        assert(values.zipWithNext().all { (a, b) -> b > a })
    }
}
