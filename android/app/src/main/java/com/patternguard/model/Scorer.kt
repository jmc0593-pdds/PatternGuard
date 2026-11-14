package com.patternguard.model

import com.patternguard.features.FeatureSchema
import com.patternguard.features.FeatureSet
import com.patternguard.isolationforest.IsolationForest
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * Holds the in-memory baseline model and calibrated threshold. The returned
 * value is an anomaly score in (0,1], higher = more anomalous; it is NOT a
 * probability of owner identity. Alerts use strict `score > threshold`.
 */
class Scorer(private val store: ModelStore) {
    private val lock = ReentrantReadWriteLock()
    private var loaded = false
    private var forest: IsolationForest? = null
    private var artifact: ModelArtifact? = null

    fun score(vector29: List<Double>): Double? = forest()?.let {
        it.anomalyScore(FeatureSchema.project(vector29.toDoubleArray(), FeatureSet.MOTION_ONLY))
    }

    fun isAnomaly(vector29: List<Double>): Boolean? = lock.read {
        val f = forest ?: return null
        val t = artifact?.threshold ?: return null
        f.isAnomaly(FeatureSchema.project(vector29.toDoubleArray(), FeatureSet.MOTION_ONLY), t)
    }

    fun threshold(): Double? = lock.read { artifact?.threshold }

    fun artifactInfo(): ModelArtifact? = lock.read { artifact }

    /** Drops the cached model; the next score reloads from disk. */
    fun invalidate() = lock.write {
        loaded = false
        forest = null
        artifact = null
    }

    private fun forest(): IsolationForest? {
        lock.read { if (loaded) return forest }
        lock.write {
            if (!loaded) {
                artifact = store.load()
                forest = artifact?.let { IsolationForest.restore(it.forest) }
                loaded = true
            }
            return forest
        }
    }
}
