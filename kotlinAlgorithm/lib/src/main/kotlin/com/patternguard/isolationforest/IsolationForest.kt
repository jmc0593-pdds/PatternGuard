package com.patternguard.isolationforest

import kotlin.math.pow
import kotlin.random.Random

/**
 * Isolation Forest implemented from scratch in pure Kotlin/JVM.
 *
 * Scoring semantics:
 * - [anomalyScore] returns the classic score `2^(-E(h)/c(n))` in `(0, 1]`,
 *   where higher means more anomalous. It is NOT a probability of being the
 *   device owner, and its thresholds are not interchangeable with
 *   scikit-learn's `decision_function`.
 * - [isAnomaly] applies a strict `score > threshold` rule.
 *
 * For the same config and input data, [fit] is fully deterministic.
 */
class IsolationForest private constructor(
    private val trees: List<IsolationTree>,
    private val dimensions: Int,
    private val normalizer: Double,
) {

    /**
     * Mean path length of [sample] across all trees, including the leaf-size
     * correction `c(s)` at the terminal node.
     */
    fun pathLength(sample: DoubleArray): Double {
        validateQuery(sample, dimensions)
        return trees.sumOf { it.pathLength(sample) } / trees.size
    }

    /** Classic Isolation Forest anomaly score in `(0, 1]`; higher = more anomalous. */
    fun anomalyScore(sample: DoubleArray): Double {
        val length = pathLength(sample)
        if (normalizer == 0.0) return 1.0
        return 2.0.pow(-length / normalizer)
    }

    fun scoreAll(samples: List<DoubleArray>): DoubleArray =
        DoubleArray(samples.size) { anomalyScore(samples[it]) }

    /** Exports the trained forest so it can be persisted and later [restore]d. */
    fun export(config: IsolationForestConfig): ForestArtifact =
        ForestArtifact(
            dimensions = dimensions,
            normalizer = normalizer,
            config = config,
            trees = trees.map { exportNode(it.root) },
        )

    /** Strict alert rule: anomalous only when `score > threshold`. */
    fun isAnomaly(sample: DoubleArray, threshold: Double): Boolean =
        anomalyScore(sample) > threshold

    companion object {
        /**
         * Fits a forest on [samples]. Each tree is trained on a deterministic
         * subsample of at most `config.subsampleSize` rows drawn without
         * replacement (or the full dataset when it is smaller).
         */
        fun fit(
            samples: List<DoubleArray>,
            config: IsolationForestConfig = IsolationForestConfig(),
        ): IsolationForest {
            val dims = validateSamples(samples)
            val effectiveSubsample = minOf(config.subsampleSize, samples.size)
            val random = Random(config.randomSeed)
            val allIndices = IntArray(samples.size) { it }
            val trees = List(config.numberOfTrees) {
                val subset =
                    if (effectiveSubsample == samples.size) allIndices
                    else allIndices.toList().shuffled(random).take(effectiveSubsample).toIntArray()
                IsolationTree.build(samples, subset, config.maxDepth, random)
            }
            return IsolationForest(trees, dims, averagePathLength(effectiveSubsample))
        }

        /**
         * Rebuilds a forest from a [ForestArtifact]. The restored instance
         * produces identical [pathLength]/[anomalyScore] outputs to the
         * exported one for any input.
         */
        fun restore(artifact: ForestArtifact): IsolationForest {
            require(artifact.dimensions > 0) { "dimensions must be positive" }
            require(artifact.normalizer.isFinite() && artifact.normalizer >= 0.0) {
                "normalizer must be a finite non-negative value"
            }
            require(artifact.trees.isNotEmpty()) { "artifact must contain at least one tree" }
            val trees = artifact.trees.map { IsolationTree(restoreNode(it, artifact.dimensions)) }
            return IsolationForest(trees, artifact.dimensions, artifact.normalizer)
        }

        private fun exportNode(node: IsolationNode): ArtifactNode = when (node) {
            is IsolationNode.Internal -> ArtifactNode.Internal(
                featureIndex = node.featureIndex,
                splitValue = node.splitValue,
                left = exportNode(node.left),
                right = exportNode(node.right),
                size = node.size,
            )
            is IsolationNode.Leaf -> ArtifactNode.Leaf(size = node.size)
        }

        private fun restoreNode(node: ArtifactNode, dimensions: Int): IsolationNode = when (node) {
            is ArtifactNode.Internal -> {
                require(node.featureIndex in 0 until dimensions) {
                    "featureIndex ${node.featureIndex} out of bounds for $dimensions dimensions"
                }
                require(node.splitValue.isFinite()) { "splitValue must be finite" }
                require(node.size > 0) { "node size must be positive" }
                IsolationNode.Internal(
                    featureIndex = node.featureIndex,
                    splitValue = node.splitValue,
                    left = restoreNode(node.left, dimensions),
                    right = restoreNode(node.right, dimensions),
                    size = node.size,
                )
            }
            is ArtifactNode.Leaf -> {
                require(node.size > 0) { "leaf size must be positive" }
                IsolationNode.Leaf(size = node.size)
            }
        }
    }
}
