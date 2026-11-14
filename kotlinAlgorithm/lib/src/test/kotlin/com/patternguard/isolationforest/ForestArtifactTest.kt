package com.patternguard.isolationforest

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ForestArtifactTest {

    private val data = List(60) { doubleArrayOf(it % 7.0, it % 3.0 + 0.5) }
    private val config = IsolationForestConfig(numberOfTrees = 20, subsampleSize = 16, randomSeed = 99)

    @Test
    fun restoredForestProducesIdenticalScores() {
        val forest = IsolationForest.fit(data, config)
        val restored = IsolationForest.restore(forest.export(config))
        val probes = data + listOf(doubleArrayOf(100.0, -50.0), doubleArrayOf(0.0, 0.0))
        probes.forEach { probe ->
            assertEquals(forest.pathLength(probe), restored.pathLength(probe))
            assertEquals(forest.anomalyScore(probe), restored.anomalyScore(probe))
        }
        assertEquals(forest.scoreAll(probes).toList(), restored.scoreAll(probes).toList())
    }

    @Test
    fun exportCapturesStructure() {
        val forest = IsolationForest.fit(data, config)
        val artifact = forest.export(config)
        assertEquals(2, artifact.dimensions)
        assertEquals(20, artifact.trees.size)
        assertEquals(config, artifact.config)
        assertTrue(artifact.normalizer > 0.0)
    }

    @Test
    fun restoreRejectsMalformedArtifacts() {
        val forest = IsolationForest.fit(data, config)
        val valid = forest.export(config)

        assertFailsWith<IllegalArgumentException> {
            IsolationForest.restore(valid.copy(trees = emptyList()))
        }
        assertFailsWith<IllegalArgumentException> {
            IsolationForest.restore(valid.copy(dimensions = 0))
        }
        assertFailsWith<IllegalArgumentException> {
            IsolationForest.restore(valid.copy(normalizer = Double.NaN))
        }
        assertFailsWith<IllegalArgumentException> {
            val bad = ArtifactNode.Internal(
                featureIndex = 99, splitValue = 0.0,
                left = ArtifactNode.Leaf(1), right = ArtifactNode.Leaf(1), size = 2,
            )
            IsolationForest.restore(valid.copy(trees = listOf(bad)))
        }
        assertFailsWith<IllegalArgumentException> {
            val bad = ArtifactNode.Internal(
                featureIndex = 0, splitValue = Double.POSITIVE_INFINITY,
                left = ArtifactNode.Leaf(1), right = ArtifactNode.Leaf(1), size = 2,
            )
            IsolationForest.restore(valid.copy(trees = listOf(bad)))
        }
        assertFailsWith<IllegalArgumentException> {
            IsolationForest.restore(valid.copy(trees = listOf(ArtifactNode.Leaf(0))))
        }
    }
}
