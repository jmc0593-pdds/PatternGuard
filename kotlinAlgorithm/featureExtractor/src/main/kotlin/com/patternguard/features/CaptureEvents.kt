package com.patternguard.features

@JvmInline
value class SessionId(val value: String) {
    init { require(value.isNotBlank()) { "Session identity must not be blank" } }
}

enum class TouchAction { DOWN, MOVE, UP, CANCEL }
enum class SensorKind { ACCEL, GYRO }
enum class GestureType { TAP, SWIPE, SCROLL }
enum class RejectionReason { CANCELED, INCOMPLETE, UNCLASSIFIED, NONPOSITIVE_DURATION, INVALID_GEOMETRY, INVALID_SENSOR, UNMATCHED_TOUCH, INVALID_TIMESTAMP }

sealed interface CaptureEvent {
    val sessionId: SessionId
    val timestampNanos: Long
}

data class RawTouchEvent(
    override val sessionId: SessionId,
    override val timestampNanos: Long,
    val action: TouchAction,
    val x: Double,
    val y: Double,
    val pressure: Double? = null,
    val size: Double? = null,
    val pointerId: Int = 0,
) : CaptureEvent

data class RawSensorEvent(
    override val sessionId: SessionId,
    override val timestampNanos: Long,
    val kind: SensorKind,
    val x: Double,
    val y: Double,
    val z: Double,
) : CaptureEvent

data class GestureEvent(
    val sessionId: SessionId,
    val startTimestampNanos: Long,
    val endTimestampNanos: Long,
    val type: GestureType,
    val durationMs: Double,
    val distancePx: Double,
    val velocityPxMs: Double,
    val meanPressure: Double?,
    val meanSize: Double?,
)

data class GestureThresholds(
    val tapMaxDurationMs: Double = 200.0,
    val tapMaxDistancePx: Double = 20.0,
    val swipeMinVelocityPxMs: Double = 2.0,
    val swipeMinStraightness: Double = 0.7,
) {
    init {
        require(tapMaxDurationMs.isFinite() && tapMaxDurationMs > 0)
        require(tapMaxDistancePx.isFinite() && tapMaxDistancePx > 0)
        require(swipeMinVelocityPxMs.isFinite() && swipeMinVelocityPxMs >= 0)
        require(swipeMinStraightness.isFinite() && swipeMinStraightness in 0.0..1.0)
    }
}

data class DetectionResult(val gesture: GestureEvent?, val rejected: Map<RejectionReason, Int> = emptyMap())
