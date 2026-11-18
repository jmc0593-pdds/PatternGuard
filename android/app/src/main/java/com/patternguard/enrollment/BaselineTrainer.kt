package com.patternguard.enrollment

import com.patternguard.isolationforest.IsolationForest
import com.patternguard.isolationforest.IsolationForestConfig

/**
 * Shared deterministic fit + threshold calibration for the owner baseline,
 * used by initial enrollment and by periodic retraining. Input vectors are
 * chronologically ordered model inputs (already projected); the split is
 * first 80% train, last 20% calibration.
 */
internal object BaselineTrainer {

    data class Trained(
        val forest: IsolationForest,
        val config: IsolationForestConfig,
        val threshold: Double,
        val degenerateScores: Boolean,
        val trainingVectors: Int,
        val calibrationVectors: Int,
    )

    fun train(inputs: List<DoubleArray>, quantile: Double): Trained {
        require(inputs.isNotEmpty()) { "Training inputs must not be empty" }
        val splitAt = CalibrationMath.trainSplitIndex(inputs.size)
        val train = inputs.subList(0, splitAt)
        val calibration = if (splitAt < inputs.size) inputs.subList(splitAt, inputs.size) else train
        val config = IsolationForestConfig()
        val forest = IsolationForest.fit(train, config)
        val scores = forest.scoreAll(calibration.toList()).sorted()
        val degenerate = scores.first() == scores.last()
        // Degenerate calibration scores fall back to that score and flag
        // low confidence; never invent a percentile.
        val threshold = CalibrationMath.threshold(scores, quantile)
        return Trained(
            forest = forest,
            config = config,
            threshold = threshold,
            degenerateScores = degenerate,
            trainingVectors = train.size,
            calibrationVectors = calibration.size,
        )
    }
}
