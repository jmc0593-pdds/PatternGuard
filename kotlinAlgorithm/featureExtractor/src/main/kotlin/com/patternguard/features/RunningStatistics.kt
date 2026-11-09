package com.patternguard.features

import kotlin.math.sqrt

internal class RunningStatistics {
    var count: Long = 0
        private set
    var mean: Double = 0.0
        private set
    var max: Double = 0.0
        private set
    private var m2 = 0.0
    val std: Double get() = if (count < 2) 0.0 else sqrt((m2 / count).coerceAtLeast(0.0))

    fun add(value: Double) {
        require(value.isFinite()) { "Observation must be finite" }
        val nextCount = count + 1
        val delta = value - mean
        val nextMean = mean + delta / nextCount
        val nextM2 = m2 + delta * (value - nextMean)
        require(nextMean.isFinite() && nextM2.isFinite()) { "Statistics exceed finite Double range" }
        max = if (count == 0L) value else maxOf(max, value)
        count = nextCount
        mean = nextMean
        m2 = nextM2
    }
}
