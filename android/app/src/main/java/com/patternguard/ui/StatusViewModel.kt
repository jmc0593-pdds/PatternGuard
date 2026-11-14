package com.patternguard.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.patternguard.AppContainer
import kotlinx.coroutines.delay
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

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val enrollmentVectorCount = container.enrollment.state
        .map { container.enrollment.enrollmentStartedAtMillis }
        .distinctUntilChanged()
        .flatMapLatest { since -> container.repository.vectorCountSince(since) }
        .stateIn(viewModelScope, sharing, 0L)

    private val wallNow = MutableStateFlow(System.currentTimeMillis())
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
