package com.patternguard.isolationforest

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class IsolationForestTest {

    private fun cluster(center: Double, n: Int, spread: Double = 0.1): List<DoubleArray> {
        val rng = java.util.Random(1)
        return List(n) { doubleArrayOf(center + (rng.nextDouble() - 0.5) * spread) }
    }

    @Test
    fun rejectsEmptyRaggedAndNonFiniteInputs() {
        assertFailsWith<IllegalArgumentException> {
            IsolationForest.fit(emptyList())
        }
        assertFailsWith<IllegalArgumentException> {
            IsolationForest.fit(listOf(doubleArrayOf(1.0, 2.0), doubleArrayOf(1.0)))
        }
        assertFailsWith<IllegalArgumentException> {
            IsolationForest.fit(listOf(doubleArrayOf(Double.NaN)))
        }
        assertFailsWith<IllegalArgumentException> {
            IsolationForest.fit(listOf(doubleArrayOf(Double.POSITIVE_INFINITY)))
        }
        assertFailsWith<IllegalArgumentException> {
            IsolationForest.fit(listOf(doubleArrayOf(1.0)), IsolationForestConfig(numberOfTrees = 0))
        }
    }

    @Test
    fun queryValidationMatchesTrainingDimensions() {
        val forest = IsolationForest.fit(listOf(doubleArrayOf(1.0, 2.0), doubleArrayOf(3.0, 4.0)))
        assertFailsWith<IllegalArgumentException> { forest.anomalyScore(doubleArrayOf(1.0)) }
        assertFailsWith<IllegalArgumentException> { forest.anomalyScore(doubleArrayOf(Double.NaN, 0.0)) }
    }

    @Test
    fun singletonModelStillValidatesQueries() {
        val forest = IsolationForest.fit(listOf(doubleArrayOf(1.0)))
        assertEquals(1.0, forest.anomalyScore(doubleArrayOf(1.0)))
        assertFailsWith<IllegalArgumentException> { forest.anomalyScore(doubleArrayOf()) }
        assertFailsWith<IllegalArgumentException> { forest.anomalyScore(doubleArrayOf(Double.NaN)) }
        assertFailsWith<IllegalArgumentException> { forest.anomalyScore(doubleArrayOf(Double.POSITIVE_INFINITY)) }
    }

    @Test
    fun fitIsDeterministicForSameSeed() {
        val data = List(40) { doubleArrayOf(it % 10.0, it % 3.0) }
        val config = IsolationForestConfig(numberOfTrees = 20, subsampleSize = 16, randomSeed = 99)
        val a = IsolationForest.fit(data, config)
        val b = IsolationForest.fit(data, config)
        assertTrue(a.scoreAll(data).contentEquals(b.scoreAll(data)))
    }

    @Test
    fun isolatedPointScoresHigherThanClusterMembers() {
        val data = cluster(0.0, 60)
        val config = IsolationForestConfig(numberOfTrees = 100, subsampleSize = 32, randomSeed = 5)
        val forest = IsolationForest.fit(data, config)
        val inlier = doubleArrayOf(0.0)
        val outlier = doubleArrayOf(10.0)
        assertTrue(forest.pathLength(outlier) < forest.pathLength(inlier))
        assertTrue(forest.anomalyScore(outlier) > forest.anomalyScore(inlier))
    }

    @Test
    fun anomalyScoreIsFiniteAndWithinZeroOne() {
        val data = List(50) { doubleArrayOf(it.toDouble()) }
        val forest = IsolationForest.fit(data, IsolationForestConfig(numberOfTrees = 10, subsampleSize = 16))
        forest.scoreAll(data).forEach { score ->
            assertTrue(score.isFinite() && score > 0.0 && score <= 1.0, "score=$score")
        }
    }

    @Test
    fun alertRuleIsStrictlyGreaterThan() {
        val data = List(20) { doubleArrayOf(it.toDouble()) }
        val forest = IsolationForest.fit(data, IsolationForestConfig(numberOfTrees = 5, subsampleSize = 8))
        val probe = doubleArrayOf(100.0)
        assertTrue(forest.isAnomaly(probe, 0.0))
        val score = forest.anomalyScore(probe)
        // Threshold equal to the score must NOT alert (strict >).
        assertTrue(!forest.isAnomaly(probe, score))
    }

    @Test
    fun constantDatasetScoresExactlyAtExpectedPathLength() {
        // All points identical -> every tree is a leaf at depth 0 with size 4.
        // E(h) = c(4), so score = 2^(-c(4)/c(4)) = 0.5.
        val data = List(10) { doubleArrayOf(1.0, 1.0) }
        val forest = IsolationForest.fit(data, IsolationForestConfig(numberOfTrees = 4, subsampleSize = 4))
        assertEquals(0.5, forest.anomalyScore(doubleArrayOf(1.0, 1.0)), 1e-12)
    }

    @Test
    fun scoreAllMatchesIndividualScoring() {
        val data = List(15) { doubleArrayOf(it.toDouble(), it * 2.0) }
        val forest = IsolationForest.fit(data)
        val batch = forest.scoreAll(data)
        data.forEachIndexed { i, s -> assertEquals(forest.anomalyScore(s), batch[i]) }
    }
}
