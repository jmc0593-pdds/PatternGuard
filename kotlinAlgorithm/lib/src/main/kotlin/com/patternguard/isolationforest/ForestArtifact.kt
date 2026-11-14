package com.patternguard.isolationforest

/**
 * Serializable, storage-agnostic snapshot of a trained [IsolationForest].
 * The Android layer maps this to `baseline.json`; keeping it free of JSON or
 * platform types lets `lib` stay a pure Kotlin/JVM module.
 */
data class ForestArtifact(
    val dimensions: Int,
    val normalizer: Double,
    val config: IsolationForestConfig,
    val trees: List<ArtifactNode>,
)

/** A node in a serialized isolation tree: either [Internal] or [Leaf]. */
sealed interface ArtifactNode {
    val size: Int

    data class Internal(
        val featureIndex: Int,
        val splitValue: Double,
        val left: ArtifactNode,
        val right: ArtifactNode,
        override val size: Int,
    ) : ArtifactNode

    data class Leaf(override val size: Int) : ArtifactNode
}
