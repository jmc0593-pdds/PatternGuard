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
    data class Evaluation(val score: Double, val threshold: Double) {
        val alert: Boolean get() = score > threshold
    }

    private data class Baseline(val forest: IsolationForest, val artifact: ModelArtifact)
    private val lock = ReentrantReadWriteLock()
    private var loaded = false
    private var baseline: Baseline? = null

    fun evaluate(vector29: List<Double>): Evaluation? = snapshot()?.let {
        Evaluation(
            it.forest.anomalyScore(FeatureSchema.project(vector29.toDoubleArray(), FeatureSet.MOTION_ONLY)),
            it.artifact.threshold,
        )
    }

    fun score(vector29: List<Double>): Double? = evaluate(vector29)?.score

    fun isAnomaly(vector29: List<Double>): Boolean? = evaluate(vector29)?.alert

    fun threshold(): Double? = snapshot()?.artifact?.threshold

    fun artifactInfo(): ModelArtifact? = snapshot()?.artifact

    /** Drops the cached model; the next score reloads from disk. */
    fun invalidate() = lock.write {
        loaded = false
        baseline = null
    }

    private fun snapshot(): Baseline? {
        lock.read { if (loaded) return baseline }
        return lock.write {
            if (!loaded) {
                val artifact = store.load()
                baseline = artifact?.let { Baseline(IsolationForest.restore(it.forest), it) }
                loaded = true
            }
            baseline
        }
    }
}
