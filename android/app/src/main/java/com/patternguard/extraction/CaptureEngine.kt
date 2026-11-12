package com.patternguard.extraction

import com.patternguard.data.CaptureSessionEntity
import com.patternguard.data.FeatureVectorEntity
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
}

interface CaptureClock {
    fun nanos(): Long
    fun millis(): Long
}

interface CaptureStore {
    suspend fun saveSession(session: CaptureSessionEntity)
    suspend fun commitSamples(session: CaptureSessionEntity, samples: List<RawSensorEventEntity>)
    suspend fun samples(session: String, start: Long, end: Long): List<RawSensorEventEntity>
    suspend fun commitWindow(session: CaptureSessionEntity, vector: FeatureVectorEntity?)
    suspend fun cleanup(session: CaptureSessionEntity, nowMillis: Long)
}

class CaptureEngine(private val store: CaptureStore, private val clock: CaptureClock) {
    lateinit var session: CaptureSessionEntity
        private set

    suspend fun start(id: String, accel: Boolean, gyro: Boolean) {
        val start = clock.nanos()
        val initial = CaptureSessionEntity(id, start, clock.millis(), WindowConfig(GuardConfig.WINDOW_NANOS).firstCompleteStart(start),
            accelAvailable = accel, gyroAvailable = gyro)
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

    suspend fun finalizeThrough(completedThrough: Long) {
        while (completedThrough - session.nextWindowStart >= GuardConfig.WINDOW_NANOS) {
            val start = session.nextWindowStart
            val end = Math.addExact(start, GuardConfig.WINDOW_NANOS)
            val rows = store.samples(session.id, start, end)
            val events = rows.sortedWith(compareBy<RawSensorEventEntity> { it.timestampNanos }.thenBy { it.id }).map {
                RawSensorEvent(SessionId(it.sessionId), it.timestampNanos, SensorKind.valueOf(it.kind), it.x, it.y, it.z)
            }
            val result = WindowFeatureExtractor.extractBatch(SessionId(session.id), start, end, events, WindowConfig(GuardConfig.WINDOW_NANOS))
            val vector = result.vectors.singleOrNull()?.let {
                FeatureVectorEntity(sessionId = session.id, windowStartNanos = start, windowEndNanos = end,
                    schemaVersion = it.metadata.schemaVersion, values = it.values.toList(),
                    accelCount = it.metadata.sensorCounts.getValue(SensorKind.ACCEL), gyroCount = it.metadata.sensorCounts.getValue(SensorKind.GYRO),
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

    suspend fun stop(error: String? = null) {
        val updated = session.copy(state = if (error == null) "STOPPED" else "ERROR", endNanos = clock.nanos(), error = error)
        store.saveSession(updated)
        session = updated
    }
}
