package com.patternguard

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.patternguard.data.*
import com.patternguard.extraction.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PipelineInstrumentedTest {
    private val duration = GuardConfig.WINDOW_NANOS
    private class Clock(var time: Long = 0) : CaptureClock {
        override fun nanos() = time
        private val baseMillis = System.currentTimeMillis()
        override fun millis() = baseMillis + time / 1_000_000
    }

    @Test fun roomPipelineIsIdempotentOrderedAndRetainsMetadata() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<PatternGuardApplication>()
        val db = Room.inMemoryDatabaseBuilder(context, PatternGuardDatabase::class.java).build()
        try {
            val repository = CaptureRepository(db)
            val clock = Clock()
            val engine = CaptureEngine(repository, clock)
            engine.start("instrumented", true, true)
            clock.time = duration * 2
            engine.accept(listOf(sample("instrumented", 3, 5.0), sample("instrumented", 1, 1.0), sample("instrumented", duration, 9.0)))
            engine.finalizeThrough(duration)
            val vector = repository.latestVector.first()!!
            assertEquals(3.0, vector.values[12], 0.0)
            assertEquals(com.patternguard.features.FeatureSchema.VECTOR_LENGTH, vector.values.size)
            assertEquals("accel", vector.sourceLabels)
            assertEquals(2L, vector.accelCount)
            assertEquals(0L, vector.gyroCount)
            assertEquals(duration, db.captureDao().session("instrumented")!!.nextWindowStart)
            repository.commitWindow(engine.session, vector.copy(id = 0))
            assertEquals(1L, repository.vectorCount.first())
            engine.finalizeThrough(duration * 2)
            assertEquals(2L, repository.vectorCount.first())
            assertEquals(9.0, repository.latestVector.first()!!.values[12], 0.0)
            val old = sample("old-boot", 9_000_000_000_000L, 1.0).copy(ingestedAtMillis = clock.millis() - 700_000)
            db.captureDao().insertSamples(listOf(old))
            repository.cleanup(engine.session, clock.millis())
            assertTrue(db.captureDao().samples("old-boot", 0, Long.MAX_VALUE).isEmpty())
        } finally { db.close() }
    }

    private fun sample(session: String, time: Long, x: Double) = RawSensorEventEntity(
        sessionId = session, timestampNanos = time, kind = "ACCEL", x = x, y = 0.0, z = 0.0,
        ingestedAtMillis = 1_800_000_000_000L)
}
