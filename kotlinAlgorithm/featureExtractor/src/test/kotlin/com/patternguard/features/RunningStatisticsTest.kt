package com.patternguard.features

import kotlin.math.sqrt
import kotlin.test.*

class RunningStatisticsTest {
    @Test fun populationStatistics() {
        val stats = RunningStatistics()
        listOf(1.0, 2.0, 3.0).forEach(stats::add)
        assertEquals(2.0, stats.mean)
        assertEquals(sqrt(2.0 / 3), stats.std, 1e-12)
        assertEquals(3.0, stats.max)
    }
    @Test fun singletonAndEmpty() {
        val stats = RunningStatistics()
        assertEquals(0.0, stats.std)
        stats.add(7.0)
        assertEquals(7.0, stats.mean)
        assertEquals(0.0, stats.std)
    }
    @Test fun largeOffsetAndFiniteGuard() {
        val stats = RunningStatistics()
        listOf(1e12 + 1, 1e12 + 2, 1e12 + 3).forEach(stats::add)
        assertEquals(sqrt(2.0 / 3), stats.std, 1e-12)
        assertFailsWith<IllegalArgumentException> { stats.add(Double.NaN) }
    }
}
