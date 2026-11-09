package com.patternguard.features

data class WindowConfig(val durationNanos: Long = 15_000_000_000L) {
    init { require(durationNanos > 0) { "Window duration must be positive" } }
    fun firstCompleteStart(sessionStartNanos: Long): Long {
        require(sessionStartNanos >= 0)
        val remainder = sessionStartNanos % durationNanos
        return if (remainder == 0L) sessionStartNanos else Math.addExact(sessionStartNanos, durationNanos - remainder)
    }
}
