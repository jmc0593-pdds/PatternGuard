package com.patternguard.enrollment

import android.content.SharedPreferences
import com.patternguard.data.CaptureRepository
import com.patternguard.data.ScoreLogEntity
import com.patternguard.features.FeatureSchema
import com.patternguard.features.FeatureSet
import com.patternguard.isolationforest.IsolationForest
import com.patternguard.isolationforest.IsolationForestConfig
import com.patternguard.model.ModelArtifact
import com.patternguard.model.ModelStore
import com.patternguard.model.Scorer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.time.Instant

/**
 * Owner-baseline enrollment per docs/architecture/android_app/enrollment.md.
 *
 * States: IDLE -> ENROLLING -> CALIBRATING -> ACTIVE. Enrollment data is
 * owner-only by construction; there are no labeled intruder samples. The
 * calibrated threshold is the 95th percentile of owner calibration scores
 * (operating point fpr_05): a 5% calibration target does not guarantee 5%
 * false positives on unseen sessions.
 */
class EnrollmentManager(
    private val repository: CaptureRepository,
    private val modelStore: ModelStore,
    private val scorer: Scorer,
    private val prefs: SharedPreferences,
    private val nowMillis: () -> Long,
) {
    enum class State { IDLE, ENROLLING, CALIBRATING, ACTIVE }

    data class Result(
        val trainingVectors: Int,
        val calibrationVectors: Int,
        val threshold: Double,
        val lowConfidence: Boolean,
        val earlyFinish: Boolean,
    )

    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<State> = _state.asStateFlow()
    private val _result = MutableStateFlow<Result?>(null)
    val result: StateFlow<Result?> = _result.asStateFlow()

    val enrollmentStartedAtMillis: Long get() = prefs.getLong(KEY_STARTED, 0L)

    fun startEnrollment() {
        check(_state.value == State.IDLE || _state.value == State.ACTIVE) {
            "Enrollment can only start from IDLE or ACTIVE (recalibration)"
        }
        prefs.edit().putString(KEY_STATE, State.ENROLLING.name)
            .putLong(KEY_STARTED, nowMillis()).apply()
        _result.value = null
        _state.value = State.ENROLLING
    }

    fun cancelEnrollment() {
        check(_state.value == State.ENROLLING) { "Not enrolling" }
        setState(if (modelStore.load() != null) State.ACTIVE else State.IDLE)
    }

    /**
     * Trains the baseline on vectors collected since enrollment start:
     * chronological 80% train / 20% calibration split, deterministic
     * IsolationForest.fit, threshold = 95th percentile of calibration scores.
     */
    suspend fun finishEnrollment(early: Boolean = false): Result {
        check(_state.value == State.ENROLLING) { "Not enrolling" }
        setState(State.CALIBRATING)
        try {
            return withContext(Dispatchers.Default) {
                val vectors = repository.vectorsSince(enrollmentStartedAtMillis)
                require(vectors.isNotEmpty()) { "No vectors collected yet" }
                val inputs = vectors.map {
                    FeatureSchema.project(it.values.toDoubleArray(), FeatureSet.MOTION_ONLY)
                }
                val splitAt = CalibrationMath.trainSplitIndex(inputs.size)
                val train = inputs.subList(0, splitAt)
                val calibration = if (splitAt < inputs.size) inputs.subList(splitAt, inputs.size) else train
                val config = IsolationForestConfig()
                val forest = IsolationForest.fit(train, config)
                val scores = forest.scoreAll(calibration.toList()).sorted()
                val degenerate = scores.first() == scores.last()
                // Degenerate calibration scores fall back to that score and flag
                // low confidence; never invent a percentile.
                val threshold = CalibrationMath.threshold(scores, CALIBRATION_QUANTILE)
                val finishedEarly = early || !minimumsMet(vectors.size.toLong(), nowMillis() - enrollmentStartedAtMillis)
                val result = Result(
                    trainingVectors = train.size,
                    calibrationVectors = calibration.size,
                    threshold = threshold,
                    lowConfidence = degenerate || finishedEarly,
                    earlyFinish = finishedEarly,
                )
                currentCoroutineContext().ensureActive()
                modelStore.swap(
                    ModelArtifact(
                        forest = forest.export(config),
                        threshold = threshold,
                        operatingPoint = OPERATING_POINT,
                        trainedAtIso = Instant.ofEpochMilli(nowMillis()).toString(),
                        trainingVectors = train.size,
                        calibrationVectors = calibration.size,
                    )
                )
                scorer.invalidate()
                setState(State.ACTIVE)
                _result.value = result
                result
            }
        } finally {
            if (_state.value == State.CALIBRATING) setState(State.ENROLLING)
        }
    }

    /**
     * Observation-mode scoring for a committed window. Returns true and logs
     * the score only when a baseline exists (state ACTIVE). The score is an
     * anomaly score, not a probability of owner identity.
     */
    suspend fun scoreWindow(entity: com.patternguard.data.FeatureVectorEntity): Boolean {
        if (_state.value != State.ACTIVE) return false
        val evaluation = scorer.evaluate(entity.values) ?: return false
        repository.insertScore(
            ScoreLogEntity(
                sessionId = entity.sessionId,
                windowStartNanos = entity.windowStartNanos,
                windowEndNanos = entity.windowEndNanos,
                score = evaluation.score,
                threshold = evaluation.threshold,
                alert = evaluation.alert,
                persistedAtMillis = nowMillis(),
            )
        )
        return true
    }

    /** Removes the model and all training data. Irreversible. */
    suspend fun reset() {
        check(_state.value != State.CALIBRATING) { "Calibration is running" }
        modelStore.reset()
        scorer.invalidate()
        repository.purgeTrainingData()
        _result.value = null
        setState(State.IDLE)
    }

    fun minimumsMet(vectorCount: Long, elapsedMillis: Long): Boolean =
        vectorCount >= MIN_VECTORS && elapsedMillis >= MIN_DURATION_MILLIS

    private fun loadState(): State =
        runCatching { State.valueOf(prefs.getString(KEY_STATE, State.IDLE.name)!!) }
            .getOrDefault(State.IDLE)
            .let { if (it == State.CALIBRATING) State.ENROLLING else it }

    private fun setState(state: State) {
        prefs.edit().putString(KEY_STATE, state.name).apply()
        _state.value = state
    }

    companion object {
        const val MIN_VECTORS = 300L
        const val MIN_DURATION_MILLIS = 4L * 60 * 60 * 1000
        const val TRAIN_FRACTION = 0.8
        const val CALIBRATION_QUANTILE = 0.95
        const val OPERATING_POINT = "fpr_05"
        private const val KEY_STATE = "enrollment_state"
        private const val KEY_STARTED = "enrollment_started_ms"
    }
}
