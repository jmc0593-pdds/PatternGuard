package com.patternguard.extraction

import com.patternguard.data.CaptureSessionEntity
import com.patternguard.data.FeatureVectorEntity
import com.patternguard.data.ContextKind
import com.patternguard.data.RawContextEventEntity
import com.patternguard.data.RawGestureEventEntity
import com.patternguard.data.RawSensorEventEntity
import com.patternguard.features.*
import kotlin.math.hypot

object GuardConfig {
    const val WINDOW_NANOS = 30_000_000_000L
    const val GRACE_NANOS = 2_000_000_000L
    const val RAW_RETENTION_NANOS = 600_000_000_000L
    const val RAW_RETENTION_MILLIS = 600_000L
    const val VECTOR_RETENTION_MILLIS = 30L * 24 * 60 * 60 * 1000
    const val BUFFER_CAPACITY = 4096
    const val BATCH_SIZE = 256
    const val FUTURE_TOLERANCE_NANOS = 1_000_000L
}

interface CaptureClock {
    fun nanos(): Long
    fun millis(): Long
}

interface CaptureStore {
    suspend fun saveSession(session: CaptureSessionEntity)
    suspend fun commitSamples(session: CaptureSessionEntity, samples: List<RawSensorEventEntity>)
    suspend fun samples(session: String, start: Long, end: Long): List<RawSensorEventEntity>
    suspend fun commitGestures(session: CaptureSessionEntity, gestures: List<RawGestureEventEntity>)
    suspend fun gestures(session: String, start: Long, end: Long): List<RawGestureEventEntity>
    suspend fun commitContext(session: CaptureSessionEntity, events: List<RawContextEventEntity>)
    suspend fun contextEvents(session: String, start: Long, end: Long): List<RawContextEventEntity>
    suspend fun commitWindow(session: CaptureSessionEntity, vector: FeatureVectorEntity?)
    suspend fun cleanup(session: CaptureSessionEntity, nowMillis: Long)
}

class CaptureEngine(private val store: CaptureStore, private val clock: CaptureClock) {
    lateinit var session: CaptureSessionEntity
        private set

    suspend fun start(id: String, accel: Boolean, gyro: Boolean, touch: Boolean = false, usage: Boolean = false) {
        val start = clock.nanos()
        val initial = CaptureSessionEntity(id, start, clock.millis(), WindowConfig(GuardConfig.WINDOW_NANOS).firstCompleteStart(start),
            accelAvailable = accel, gyroAvailable = gyro, touchAvailable = touch, usageAvailable = usage)
        store.saveSession(initial)
        session = initial
        store.cleanup(session, clock.millis())
    }

    suspend fun updateAvailability(accel: Boolean, gyro: Boolean) {
        val updated = session.copy(accelAvailable = accel, gyroAvailable = gyro)
        store.saveSession(updated)
        session = updated
        check(accel || gyro) { "No motion sensors could be registered" }
    }

    suspend fun accept(samples: List<RawSensorEventEntity>, dropped: Long = 0) {
        var late = 0L
        var invalid = 0L
        var partial = 0L
        val firstWindow = WindowConfig(GuardConfig.WINDOW_NANOS).firstCompleteStart(session.startNanos)
        val accepted = samples.filter { sample ->
            require(sample.sessionId == session.id) { "Capture sessions must not be mixed" }
            when {
                sample.timestampNanos < session.startNanos || sample.timestampNanos > clock.nanos() ||
                    !hypot(hypot(sample.x, sample.y), sample.z).isFinite() || sample.kind !in setOf("ACCEL", "GYRO") -> { invalid++; false }
                sample.timestampNanos < firstWindow -> { partial++; false }
                sample.timestampNanos < session.nextWindowStart -> { late++; false }
                else -> true
            }
        }
        val updated = session.copy(samples = session.samples + accepted.size, lateSamples = session.lateSamples + late,
            invalidSamples = session.invalidSamples + invalid, droppedSamples = session.droppedSamples + dropped,
            partialSamples = session.partialSamples + partial)
        store.commitSamples(updated, accepted)
        session = updated
    }

    suspend fun acceptGestures(gestures: List<RawGestureEventEntity>, dropped: Long = 0) {
        var late = 0L
        var invalid = 0L
        var partial = 0L
        val firstWindow = WindowConfig(GuardConfig.WINDOW_NANOS).firstCompleteStart(session.startNanos)
        val nowNanos = clock.nanos()
        val accepted = gestures.filter { gesture ->
            // Stale channel rows can carry a previous session's id; count them instead of crashing.
            if (gesture.sessionId != session.id) { invalid++; return@filter false }
            // SCROLL rows may mark distance/velocity not observed (-1) when the
            // view publishes no deltas or the dt estimate is unreliable.
            val geometryValid = if (gesture.type == "SCROLL")
                (gesture.distancePx == -1.0 || gesture.distancePx.isFinite() && gesture.distancePx >= 0) &&
                    (gesture.velocityPxMs == -1.0 || gesture.velocityPxMs.isFinite() && gesture.velocityPxMs >= 0)
            else gesture.distancePx.isFinite() && gesture.distancePx >= 0 &&
                gesture.velocityPxMs.isFinite() && gesture.velocityPxMs >= 0
            when {
                gesture.timestampNanos < session.startNanos ||
                    gesture.timestampNanos > nowNanos + GuardConfig.FUTURE_TOLERANCE_NANOS ||
                    !gesture.durationMs.isFinite() || gesture.durationMs <= 0 ||
                    !geometryValid ||
                    gesture.type !in setOf("TAP", "SCROLL") -> { invalid++; false }
                gesture.timestampNanos < firstWindow -> { partial++; false }
                gesture.timestampNanos < session.nextWindowStart -> { late++; false }
                else -> true
            }
        }
        val updated = session.copy(samples = session.samples + accepted.size, lateSamples = session.lateSamples + late,
            invalidSamples = session.invalidSamples + invalid, droppedSamples = session.droppedSamples + dropped,
            partialSamples = session.partialSamples + partial)
        store.commitGestures(updated, accepted)
        session = updated
    }

    suspend fun acceptContext(events: List<RawContextEventEntity>, dropped: Long = 0) {
        var late = 0L
        var invalid = 0L
        var partial = 0L
        val firstWindow = WindowConfig(GuardConfig.WINDOW_NANOS).firstCompleteStart(session.startNanos)
        val nowNanos = clock.nanos()
        val accepted = events.filter { event ->
            if (event.sessionId != session.id) { invalid++; return@filter false }
            val kindValid = when (event.kind) {
                ContextKind.APP_SPAN -> !event.appKey.isNullOrBlank()
                ContextKind.SCREEN_SPAN -> event.interactive != null
                ContextKind.TICK -> true
            }
            when {
                event.timestampNanos < session.startNanos ||
                    event.timestampNanos > nowNanos + GuardConfig.FUTURE_TOLERANCE_NANOS ||
                    event.startNanos < 0 || event.startNanos > event.timestampNanos ||
                    event.wallClockMillis < 0 || !kindValid -> { invalid++; false }
                event.timestampNanos < firstWindow -> { partial++; false }
                event.timestampNanos < session.nextWindowStart -> { late++; false }
                else -> true
            }
        }
        val updated = session.copy(samples = session.samples + accepted.size, lateSamples = session.lateSamples + late,
            invalidSamples = session.invalidSamples + invalid, droppedSamples = session.droppedSamples + dropped,
            partialSamples = session.partialSamples + partial)
        store.commitContext(updated, accepted)
        session = updated
    }

    suspend fun finalizeThrough(completedThrough: Long) {
        while (completedThrough - session.nextWindowStart >= GuardConfig.WINDOW_NANOS) {
            val start = session.nextWindowStart
            val end = Math.addExact(start, GuardConfig.WINDOW_NANOS)
            val extractor = WindowFeatureExtractor(SessionId(session.id), start, WindowConfig(GuardConfig.WINDOW_NANOS))
            val rows = store.samples(session.id, start, end)
            val gestureRows = store.gestures(session.id, start, end)
            val contextRows = store.contextEvents(session.id, start, end)
            val merged = (rows.map { Timed(it.timestampNanos, it) } + gestureRows.map { Timed(it.timestampNanos, it) } +
                contextRows.map { Timed(it.timestampNanos, it) })
                .sortedWith(compareBy<Timed> { it.timestamp }.thenBy {
                    when (it.row) { is RawSensorEventEntity -> it.row.id; is RawGestureEventEntity -> it.row.id; is RawContextEventEntity -> it.row.id; else -> 0L }
                })
            merged.forEach { timed ->
                when (val row = timed.row) {
                    is RawSensorEventEntity -> extractor.accept(
                        RawSensorEvent(SessionId(row.sessionId), row.timestampNanos, SensorKind.valueOf(row.kind), row.x, row.y, row.z))
                    is RawGestureEventEntity -> extractor.acceptGesture(
                        // Gestures can start before the window they end in; clamp
                        // so they are not rejected as INVALID_GEOMETRY.
                        GestureEvent(SessionId(row.sessionId), maxOf(row.startNanos, start), row.timestampNanos, GestureType.valueOf(row.type),
                            row.durationMs, row.distancePx, row.velocityPxMs, meanPressure = null, meanSize = null))
                    is RawContextEventEntity -> extractor.acceptContext(
                        when (row.kind) {
                            ContextKind.APP_SPAN -> AppSpanEvent(SessionId(row.sessionId), row.startNanos, row.timestampNanos, row.appKey ?: "",
                                row.wallClockMillis, row.sessionStartMillis)
                            ContextKind.SCREEN_SPAN -> ScreenSpanEvent(SessionId(row.sessionId), row.startNanos, row.timestampNanos,
                                row.interactive ?: false, row.wallClockMillis, row.sessionStartMillis)
                            ContextKind.TICK -> ContextTickEvent(SessionId(row.sessionId), row.timestampNanos, row.wallClockMillis, row.sessionStartMillis)
                        })
                }
            }
            val result = extractor.finish(end)
            val vector = result.vectors.singleOrNull()?.let {
                FeatureVectorEntity(sessionId = session.id, windowStartNanos = start, windowEndNanos = end,
                    schemaVersion = it.metadata.schemaVersion, values = it.values.toList(),
                    accelCount = it.metadata.sensorCounts.getValue(SensorKind.ACCEL), gyroCount = it.metadata.sensorCounts.getValue(SensorKind.GYRO),
                    gestureCount = it.metadata.gestureCounts.values.sum(),
                    sourceLabels = it.metadata.availableSources.sorted().joinToString(","),
                    diagnostics = "late=${session.lateSamples}; invalid=${session.invalidSamples}; dropped=${session.droppedSamples}; rejected=${it.metadata.rejectedCounts}",
                    persistedAtMillis = clock.millis())
            }
            val updated = session.copy(nextWindowStart = end)
            store.commitWindow(updated, vector)
            session = updated
        }
        store.cleanup(session, clock.millis())
    }

    private class Timed(val timestamp: Long, val row: Any)

    suspend fun stop(error: String? = null) {
        val updated = session.copy(state = if (error == null) "STOPPED" else "ERROR", endNanos = clock.nanos(), error = error)
        store.saveSession(updated)
        session = updated
    }
}
