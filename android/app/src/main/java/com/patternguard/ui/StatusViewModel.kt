package com.patternguard.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.patternguard.AppContainer
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class StatusViewModel(val container: AppContainer) : ViewModel() {
    private val sharing = SharingStarted.WhileSubscribed(5_000)
    val session = container.repository.latestSession.stateIn(viewModelScope, sharing, null)
    val vector = container.repository.latestVector.stateIn(viewModelScope, sharing, null)
    val count = container.repository.vectorCount.stateIn(viewModelScope, sharing, 0L)
    val latestScore = container.repository.latestScore.stateIn(viewModelScope, sharing, null)
    val error = container.captureError.asStateFlow()
    val enrollmentState = container.enrollment.state
    val enrollmentResult = container.enrollment.result
    val recoveryReason = container.enrollment.recoveryReason
    val enrollmentStartedAtMillis get() = container.enrollment.enrollmentStartedAtMillis
    val scoringError = container.repository.scoringError
    val retrainStatus = container.retrain.status
    val pendingAnomalyCount = container.repository.unreviewedAnomalyCount
        .stateIn(viewModelScope, sharing, 0L)
    val reviewedAnomalyCount = container.repository.reviewedAnomalyCount
        .stateIn(viewModelScope, sharing, 0L)
    private val wallNow = MutableStateFlow(System.currentTimeMillis())
    val recentScores = container.repository.recentScores(RECENT_SCORES_LIMIT)
        .stateIn(viewModelScope, sharing, emptyList())
    val recentAlertCount = combine(recentScores, wallNow) { scores, now ->
        scores.count { it.alert && it.persistedAtMillis >= now - ALERT_WINDOW_MILLIS }
    }.stateIn(viewModelScope, sharing, 0)
    val captureConsent = container.captureConsent
    private val _pendingAnomalies = MutableStateFlow<List<com.patternguard.data.UnreviewedAnomaly>>(emptyList())
    val pendingAnomalies = _pendingAnomalies.asStateFlow()
    private val _reviewedAnomalies = MutableStateFlow<List<com.patternguard.data.UnreviewedAnomaly>>(emptyList())
    val reviewedAnomalies = _reviewedAnomalies.asStateFlow()
    private val _retrainError = MutableStateFlow<String?>(null)
    val retrainError = _retrainError.asStateFlow()
    private val _enrollmentError = MutableStateFlow<String?>(null)
    val enrollmentError = _enrollmentError.asStateFlow()
    private val _enrollmentBusy = MutableStateFlow(false)
    val enrollmentBusy = _enrollmentBusy.asStateFlow()
    private val _retrainBusy = MutableStateFlow(false)
    val retrainBusy = _retrainBusy.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                container.ready.await()
                _pendingAnomalies.value = container.repository.unreviewedAnomalies()
            } catch (_: Exception) { }
        }
        viewModelScope.launch {
            // Refresh the bounded review list whenever the pending count changes.
            pendingAnomalyCount.collect { refreshAnomalies() }
        }
        viewModelScope.launch {
            reviewedAnomalyCount.collect { refreshReviewed() }
        }
    }

    private suspend fun refreshAnomalies() {
        _pendingAnomalies.value = runCatching { container.repository.unreviewedAnomalies() }
            .getOrDefault(emptyList())
    }

    private suspend fun refreshReviewed() {
        _reviewedAnomalies.value = runCatching { container.repository.reviewedAnomalies() }
            .getOrDefault(emptyList())
    }

    fun setCaptureConsent(granted: Boolean) {
        container.setCaptureConsent(granted)
    }

    fun startEnrollment() = enrollmentAction { container.enrollment.startEnrollment() }
    fun finishEnrollment(early: Boolean) = enrollmentAction { container.enrollment.finishEnrollment(early) }
    fun recoverBaseline() = enrollmentAction { container.enrollment.recoverBaseline() }
    fun cancelEnrollment() = enrollmentAction { container.enrollment.cancelEnrollment() }
    fun resetBaseline() = enrollmentAction { container.enrollment.reset() }

    fun labelAnomaly(vectorId: Long, ownerConfirmed: Boolean) = retrainAction {
        container.retrain.labelAnomaly(vectorId, ownerConfirmed)
    }
    fun labelAllPending(ownerConfirmed: Boolean) = retrainAction {
        container.retrain.labelAllPendingAnomalies(ownerConfirmed)
    }
    fun retrainNow() = retrainAction { container.retrain.retrainNow() }
    fun setRetrainingEnabled(enabled: Boolean) = retrainAction { container.retrain.setEnabled(enabled) }
    fun setRetrainPolicy(policy: com.patternguard.retrain.RetrainManager.Policy) =
        retrainAction { container.retrain.setPolicy(policy) }

    private fun retrainAction(action: suspend () -> Unit) {
        if (_retrainBusy.value) return
        _retrainBusy.value = true
        _retrainError.value = null
        viewModelScope.launch {
            try {
                container.ready.await()
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _retrainError.value = "Baseline retraining operation failed. The previous model remains active."
            } finally {
                _retrainBusy.value = false
            }
        }
    }

    private fun enrollmentAction(action: suspend () -> Unit) {
        if (_enrollmentBusy.value) return
        _enrollmentBusy.value = true
        _enrollmentError.value = null
        viewModelScope.launch {
            try {
                container.ready.await()
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _enrollmentError.value = "Baseline operation failed. Check the current state and retry. Capture data was not reset unless a reset was confirmed."
            } finally {
                _enrollmentBusy.value = false
            }
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val enrollmentVectorCount = container.enrollment.state
        .map { container.enrollment.enrollmentStartedAtMillis }
        .distinctUntilChanged()
        .flatMapLatest { since -> container.repository.vectorCountSince(since) }
        .stateIn(viewModelScope, sharing, 0L)

    private companion object {
        const val RECENT_SCORES_LIMIT = 60
        const val ALERT_WINDOW_MILLIS = 10 * 60 * 1_000L
    }
    val enrollmentElapsed = combine(enrollmentState, wallNow) { _, now ->
        (now - container.enrollment.enrollmentStartedAtMillis).coerceAtLeast(0)
    }.stateIn(viewModelScope, sharing, 0L)

    private val time = MutableStateFlow(container.clock.nanos())
    val now = time.asStateFlow()
    init {
        viewModelScope.launch {
            while (true) {
                time.value = container.clock.nanos()
                wallNow.value = System.currentTimeMillis()
                delay(500)
            }
        }
    }
}
