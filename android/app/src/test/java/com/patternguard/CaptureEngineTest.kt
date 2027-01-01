package com.patternguard

import com.patternguard.capture.MotionSensorSource
import com.patternguard.data.*
import com.patternguard.extraction.*
import com.patternguard.features.SensorKind
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class CaptureEngineTest {
    private val duration = GuardConfig.WINDOW_NANOS
    private class Clock(var time: Long = 0) : CaptureClock {
        override fun nanos() = time
        override fun millis() = time / 1_000_000
    }
    private class Store : CaptureStore {
        val rows = mutableListOf<RawSensorEventEntity>()
        val vectors = linkedMapOf<Pair<String, Long>, FeatureVectorEntity>()
        var checkpoint: CaptureSessionEntity? = null
        var fail = false
        override suspend fun saveSession(session: CaptureSessionEntity) { checkpoint = session }
        override suspend fun commitSamples(session: CaptureSessionEntity, samples: List<RawSensorEventEntity>) {
            if (fail) throw IllegalStateException("Injected persistence failure")
            rows.addAll(samples)
            checkpoint = session
        }
        override suspend fun samples(session: String, start: Long, end: Long) = rows.filter { it.sessionId == session && it.timestampNanos in start until end }
        val gestureRows = mutableListOf<RawGestureEventEntity>()
        override suspend fun commitGestures(session: CaptureSessionEntity, gestures: List<RawGestureEventEntity>) {
            if (fail) throw IllegalStateException("Injected persistence failure")
            gestureRows.addAll(gestures)
            checkpoint = session
        }
        override suspend fun gestures(session: String, start: Long, end: Long) = gestureRows.filter { it.sessionId == session && it.timestampNanos in start until end }
        val contextRows = mutableListOf<RawContextEventEntity>()
        override suspend fun commitContext(session: CaptureSessionEntity, events: List<RawContextEventEntity>) {
            if (fail) throw IllegalStateException("Injected persistence failure")
            contextRows.addAll(events)
            checkpoint = session
        }
        override suspend fun contextEvents(session: String, start: Long, end: Long) =
            contextRows.filter { it.sessionId == session && it.timestampNanos >= start && it.startNanos < end }
        override suspend fun commitWindow(session: CaptureSessionEntity, vector: FeatureVectorEntity?) {
            if (fail) throw IllegalStateException("Injected persistence failure")
            vector?.let { vectors[it.sessionId to it.windowStartNanos] = it }
            checkpoint = session
        }
        override suspend fun cleanup(session: CaptureSessionEntity, nowMillis: Long) = Unit
    }
    private fun sample(time: Long, x: Double = 1.0, session: String = "test", kind: String = "ACCEL") =
        RawSensorEventEntity(sessionId = session, timestampNanos = time, kind = kind, x = x, y = 0.0, z = 0.0, ingestedAtMillis = 0)

    @Test fun orderedBatchBoundariesAndFiniteCanonicalVector() = runTest {
        val clock = Clock()
        val store = Store()
        val engine = CaptureEngine(store, clock)
        engine.start("test", true, true)
        clock.time = duration * 2
        engine.accept(listOf(sample(duration, 9.0), sample(2, 3.0), sample(1, 1.0), sample(1, 2.0, kind = "GYRO")))
        engine.finalizeThrough(duration * 2)
        val first = store.vectors.getValue("test" to 0L)
        assertEquals(37, first.values.size)
        assertTrue(first.values.all(Double::isFinite))
        assertEquals(2.0, first.values[12], 0.0)
        assertEquals(2L, first.accelCount)
        assertEquals(1L, first.gyroCount)
        assertEquals(0.0, first.values[28], 0.0)
        assertEquals(9.0, store.vectors.getValue("test" to duration).values[12], 0.0)
        assertEquals(duration, first.windowEndNanos - first.windowStartNanos)
    }

    @Test fun failedCommitCanBeRetriedWithoutDoubleAggregation() = runTest {
        val store = Store()
        val clock = Clock()
        val engine = CaptureEngine(store, clock)
        engine.start("test", true, false)
        clock.time = duration
        engine.accept(listOf(sample(1, 7.0)))
        store.fail = true
        try { engine.finalizeThrough(duration); fail("Expected failure") } catch (_: IllegalStateException) { }
        assertEquals(0L, engine.session.nextWindowStart)
        assertTrue(store.vectors.isEmpty())
        store.fail = false
        engine.finalizeThrough(duration)
        engine.finalizeThrough(duration)
        assertEquals(1, store.vectors.size)
        assertEquals(1L, store.vectors.values.single().accelCount)
    }

    @Test fun partialAndEmptyWindowsAreNotFabricatedAndLateDataIsCounted() = runTest {
        val store = Store()
        val clock = Clock(10)
        val engine = CaptureEngine(store, clock)
        engine.start("test", true, false)
        assertEquals(duration, engine.session.nextWindowStart)
        clock.time = duration * 3
        engine.accept(listOf(sample(11)))
        engine.finalizeThrough(duration * 3)
        assertTrue(store.vectors.isEmpty())
        engine.accept(listOf(sample(duration), sample(duration * 3 + 1), sample(duration * 3, Double.NaN)), dropped = 4)
        assertEquals(1L, engine.session.lateSamples)
        assertEquals(1L, engine.session.partialSamples)
        assertEquals(2L, engine.session.invalidSamples)
        assertEquals(4L, engine.session.droppedSamples)
    }

    @Test fun sessionsCannotMixAndRestartDoesNotReuseSamples() = runTest {
        val store = Store()
        val clock = Clock()
        val engine = CaptureEngine(store, clock)
        engine.start("test", true, false)
        clock.time = duration
        engine.accept(listOf(sample(1)))
        engine.stop()
        engine.start("new", true, false)
        try { engine.accept(listOf(sample(duration))); fail("Expected mixed session rejection") } catch (_: IllegalArgumentException) { }
        engine.finalizeThrough(duration * 2)
        assertTrue(store.vectors.isEmpty())
    }

    @Test fun failedSampleCommitDoesNotAdvanceCountersOrRetainPartialWrites() = runTest {
        val store = Store()
        val clock = Clock()
        val engine = CaptureEngine(store, clock)
        engine.start("test", true, false)
        clock.time = duration
        store.fail = true
        try { engine.accept(listOf(sample(1))); fail("Expected persistence failure") } catch (_: IllegalStateException) { }
        assertEquals(0L, engine.session.samples)
        assertTrue(store.rows.isEmpty())
        store.fail = false
        engine.accept(listOf(sample(1)))
        assertEquals(1L, engine.session.samples)
    }

    @Test fun noSensorRegistrationIsRejected() = runTest {
        val engine = CaptureEngine(Store(), Clock())
        engine.start("test", false, false)
        try { engine.updateAvailability(false, false); fail("Expected unavailable sensors") } catch (_: IllegalStateException) { }
    }

    @Test fun sensorAdapterCopiesValuesWithoutChangingClockUnits() {
        val values = floatArrayOf(1f, 2f, 3f)
        val sample = MotionSensorSource.copySample("test", 123456789L, SensorKind.ACCEL, values, 100)
        values[0] = 99f
        assertEquals(1.0, sample.x, 0.0)
        assertEquals(123456789L, sample.timestampNanos)
    }

    private fun scrollGesture(time: Long, session: String = "test", distance: Double = 100.0, durationMs: Double = 50.0) =
        RawGestureEventEntity(sessionId = session, timestampNanos = time, startNanos = time - (durationMs * 1_000_000).toLong(),
            type = "SCROLL", durationMs = durationMs, distancePx = distance, velocityPxMs = distance / durationMs, ingestedAtMillis = 0)

    @Test fun accessibilityGesturesReachTheWindowVector() = runTest {
        val clock = Clock()
        val store = Store()
        val engine = CaptureEngine(store, clock)
        engine.start("test", true, true, touch = true)
        assertTrue(engine.session.touchAvailable)
        clock.time = duration * 2
        engine.accept(listOf(sample(1, 1.0)))
        engine.acceptGestures(listOf(scrollGesture(100_000_000L), scrollGesture(duration + 100_000_000L)))
        engine.finalizeThrough(duration * 2)
        val first = store.vectors.getValue("test" to 0L)
        assertEquals(1L, first.gestureCount)
        assertEquals(1.0, first.values[2], 0.0)
        assertEquals(2.0, first.values[11], 0.0)
        assertEquals(1.0 / 30.0, first.values[28], 0.0001)
        assertTrue(first.sourceLabels.contains("touch"))
        assertEquals(1L, store.vectors.getValue("test" to duration).gestureCount)
    }

    @Test fun staleUnknownAndFutureGesturesAreCountedNotFatal() = runTest {
        val clock = Clock()
        val store = Store()
        val engine = CaptureEngine(store, clock)
        engine.start("test", true, true, touch = true)
        clock.time = duration * 2
        engine.acceptGestures(listOf(
            scrollGesture(100_000_000L, session = "old"),
            scrollGesture(200_000_000L).copy(distancePx = -1.0, velocityPxMs = -1.0),
            scrollGesture(clock.time + 500_000L),
        ))
        assertEquals(1L, engine.session.invalidSamples)
        assertEquals(2, store.gestureRows.size)
        engine.finalizeThrough(duration * 2)
        val first = store.vectors.getValue("test" to 0L)
        assertEquals(1L, first.gestureCount)
        assertEquals(1.0, first.values[2], 0.0)
        assertEquals(0.0, first.values[11], 0.0)
    }

    @Test fun gesturesCrossingWindowStartAreCounted() = runTest {
        val clock = Clock()
        val store = Store()
        val engine = CaptureEngine(store, clock)
        engine.start("test", true, true, touch = true)
        clock.time = duration * 2
        // Started 400 ms before the window it ends in: clamped, not dropped.
        engine.acceptGestures(listOf(scrollGesture(duration + 100_000_000L, durationMs = 500.0)))
        engine.finalizeThrough(duration * 2)
        assertEquals(1L, store.vectors.getValue("test" to duration).gestureCount)
    }

    private fun appSpan(startNanos: Long, endNanos: Long, appKey: String = "aa", session: String = "test", wall: Long = 1_700_000_000_000L) =
        RawContextEventEntity(sessionId = session, timestampNanos = endNanos, startNanos = startNanos, kind = com.patternguard.data.ContextKind.APP_SPAN,
            appKey = appKey, wallClockMillis = wall, sessionStartMillis = wall - 120_000L, ingestedAtMillis = 0)

    @Test fun contextRowsReachTheWindowVector() = runTest {
        val clock = Clock()
        val store = Store()
        val engine = CaptureEngine(store, clock)
        engine.start("test", true, true, usage = true)
        assertTrue(engine.session.usageAvailable)
        clock.time = duration * 2
        engine.accept(listOf(sample(1, 1.0)))
        engine.acceptContext(listOf(
            appSpan(0, duration / 2),
            appSpan(duration / 2, duration, "bb"),
            appSpan(duration, duration + 100_000_000L),
        ))
        assertEquals(3, store.contextRows.size)
        engine.finalizeThrough(duration * 2)
        val first = store.vectors.getValue("test" to 0L)
        assertEquals(37, first.values.size)
        assertEquals(2.0, first.values[29], 0.0)
        assertEquals(2.0, first.values[30], 0.0)
        assertEquals(1.0, first.values[31], 0.001)
        assertEquals(2.0, first.values[34], 0.01)
        assertTrue(first.sourceLabels.contains("usage"))
        val second = store.vectors.getValue("test" to duration)
        assertEquals(1.0, second.values[29], 0.0)
    }

    @Test fun malformedAndStaleContextRowsAreCountedNotFatal() = runTest {
        val clock = Clock()
        val store = Store()
        val engine = CaptureEngine(store, clock)
        engine.start("test", true, true, usage = true)
        clock.time = duration * 2
        engine.acceptContext(listOf(
            appSpan(0, 100_000_000L, session = "old"),
            appSpan(0, 100_000_000L).copy(appKey = null),
            appSpan(200_000_000L, 100_000_000L),
            appSpan(0, clock.time + 2_000_000L),
        ))
        assertEquals(4L, engine.session.invalidSamples)
        assertTrue(store.contextRows.isEmpty())
    }

    @Test fun converterPreservesDoublePrecisionAndRejectsInvalidPayloads() {
        val converter = VectorConverters()
        val values = List(29) { it / 7.0 }
        assertEquals(values, converter.decode(converter.encode(values)))
        try { converter.encode(List(29) { Double.NaN }); fail("Expected invalid vector") } catch (_: IllegalArgumentException) { }
    }
}
