package com.patternguard

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.patternguard.data.*
import com.patternguard.enrollment.EnrollmentManager
import com.patternguard.features.FeatureSchema
import com.patternguard.model.ModelStore
import com.patternguard.model.Scorer
import com.patternguard.retrain.RetrainManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * Synthetic retraining lifecycle checks on the PatternGuard AVD: eligibility
 * under STRICT/ADAPTIVE, skip reasons, label-driven eligibility changes, and
 * status persistence. Does not verify WorkManager timing.
 */
class RetrainLifecycleTest {
    private class Fixture : AutoCloseable {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "retrain-test-${System.nanoTime()}"
        val directory = File(context.cacheDir, name).apply { mkdirs() }
        val enrollPrefs = context.getSharedPreferences("$name-enroll", Context.MODE_PRIVATE)
        val retrainPrefs = context.getSharedPreferences("$name-retrain", Context.MODE_PRIVATE)
        val db = Room.inMemoryDatabaseBuilder(context, PatternGuardDatabase::class.java).build()
        val repository = CaptureRepository(db)
        val store = ModelStore(directory)
        val scorer = Scorer(store)
        var now = 1_800_000_000_000L
        var enrollmentState = EnrollmentManager.State.ACTIVE
        fun retrain() = RetrainManager(
            repository = repository,
            modelStore = store,
            scorer = scorer,
            prefs = retrainPrefs,
            enrollmentState = { enrollmentState },
            nowMillis = { now },
        )
        fun vector(index: Int, persistedAt: Long = now + index) = FeatureVectorEntity(
            sessionId = name, windowStartNanos = index * 30_000_000_000L,
            windowEndNanos = (index + 1) * 30_000_000_000L,
            schemaVersion = FeatureSchema.VERSION,
            values = List(FeatureSchema.VECTOR_LENGTH) { col -> ((index * 7 + col) % 23).toDouble() },
            accelCount = 10, gyroCount = 10, sourceLabels = "accel,gyro",
            diagnostics = "synthetic", persistedAtMillis = persistedAt,
        )
        suspend fun saveVectors(indices: IntRange, persistedAt: (Int) -> Long = { now + it }) =
            indices.reversed().forEach { db.captureDao().saveVector(vector(it, persistedAt(it))) }
        suspend fun alert(vectorId: Int, markAlert: Boolean = true) {
            val v = db.captureDao().vector(name, vectorId * 30_000_000_000L, (vectorId + 1) * 30_000_000_000L)!!
            repository.insertScore(ScoreLogEntity(
                sessionId = v.sessionId, windowStartNanos = v.windowStartNanos,
                windowEndNanos = v.windowEndNanos, score = 0.9, threshold = 0.5,
                alert = markAlert, persistedAtMillis = now,
            ))
        }
        suspend fun baseline(count: Int = RetrainManager.MIN_VECTORS) {
            val manager = EnrollmentManager(repository, store, scorer, enrollPrefs) { now }
            manager.startEnrollment()
            saveVectors(0 until count)
            manager.finishEnrollment(early = true)
            enrollmentState = EnrollmentManager.State.ACTIVE
        }
        override fun close() {
            db.close()
            context.deleteSharedPreferences("$name-enroll")
            context.deleteSharedPreferences("$name-retrain")
            directory.deleteRecursively()
        }
    }

    @Test fun strictPolicyQuarantinesUnreviewedAlertsAndSkipsIntrudersAndOldVectors() = runBlocking {
        Fixture().use { f ->
            f.baseline() // vectors 0..299
            f.saveVectors(300..329) // 30 new: 10 unscored, 10 alert-unreviewed, 5 owner, 5 intruder
            (300..319).forEach { f.alert(it) } // 20 anomalous windows; 320-329 stay unscored
            // labels: alerts 310-314 → OWNER, 315-319 → INTRUDER; 300-309 remain unreviewed
            val ids = (310..329).map { idx ->
                f.db.captureDao().vector(f.name, idx * 30_000_000_000L, (idx + 1) * 30_000_000_000L)!!.id
            }
            f.repository.labelVectors(ids.subList(0, 5), RetrainManager.LABEL_OWNER)
            f.repository.labelVectors(ids.subList(5, 10), RetrainManager.LABEL_INTRUDER)
            f.saveVectors(330..334) { f.now - RetrainManager.RETRAIN_WINDOW_MILLIS - 1 } // too old

            val before = f.store.load()!!.trainedAtIso
            f.now += 60_000
            val result = f.retrain().retrain()
            assertEquals(RetrainManager.Outcome.RETRAINED, result.outcome)
            // STRICT eligible: 300 baseline + 5 OWNER (310-314) + 10 unscored (320-329) = 315
            assertEquals(315, result.vectorsUsed)
            // excluded within window: 10 unreviewed + 5 INTRUDER = 15
            assertEquals(15, result.excludedWindows)
            val artifact = f.store.load()!!
            assertNotEquals(before, artifact.trainedAtIso)
            assertEquals(252, artifact.trainingVectors) // 80% of 315
            assertEquals(63, artifact.calibrationVectors)
            assertEquals(315, f.retrain().status.value.vectorsUsed)
        }
    }

    @Test fun adaptivePolicyIncludesUnreviewedAlertsButStillExcludesIntruders() = runBlocking {
        Fixture().use { f ->
            f.baseline()
            f.saveVectors(300..319)
            (300..319).forEach { f.alert(it) }
            val ids = (310..319).map { idx ->
                f.db.captureDao().vector(f.name, idx * 30_000_000_000L, (idx + 1) * 30_000_000_000L)!!.id
            }
            f.repository.labelVectors(ids, RetrainManager.LABEL_INTRUDER) // 310-319 intruder
            val retrain = f.retrain()
            retrain.setPolicy(RetrainManager.Policy.ADAPTIVE)
            val result = retrain.retrain()
            assertEquals(RetrainManager.Outcome.RETRAINED, result.outcome)
            // ADAPTIVE: 300 baseline + 10 unreviewed alerts (300-309); INTRUDER still out
            assertEquals(310, result.vectorsUsed)
            assertEquals(10, result.excludedWindows)
        }
    }

    @Test fun labelUpdatesFlipStrictEligibilityOnNextRun() = runBlocking {
        Fixture().use { f ->
            f.baseline()
            f.saveVectors(300..309)
            (300..309).forEach { f.alert(it) }
            val retrain = f.retrain()
            val first = retrain.retrain()
            assertEquals(300, first.vectorsUsed) // alerts quarantined
            val ids = (300..309).map { idx ->
                f.db.captureDao().vector(f.name, idx * 30_000_000_000L, (idx + 1) * 30_000_000_000L)!!.id
            }
            ids.forEach { retrain.labelAnomaly(it, ownerConfirmed = true) }
            val second = retrain.retrain()
            assertEquals(310, second.vectorsUsed)
        }
    }

    @Test fun bulkLabelingMarksOnlyUnreviewedAlertsAndFlipsStrictEligibility() = runBlocking {
        Fixture().use { f ->
            f.baseline()
            f.saveVectors(300..314)
            (300..309).forEach { f.alert(it) } // 10 alerts, 5 non-alert vectors
            val intruderId = f.db.captureDao().vector(f.name, 300 * 30_000_000_000L, 301 * 30_000_000_000L)!!.id
            f.repository.labelVectors(listOf(intruderId), RetrainManager.LABEL_INTRUDER)
            val retrain = f.retrain()
            assertEquals(9, retrain.labelAllPendingAnomalies(ownerConfirmed = true))
            // Already-labeled INTRUDER and non-alert windows are untouched.
            val vectors = f.repository.vectorsSince(0)
            assertEquals(RetrainManager.LABEL_INTRUDER, vectors.single { it.id == intruderId }.ownerLabel)
            assertEquals(9, vectors.count { it.ownerLabel == RetrainManager.LABEL_OWNER })
            assertEquals(305, vectors.count { it.ownerLabel == null }) // 300 baseline + 5 non-alert
            val result = retrain.retrain()
            assertEquals(314, result.vectorsUsed) // NULL non-alert + 9 newly confirmed; INTRUDER stays out
            assertEquals(1, result.excludedWindows)
            assertEquals(0, retrain.labelAllPendingAnomalies(ownerConfirmed = true)) // nothing left to label
        }
    }

    @Test fun skipReasonsForDisabledNoBaselineEnrollingAndInsufficientData() = runBlocking {
        Fixture().use { f ->
            // No baseline yet.
            assertEquals(RetrainManager.Outcome.NO_BASELINE, f.retrain().retrain().outcome)
            f.baseline()
            // Disabled.
            val retrain = f.retrain()
            retrain.setEnabled(false)
            assertEquals(RetrainManager.Outcome.DISABLED, retrain.retrain().outcome)
            retrain.setEnabled(true)
            // Enrollment in progress.
            f.enrollmentState = EnrollmentManager.State.ENROLLING
            assertEquals(RetrainManager.Outcome.ENROLLING, retrain.retrain().outcome)
            f.enrollmentState = EnrollmentManager.State.ACTIVE
            // Insufficient eligible vectors after purge.
            f.repository.purgeTrainingData()
            f.saveVectors(0..9)
            assertEquals(RetrainManager.Outcome.INSUFFICIENT_VECTORS, retrain.retrain().outcome)
        }
    }

    @Test fun nonActiveStatesSkipBeforeOpeningACorruptBaseline() = runBlocking {
        Fixture().use { f ->
            File(f.directory, ModelStore.FILE_NAME).writeText("")
            listOf(EnrollmentManager.State.CHECKING, EnrollmentManager.State.RECOVERY_REQUIRED,
                EnrollmentManager.State.IDLE).forEach { state ->
                f.enrollmentState = state
                assertEquals(RetrainManager.Outcome.NO_BASELINE, f.retrain().retrain().outcome)
            }
            f.enrollmentState = EnrollmentManager.State.CALIBRATING
            assertEquals(RetrainManager.Outcome.ENROLLING, f.retrain().retrain().outcome)
        }
    }

    @Test fun statusReportsPolicyEnabledAndError() = runBlocking {
        Fixture().use { f ->
            val retrain = f.retrain()
            assertTrue(retrain.status.value.enabled)
            assertEquals(RetrainManager.Policy.STRICT, retrain.status.value.policy)
            retrain.setPolicy(RetrainManager.Policy.ADAPTIVE)
            assertEquals(RetrainManager.Policy.ADAPTIVE, f.retrain().status.value.policy) // persisted
            retrain.setEnabled(false)
            assertFalse(f.retrain().status.value.enabled)
            retrain.recordError("synthetic failure")
            assertEquals("synthetic failure", f.retrain().status.value.lastError)
        }
    }
}
