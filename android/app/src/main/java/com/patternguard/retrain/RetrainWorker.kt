package com.patternguard.retrain

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.patternguard.PatternGuardApplication
import kotlinx.coroutines.CancellationException

/**
 * Periodic WorkManager job that re-fits the Isolation Forest on the sliding
 * 30-day vector window. Skips are expected states (disabled, no baseline,
 * enrollment running, insufficient vectors) and report success so the
 * periodic schedule is not disturbed. A thrown failure keeps the previous
 * model — the swap is atomic — and is retried by WorkManager backoff.
 */
class RetrainWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as PatternGuardApplication).container
        val manager = container.retrain
        return try {
            container.ready.await()
            manager.retrain()
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            manager.recordError("Baseline retraining failed; the previous model remains active.")
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }
    }

    companion object { private const val MAX_ATTEMPTS = 3 }
}
