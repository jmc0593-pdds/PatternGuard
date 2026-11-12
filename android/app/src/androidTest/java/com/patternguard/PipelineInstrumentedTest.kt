package com.patternguard

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.patternguard.data.*
import com.patternguard.extraction.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PipelineInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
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
            assertEquals(29, vector.values.size)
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

    @Test fun persistedSyntheticVectorReachesTheScreen() = runBlocking<Unit> {
        val container = compose.activity.application.let { (it as PatternGuardApplication).container }
        container.ready.await()
        val id = "ui-test-${System.nanoTime()}"
        val clock = Clock()
        val engine = CaptureEngine(container.repository, clock)
        try {
            engine.start(id, true, false)
            clock.time = duration
            engine.accept(listOf(sample(id, 1, 7.0)))
            engine.finalizeThrough(duration)
            engine.stop()
            compose.waitForIdle()
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("Latest persisted vector"))
            compose.onNodeWithText("Latest persisted vector").assertExists()
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("acc_mean_x: 7.000000"))
            compose.onNodeWithText("acc_mean_x: 7.000000").assertIsDisplayed()
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("gyro_mean_x: 0.000000 (not observed)"))
            compose.onNodeWithText("gyro_mean_x: 0.000000 (not observed)").assertIsDisplayed()
        } finally {
            container.database.openHelper.writableDatabase.apply {
                delete("feature_vector", "sessionId = ?", arrayOf(id))
                delete("raw_sensor_event", "sessionId = ?", arrayOf(id))
                delete("capture_session", "id = ?", arrayOf(id))
            }
        }
    }

    private fun sample(session: String, time: Long, x: Double) = RawSensorEventEntity(
        sessionId = session, timestampNanos = time, kind = "ACCEL", x = x, y = 0.0, z = 0.0,
        ingestedAtMillis = 1_800_000_000_000L)
}
