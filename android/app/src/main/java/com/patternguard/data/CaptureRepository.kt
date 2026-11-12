package com.patternguard.data

import androidx.room.withTransaction
import com.patternguard.extraction.CaptureStore
import com.patternguard.extraction.GuardConfig

class CaptureRepository(private val db: PatternGuardDatabase) : CaptureStore {
    private val dao = db.captureDao()
    val latestVector = dao.observeLatestVector()
    val vectorCount = dao.observeVectorCount()
    val latestSession = dao.observeSession()

    suspend fun initialize(nowMillis: Long) {
        db.withTransaction {
            dao.interruptStaleSessions()
            dao.deleteInactiveRaw("", nowMillis - GuardConfig.RAW_RETENTION_MILLIS)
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
    override suspend fun commitWindow(session: CaptureSessionEntity, vector: FeatureVectorEntity?) {
        db.withTransaction {
            vector?.let {
                val previous = dao.vector(it.sessionId, it.windowStartNanos, it.windowEndNanos)
                dao.saveVector(it.copy(id = previous?.id ?: 0))
            }
            dao.saveSession(session)
        }
    }
    override suspend fun cleanup(session: CaptureSessionEntity, nowMillis: Long) {
        db.withTransaction {
            dao.deleteRawBefore(session.id, session.nextWindowStart - GuardConfig.RAW_RETENTION_NANOS)
            dao.deleteInactiveRaw(session.id, nowMillis - GuardConfig.RAW_RETENTION_MILLIS)
            dao.deleteVectorsBefore(nowMillis - GuardConfig.VECTOR_RETENTION_MILLIS)
            dao.deleteOldSessions(session.id, nowMillis - GuardConfig.VECTOR_RETENTION_MILLIS)
        }
    }
}
