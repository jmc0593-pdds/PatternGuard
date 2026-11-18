package com.patternguard

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.patternguard.data.*
import com.patternguard.enrollment.*
import com.patternguard.features.FeatureSchema
import com.patternguard.features.FeatureSet
import com.patternguard.isolationforest.IsolationForest
import com.patternguard.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class EnrollmentLifecycleTest {
    private class Fixture : AutoCloseable {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "enrollment-test-${System.nanoTime()}"
        val directory = File(context.cacheDir, name).apply { mkdirs() }
        val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        val db = Room.inMemoryDatabaseBuilder(context, PatternGuardDatabase::class.java).build()
        val repository = CaptureRepository(db)
        val store = ModelStore(directory)
        val scorer = Scorer(store)
        var now = 1_800_000_000_000L
        var onNow: () -> Unit = {}
        fun manager() = EnrollmentManager(repository, store, scorer, prefs) { onNow(); now }
        fun vector(index: Int, constant: Boolean = false) = FeatureVectorEntity(
            sessionId = name, windowStartNanos = index * 30_000_000_000L,
            windowEndNanos = (index + 1) * 30_000_000_000L,
            schemaVersion = FeatureSchema.VERSION,
            values = List(29) { col -> if (constant) 0.0 else ((index * 7 + col) % 23).toDouble() },
            accelCount = 10, gyroCount = 10, sourceLabels = "accel,gyro",
            diagnostics = "synthetic", persistedAtMillis = now + index,
        )
        suspend fun seed(count: Int, constant: Boolean = false) {
            (0 until count).reversed().forEach { db.captureDao().saveVector(vector(it, constant)) }
        }
        override fun close() {
            db.close()
            prefs.edit().clear().commit()
            context.deleteSharedPreferences(name)
            directory.deleteRecursively()
        }
    }

    @Test fun chronologicalTrainingReloadAndObservationScoring() = runBlocking {
        Fixture().use { f ->
            val manager = f.manager()
            manager.startEnrollment()
            f.seed(20)
            val result = manager.finishEnrollment()
            assertEquals(16, result.trainingVectors)
            assertEquals(4, result.calibrationVectors)
            assertEquals(EnrollmentManager.State.ACTIVE, f.manager().state.value)
            val inputs = (0 until 20).map { FeatureSchema.project(f.vector(it).values.toDoubleArray(), FeatureSet.MOTION_ONLY) }
            val expected = IsolationForest.fit(inputs.take(16))
            val scores = expected.scoreAll(inputs.drop(16)).sorted()
            assertEquals(CalibrationMath.threshold(scores, 0.95), result.threshold, 0.0)
            val loaded = IsolationForest.restore(f.store.load()!!.forest)
            inputs.forEach { assertEquals(expected.anomalyScore(it), loaded.anomalyScore(it), 0.0) }
            f.scorer.invalidate()
            assertTrue(manager.scoreWindow(f.vector(21)))
            val logged = f.repository.latestScore.first()!!
            assertEquals(logged.score > logged.threshold, logged.alert)
            manager.startEnrollment()
            manager.cancelEnrollment()
            assertEquals(EnrollmentManager.State.ACTIVE, manager.state.value)
        }
    }

    @Test fun emptyFailureIsRetryableAndEarlyDegenerateBaselineIsFlagged() = runBlocking {
        Fixture().use { f ->
            val manager = f.manager()
            manager.startEnrollment()
            try { manager.finishEnrollment(); fail("Empty enrollment must fail") } catch (_: IllegalArgumentException) { }
            assertEquals(EnrollmentManager.State.ENROLLING, manager.state.value)
            f.seed(1, constant = true)
            val result = manager.finishEnrollment(early = true)
            assertTrue(result.lowConfidence)
            assertTrue(result.earlyFinish)
            assertEquals(1, result.trainingVectors)
            assertEquals(1, result.calibrationVectors)
            assertFalse(manager.minimumsMet(299, Long.MAX_VALUE))
            assertFalse(manager.minimumsMet(300, 0))
            assertTrue(manager.minimumsMet(300, EnrollmentManager.MIN_DURATION_MILLIS))
            manager.startEnrollment()
            assertTrue(manager.finishEnrollment(early = true).lowConfidence)
        }
    }

    @Test fun minimumDataFinishIsNotEarlyAndResetOnlyPurgesFixture() = runBlocking {
        Fixture().use { f ->
            val manager = f.manager()
            manager.startEnrollment()
            f.seed(300)
            f.now += EnrollmentManager.MIN_DURATION_MILLIS
            val result = manager.finishEnrollment()
            assertFalse(result.earlyFinish)
            assertEquals(240, result.trainingVectors)
            assertEquals(60, result.calibrationVectors)
            val legacy = File(f.directory, "${ModelStore.FILE_NAME}.tmp").apply { writeText("legacy model temporary data") }
            manager.reset()
            assertEquals(EnrollmentManager.State.IDLE, manager.state.value)
            assertNull(f.store.load())
            assertFalse(legacy.exists())
            assertEquals(0L, f.repository.vectorCount.first())
        }
    }

    @Test fun cancelledAndInterruptedEnrollmentRecovers() = runBlocking {
        Fixture().use { f ->
            val manager = f.manager()
            manager.startEnrollment()
            manager.cancelEnrollment()
            assertEquals(EnrollmentManager.State.IDLE, manager.state.value)
            f.prefs.edit().putString("enrollment_state", "CALIBRATING").commit()
            assertEquals(EnrollmentManager.State.ENROLLING, f.manager().state.value)
        }
    }

    @Test fun failedReplacementPreservesBaselineAndEnrollmentCanRetry() = runBlocking {
        Fixture().use { f ->
            val manager = f.manager()
            manager.startEnrollment()
            f.seed(10)
            manager.finishEnrollment(early = true)
            val before = f.store.load()!!.toJson().toString()
            manager.startEnrollment()
            val blocker = File(f.directory, "${ModelStore.FILE_NAME}.new").apply { mkdirs() }
            File(blocker, "blocker").writeText("test")
            try { manager.finishEnrollment(); fail("Write must fail") } catch (_: java.io.IOException) { }
            assertEquals(EnrollmentManager.State.ENROLLING, manager.state.value)
            assertEquals(before, f.store.load()!!.toJson().toString())
            blocker.deleteRecursively()
            manager.finishEnrollment(early = true)
            assertEquals(EnrollmentManager.State.ACTIVE, manager.state.value)
        }
    }

    @Test fun coroutineCancellationBeforePublicationPreservesPreviousBaseline() = runBlocking {
        Fixture().use { f ->
            val manager = f.manager()
            manager.startEnrollment()
            f.seed(10)
            manager.finishEnrollment()
            val before = f.store.load()!!.toJson().toString()
            manager.startEnrollment()
            val job = launch(start = CoroutineStart.LAZY) { manager.finishEnrollment() }
            f.onNow = { job.cancel() }
            job.start()
            job.join()
            f.onNow = {}
            assertTrue(job.isCancelled)
            assertEquals(EnrollmentManager.State.ENROLLING, manager.state.value)
            assertEquals(before, f.store.load()!!.toJson().toString())
        }
    }

    @Test fun corruptBaselineIsReportedWithoutStoppingWindowCommits() = runBlocking {
        Fixture().use { f ->
            val manager = f.manager()
            manager.startEnrollment()
            f.seed(10)
            manager.finishEnrollment()
            File(f.directory, ModelStore.FILE_NAME).writeText("broken baseline")
            f.scorer.invalidate()
            f.repository.onVectorCommitted = { manager.scoreWindow(it) }
            val session = CaptureSessionEntity(f.name, 0, f.now, 30_000_000_000L)
            f.repository.commitWindow(session, f.vector(10))
            assertEquals(11L, f.repository.vectorCount.first())
            assertNotNull(f.repository.scoringError.value)
            assertNull(f.repository.latestScore.first())
            manager.startEnrollment()
            manager.finishEnrollment()
            f.repository.commitWindow(session, f.vector(11))
            assertEquals(12L, f.repository.vectorCount.first())
            assertNotNull(f.repository.latestScore.first())
            assertNull(f.repository.scoringError.value)
        }
    }

    @Test fun scoringFailureDoesNotUndoCommittedVectorAndCancellationPropagates() = runBlocking {
        Fixture().use { f ->
            val session = CaptureSessionEntity(f.name, 0, f.now, 30_000_000_000L)
            f.repository.onVectorCommitted = { throw IllegalStateException("synthetic scoring failure") }
            f.repository.commitWindow(session, f.vector(0))
            assertEquals(1L, f.repository.vectorCount.first())
            assertNotNull(f.repository.scoringError.value)
            f.repository.onVectorCommitted = {}
            f.repository.commitWindow(session, f.vector(2))
            assertNull(f.repository.scoringError.value)
            f.repository.onVectorCommitted = { throw CancellationException("cancelled") }
            try { f.repository.commitWindow(session, f.vector(1)); fail("Cancellation must propagate") }
            catch (_: CancellationException) { }
            assertEquals(3L, f.repository.vectorCount.first())
        }
    }
}
