package com.patternguard.data

import androidx.room.withTransaction
import com.patternguard.extraction.CaptureStore
import com.patternguard.extraction.GuardConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class CaptureRepository(private val db: PatternGuardDatabase) : CaptureStore {
    private val dao = db.captureDao()
    val latestVector = dao.observeLatestVector()
    val vectorCount = dao.observeVectorCount()
    val latestSession = dao.observeSession()
    val latestScore = dao.observeLatestScore()
    private val _scoringError = MutableStateFlow<String?>(null)
    val scoringError = _scoringError.asStateFlow()

    /** Invoked after each window commit with the persisted vector, if any. */
    var onVectorCommitted: (suspend (FeatureVectorEntity) -> Unit)? = null

    fun vectorCountSince(sinceMillis: Long) = dao.observeVectorCountSince(sinceMillis)
    suspend fun vectorsSince(sinceMillis: Long) = dao.vectorsSince(sinceMillis, com.patternguard.features.FeatureSchema.VERSION)
    suspend fun insertScore(score: ScoreLogEntity) = dao.insertScore(score)
    val unreviewedAnomalyCount = dao.observeUnreviewedAnomalyCount()
    val reviewedAnomalyCount = dao.observeReviewedAnomalyCount()
    fun recentScores(limit: Int) = dao.observeRecentScores(limit)
    suspend fun retrainVectors(sinceMillis: Long, excludeUnreviewedAlerts: Boolean) =
        dao.retrainVectors(sinceMillis, excludeUnreviewedAlerts, com.patternguard.features.FeatureSchema.VERSION)
    suspend fun countVectorsSince(sinceMillis: Long) = dao.countVectorsSince(sinceMillis)
    suspend fun labelVectors(ids: List<Long>, label: String) = dao.labelVectors(ids, label)
    suspend fun labelAllUnreviewedAlerts(label: String) = dao.labelAllUnreviewedAlerts(label)
    suspend fun unreviewedAnomalies(limit: Int = 50) = dao.unreviewedAnomalies(limit)
    suspend fun reviewedAnomalies(limit: Int = 50) = dao.reviewedAnomalies(limit)

    /** Purges vectors, raw events, and scores. Used on baseline reset. */
    suspend fun purgeTrainingData() {
        db.withTransaction {
            dao.deleteAllScores()
            dao.deleteAllVectors()
            dao.deleteAllRaw()
            dao.deleteAllGestures()
            dao.deleteAllContext()
        }
    }

    suspend fun initialize(nowMillis: Long) {
        db.withTransaction {
            dao.interruptStaleSessions()
            dao.deleteInactiveRaw("", nowMillis - GuardConfig.RAW_RETENTION_MILLIS)
            dao.deleteInactiveContext("", nowMillis - GuardConfig.RAW_RETENTION_MILLIS)
            dao.deleteVectorsBefore(nowMillis - GuardConfig.VECTOR_RETENTION_MILLIS)
            dao.deleteOldSessions("", nowMillis - GuardConfig.VECTOR_RETENTION_MILLIS)
        }
    }
    override suspend fun saveSession(session: CaptureSessionEntity) = dao.saveSession(session)
    override suspend fun commitSamples(session: CaptureSessionEntity, samples: List<RawSensorEventEntity>) {
        db.withTransaction {
            if (samples.isNotEmpty()) dao.insertSamples(samples)
            dao.saveSession(session)
        }
    }
    override suspend fun samples(session: String, start: Long, end: Long) = dao.samples(session, start, end)
    override suspend fun commitGestures(session: CaptureSessionEntity, gestures: List<RawGestureEventEntity>) {
        db.withTransaction {
            if (gestures.isNotEmpty()) dao.insertGestures(gestures)
            dao.saveSession(session)
        }
    }
    override suspend fun gestures(session: String, start: Long, end: Long) = dao.gestures(session, start, end)
    override suspend fun commitContext(session: CaptureSessionEntity, events: List<RawContextEventEntity>) {
        db.withTransaction {
            if (events.isNotEmpty()) dao.insertContext(events)
            dao.saveSession(session)
        }
    }
    override suspend fun contextEvents(session: String, start: Long, end: Long) = dao.contextEvents(session, start, end)
    override suspend fun commitWindow(session: CaptureSessionEntity, vector: FeatureVectorEntity?) {
        db.withTransaction {
            vector?.let {
                val previous = dao.vector(it.sessionId, it.windowStartNanos, it.windowEndNanos)
                dao.saveVector(it.copy(id = previous?.id ?: 0))
            }
            dao.saveSession(session)
        }
        if (vector != null) {
            try {
                onVectorCommitted?.invoke(vector)
                _scoringError.value = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _scoringError.value = "Window saved, but model scoring failed. Capture can continue. Retry calibration if this persists."
            }
        }
    }
    override suspend fun cleanup(session: CaptureSessionEntity, nowMillis: Long) {
        db.withTransaction {
            dao.deleteRawBefore(session.id, session.nextWindowStart - GuardConfig.RAW_RETENTION_NANOS)
            dao.deleteInactiveRaw(session.id, nowMillis - GuardConfig.RAW_RETENTION_MILLIS)
            dao.deleteGesturesBefore(session.id, session.nextWindowStart - GuardConfig.RAW_RETENTION_NANOS)
            dao.deleteInactiveGestures(session.id, nowMillis - GuardConfig.RAW_RETENTION_MILLIS)
            dao.deleteContextBefore(session.id, session.nextWindowStart - GuardConfig.RAW_RETENTION_NANOS)
            dao.deleteInactiveContext(session.id, nowMillis - GuardConfig.RAW_RETENTION_MILLIS)
            dao.deleteVectorsBefore(nowMillis - GuardConfig.VECTOR_RETENTION_MILLIS)
            dao.deleteOldSessions(session.id, nowMillis - GuardConfig.VECTOR_RETENTION_MILLIS)
        }
    }
}
