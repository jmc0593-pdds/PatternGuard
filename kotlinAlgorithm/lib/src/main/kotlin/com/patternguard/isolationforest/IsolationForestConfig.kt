package com.patternguard.isolationforest

import kotlin.math.ceil
import kotlin.math.log2

/**
 * Configuration for [IsolationForest].
 *
 * @param numberOfTrees number of isolation trees in the ensemble.
 * @param subsampleSize samples drawn per tree; capped at the dataset size.
 * @param maxDepth maximum tree depth. Defaults to ceil(log2(subsampleSize)),
 * the average depth at which anomalies are expected to be isolated.
 * @param randomSeed seed for deterministic subsampling and splits.
 */
data class IsolationForestConfig(
    val numberOfTrees: Int = 100,
    val subsampleSize: Int = 256,
    val maxDepth: Int = ceil(log2(subsampleSize.toDouble())).toInt(),
    val randomSeed: Long = 42L,
) {
    init {
        require(numberOfTrees > 0) { "numberOfTrees must be positive" }
        require(subsampleSize > 0) { "subsampleSize must be positive" }
        require(maxDepth >= 0) { "maxDepth must be non-negative" }
    }
}
