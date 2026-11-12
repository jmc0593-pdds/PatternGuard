package com.patternguard.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.patternguard.AppContainer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class StatusViewModel(container: AppContainer) : ViewModel() {
    private val sharing = SharingStarted.WhileSubscribed(5_000)
    val session = container.repository.latestSession.stateIn(viewModelScope, sharing, null)
    val vector = container.repository.latestVector.stateIn(viewModelScope, sharing, null)
    val count = container.repository.vectorCount.stateIn(viewModelScope, sharing, 0L)
    val error = container.captureError.asStateFlow()
    private val time = MutableStateFlow(container.clock.nanos())
    val now = time.asStateFlow()
    init {
        viewModelScope.launch {
            while (true) {
                time.value = container.clock.nanos()
                delay(500)
            }
        }
    }
}
