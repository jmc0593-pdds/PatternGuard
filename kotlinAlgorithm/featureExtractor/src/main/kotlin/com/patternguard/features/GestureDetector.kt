package com.patternguard.features

import kotlin.math.hypot

class GestureDetector(private val sessionId: SessionId, private val thresholds: GestureThresholds = GestureThresholds()) {
    private class Pending(val first: RawTouchEvent) {
        var last = first
        var path = 0.0
        var invalid = false
        val pressure = RunningStatistics()
        val size = RunningStatistics()
        fun add(event: RawTouchEvent) {
            if (!event.x.isFinite() || !event.y.isFinite()) invalid = true
            if (last.x.isFinite() && last.y.isFinite() && event.x.isFinite() && event.y.isFinite()) {
                path += hypot(event.x - last.x, event.y - last.y)
            }
            event.pressure?.takeIf { it.isFinite() && it >= 0 }?.let(pressure::add)
            event.size?.takeIf { it.isFinite() && it >= 0 }?.let(size::add)
            last = event
        }
    }
    private val active = mutableMapOf<Int, Pending>()
    private var lastTimestamp = -1L
    private var closed = false

    fun accept(event: RawTouchEvent): DetectionResult {
        check(!closed) { "Detector is closed" }
        require(event.sessionId == sessionId) { "Capture sessions must not be mixed" }
        if (event.timestampNanos < 0) return rejected(RejectionReason.INVALID_TIMESTAMP)
        require(event.timestampNanos >= lastTimestamp) { "Touch events must be chronological" }
        lastTimestamp = event.timestampNanos
        return when (event.action) {
            TouchAction.DOWN -> {
                val replaced = active.put(event.pointerId, Pending(event).also { it.add(event) }) != null
                if (replaced) rejected(RejectionReason.CANCELED) else DetectionResult(null)
            }
            TouchAction.CANCEL -> {
                if (active.remove(event.pointerId) != null) rejected(RejectionReason.CANCELED)
                else rejected(RejectionReason.UNMATCHED_TOUCH)
            }
            TouchAction.MOVE, TouchAction.UP -> {
                val pending = active[event.pointerId] ?: return rejected(RejectionReason.UNMATCHED_TOUCH)
                pending.add(event)
                if (event.action == TouchAction.MOVE) DetectionResult(null)
                else {
                    active.remove(event.pointerId)
                    complete(pending)
                }
            }
        }
    }

    fun finish(): Map<RejectionReason, Int> {
        check(!closed) { "Detector is closed" }
        closed = true
        val count = active.size
        active.clear()
        return if (count == 0) emptyMap() else mapOf(RejectionReason.INCOMPLETE to count)
    }

    private fun complete(pending: Pending): DetectionResult {
        val start = pending.first
        val end = pending.last
        val duration = (end.timestampNanos - start.timestampNanos) / 1_000_000.0
        if (duration <= 0) return rejected(RejectionReason.NONPOSITIVE_DURATION)
        val distance = hypot(end.x - start.x, end.y - start.y)
        val velocity = distance / duration
        if (pending.invalid || !distance.isFinite() || !velocity.isFinite() || !pending.path.isFinite()) {
            return rejected(RejectionReason.INVALID_GEOMETRY)
        }
        val straightness = if (pending.path > 0) distance / pending.path else 1.0
        val type = when {
            duration < thresholds.tapMaxDurationMs && distance < thresholds.tapMaxDistancePx -> GestureType.TAP
            velocity > thresholds.swipeMinVelocityPxMs && straightness >= thresholds.swipeMinStraightness -> GestureType.SWIPE
            distance >= thresholds.tapMaxDistancePx -> GestureType.SCROLL
            else -> return rejected(RejectionReason.UNCLASSIFIED)
        }
        return DetectionResult(GestureEvent(sessionId, start.timestampNanos, end.timestampNanos, type, duration,
            distance, velocity, pending.pressure.mean.takeIf { pending.pressure.count > 0 },
            pending.size.mean.takeIf { pending.size.count > 0 }))
    }

    private fun rejected(reason: RejectionReason) = DetectionResult(null, mapOf(reason to 1))
}
