package com.patternguard.retrain

import android.content.SharedPreferences
import com.patternguard.data.CaptureRepository
import com.patternguard.enrollment.BaselineTrainer
import com.patternguard.enrollment.EnrollmentManager
import com.patternguard.features.FeatureSchema
import com.patternguard.features.FeatureSet
import com.patternguard.model.ModelArtifact
import com.patternguard.model.ModelStore
import com.patternguard.model.Scorer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant

/**
 * Periodic baseline retraining over the sliding 30-day vector window.
 *
 * Eligibility: vectors whose ownerLabel is not INTRUDER, plus — under
 * [Policy.STRICT] only — no unreviewed anomalous scores (score_log.alert = 1
 * requires an explicit OWNER label to re-enter training; unscored and
 * non-alert windows always qualify). Under [Policy.ADAPTIVE] every
 * non-INTRUDER window trains, accepting drift/contamination in exchange for
 * adaptability. Labels are stored regardless of policy for comparison.
 *
 * A failed or invalid model swap leaves the previous baseline intact; the
 * run records the error and keeps the old model active.
 */
class RetrainManager(
    private val repository: CaptureRepository,
    private val modelStore: ModelStore,
    private val scorer: Scorer,
    private val prefs: SharedPreferences,
    private val enrollmentState: () -> EnrollmentManager.State,
    private val nowMillis: () -> Long,
    private val applySchedule: (enabled: Boolean) -> Unit = {},
    private val lifecycleMutex: Mutex = Mutex(),
) {
    enum class Policy { STRICT, ADAPTIVE }
    enum class Outcome { RETRAINED, DISABLED, NO_BASELINE, ENROLLING, INSUFFICIENT_VECTORS }

    data class Result(
        val outcome: Outcome,
        val vectorsUsed: Int = 0,
        val excludedWindows: Int = 0,
        val threshold: Double? = null,
    ) { val retrained: Boolean get() = outcome == Outcome.RETRAINED }

    data class Status(
        val enabled: Boolean,
        val policy: Policy,
        val lastRunAtMillis: Long,
        val vectorsUsed: Int,
        val excludedWindows: Int,
        val lastError: String?,
    )

    private val _status = MutableStateFlow(loadStatus())
    val status: StateFlow<Status> = _status.asStateFlow()

    val isEnabled: Boolean get() = prefs.getBoolean(KEY_ENABLED, true)
    val policy: Policy get() =
        runCatching { Policy.valueOf(prefs.getString(KEY_POLICY, Policy.STRICT.name)!!) }
            .getOrDefault(Policy.STRICT)

    suspend fun retrain(): Result = withContext(Dispatchers.Default) {
        val result = lifecycleMutex.withLock { runRetrain() }
        if (result.retrained || result.outcome != Outcome.DISABLED) {
            prefs.edit()
                .putLong(KEY_LAST_RUN, nowMillis())
                .putInt(KEY_VECTORS, result.vectorsUsed)
                .putInt(KEY_EXCLUDED, result.excludedWindows)
                .apply()
        }
        _status.value = loadStatus()
        result
    }

    /** Manual run from the UI; honors the same skip rules as the worker. */
    suspend fun retrainNow(): Result = retrain()

    suspend fun labelAnomaly(vectorId: Long, ownerConfirmed: Boolean) =
        repository.labelVectors(listOf(vectorId), if (ownerConfirmed) LABEL_OWNER else LABEL_INTRUDER)

    /** Bulk review: labels every unreviewed anomalous window; returns how many were labeled. */
    suspend fun labelAllPendingAnomalies(ownerConfirmed: Boolean) =
        repository.labelAllUnreviewedAlerts(if (ownerConfirmed) LABEL_OWNER else LABEL_INTRUDER)

    fun setEnabled(enabled: Boolean) {
        check(prefs.edit().putBoolean(KEY_ENABLED, enabled).commit()) { "Could not save the retraining setting" }
        applySchedule(enabled)
        _status.value = loadStatus()
    }

    fun setPolicy(policy: Policy) {
        prefs.edit().putString(KEY_POLICY, policy.name).apply()
        _status.value = loadStatus()
    }

    fun clearError() {
        prefs.edit().remove(KEY_ERROR).apply()
        _status.value = loadStatus()
    }

    private suspend fun runRetrain(): Result {
        if (!isEnabled) return Result(Outcome.DISABLED)
        when (enrollmentState()) {
            EnrollmentManager.State.ENROLLING, EnrollmentManager.State.CALIBRATING ->
                return Result(Outcome.ENROLLING)
            EnrollmentManager.State.ACTIVE -> Unit
            else -> return Result(Outcome.NO_BASELINE)
        }
        if (modelStore.load() == null) return Result(Outcome.NO_BASELINE)
        val since = nowMillis() - RETRAIN_WINDOW_MILLIS
        val strict = policy == Policy.STRICT
        val eligible = repository.retrainVectors(since, excludeUnreviewedAlerts = strict)
        if (eligible.size < MIN_VECTORS) return Result(Outcome.INSUFFICIENT_VECTORS)
        val total = repository.countVectorsSince(since)
        val inputs = eligible.map {
            FeatureSchema.project(it.values.toDoubleArray(), FeatureSet.MOTION_ONLY)
        }
        val trained = BaselineTrainer.train(inputs, EnrollmentManager.CALIBRATION_QUANTILE)
        modelStore.swap(
            ModelArtifact(
                forest = trained.forest.export(trained.config),
                threshold = trained.threshold,
                operatingPoint = EnrollmentManager.OPERATING_POINT,
                trainedAtIso = Instant.ofEpochMilli(nowMillis()).toString(),
                trainingVectors = trained.trainingVectors,
                calibrationVectors = trained.calibrationVectors,
            )
        )
        scorer.invalidate()
        prefs.edit().remove(KEY_ERROR).apply()
        return Result(
            outcome = Outcome.RETRAINED,
            vectorsUsed = eligible.size,
            excludedWindows = (total - eligible.size).toInt().coerceAtLeast(0),
            threshold = trained.threshold,
        )
    }

    /** Called by the worker layer when a run throws; keeps the old model active. */
    fun recordError(message: String) {
        prefs.edit().putString(KEY_ERROR, message).apply()
        _status.value = loadStatus()
    }

    private fun loadStatus() = Status(
        enabled = isEnabled,
        policy = policy,
        lastRunAtMillis = prefs.getLong(KEY_LAST_RUN, 0L),
        vectorsUsed = prefs.getInt(KEY_VECTORS, 0),
        excludedWindows = prefs.getInt(KEY_EXCLUDED, 0),
        lastError = prefs.getString(KEY_ERROR, null),
    )

    companion object {
        const val RETRAIN_WINDOW_MILLIS = 30L * 24 * 60 * 60 * 1000
        const val MIN_VECTORS = EnrollmentManager.MIN_VECTORS.toInt()
        const val LABEL_OWNER = "OWNER"
        const val LABEL_INTRUDER = "INTRUDER"
        private const val KEY_ENABLED = "retraining_enabled"
        private const val KEY_POLICY = "retrain_policy"
        private const val KEY_LAST_RUN = "retrain_last_run_ms"
        private const val KEY_VECTORS = "retrain_vectors_used"
        private const val KEY_EXCLUDED = "retrain_excluded_windows"
        private const val KEY_ERROR = "retrain_last_error"
    }
}
