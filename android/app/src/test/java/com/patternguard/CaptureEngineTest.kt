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
        assertEquals(29, first.values.size)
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

    @Test fun converterPreservesDoublePrecisionAndRejectsInvalidPayloads() {
        val converter = VectorConverters()
        val values = List(29) { it / 7.0 }
        assertEquals(values, converter.decode(converter.encode(values)))
        try { converter.encode(List(29) { Double.NaN }); fail("Expected invalid vector") } catch (_: IllegalArgumentException) { }
    }
}
