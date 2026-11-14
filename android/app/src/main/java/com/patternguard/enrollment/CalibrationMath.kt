package com.patternguard.enrollment

/** Pure helpers for the baseline split and threshold calibration. */
internal object CalibrationMath {

    /**
     * Index of the first calibration row in a chronologically ordered input
     * list: first 80% train, last 20% calibration. Guarantees a nonempty
     * calibration set; with fewer than 2 inputs the caller reuses the train
     * set for calibration.
     */
    fun trainSplitIndex(size: Int): Int =
        if (size < 2) size else (size * 0.8).toInt().coerceIn(1, size - 1)

    /**
     * 95th-percentile (nearest-rank) threshold over sorted owner calibration
     * scores. Degenerate inputs (all equal) return that score; never invent
     * a percentile.
     */
    fun threshold(sortedScores: List<Double>, quantile: Double): Double {
        require(sortedScores.isNotEmpty()) { "Calibration scores must not be empty" }
        require(sortedScores.all { it.isFinite() }) { "Calibration scores must be finite" }
        if (sortedScores.first() == sortedScores.last()) return sortedScores.last()
        val rank = kotlin.math.ceil(sortedScores.size * quantile).toInt().coerceIn(1, sortedScores.size)
        return sortedScores[rank - 1]
    }
}
