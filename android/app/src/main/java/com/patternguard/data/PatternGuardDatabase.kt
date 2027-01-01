package com.patternguard.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "capture_session")
data class CaptureSessionEntity(
    @PrimaryKey val id: String,
    val startNanos: Long,
    val startedAtMillis: Long,
    val nextWindowStart: Long,
    val state: String = "RUNNING",
    val endNanos: Long? = null,
    val accelAvailable: Boolean = false,
    val gyroAvailable: Boolean = false,
    val touchAvailable: Boolean = false,
    val usageAvailable: Boolean = false,
    val samples: Long = 0,
    val lateSamples: Long = 0,
    val partialSamples: Long = 0,
    val invalidSamples: Long = 0,
    val droppedSamples: Long = 0,
    val error: String? = null,
)

@Entity(tableName = "raw_sensor_event", indices = [Index(value = ["sessionId", "timestampNanos"])])
data class RawSensorEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val timestampNanos: Long,
    val kind: String,
    val x: Double,
    val y: Double,
    val z: Double,
    val ingestedAtMillis: Long,
)

@Entity(tableName = "raw_gesture_event", indices = [Index(value = ["sessionId", "timestampNanos"])])
data class RawGestureEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    /** Gesture end timestamp, used for window bucketing and chronological ordering. */
    val timestampNanos: Long,
    val startNanos: Long,
    /** TAP or SCROLL, matching GestureType. */
    val type: String,
    val durationMs: Double,
    val distancePx: Double,
    val velocityPxMs: Double,
    val ingestedAtMillis: Long,
)

enum class ContextKind { APP_SPAN, SCREEN_SPAN, TICK }

@Entity(tableName = "raw_context_event", indices = [Index(value = ["sessionId", "timestampNanos"])])
data class RawContextEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    /** Row ordering key: span end for spans, tick time for ticks. */
    val timestampNanos: Long,
    /** Span start; equals timestampNanos for ticks. */
    val startNanos: Long,
    val kind: ContextKind,
    /** HMAC-SHA256-truncated app key for APP_SPAN; raw package names are never stored. */
    val appKey: String? = null,
    /** Screen-interactive flag for SCREEN_SPAN; null otherwise. */
    val interactive: Boolean? = null,
    val wallClockMillis: Long,
    val sessionStartMillis: Long = 0,
    val ingestedAtMillis: Long,
)

@Entity(tableName = "feature_vector", indices = [Index(value = ["sessionId", "windowStartNanos", "windowEndNanos"], unique = true)])
data class FeatureVectorEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val windowStartNanos: Long,
    val windowEndNanos: Long,
    val schemaVersion: String,
    val values: List<Double>,
    val accelCount: Long,
    val gyroCount: Long,
    val gestureCount: Long = 0,
    val sourceLabels: String,
    val diagnostics: String,
    val persistedAtMillis: Long,
    /** Owner review of an anomalous window: null unreviewed, "OWNER", "INTRUDER". */
    val ownerLabel: String? = null,
)

@Entity(tableName = "score_log", indices = [Index(value = ["persistedAtMillis"])])
data class ScoreLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val windowStartNanos: Long,
    val windowEndNanos: Long,
    val score: Double,
    val threshold: Double,
    val alert: Boolean,
    val persistedAtMillis: Long,
)

private val VALID_VECTOR_SIZES = setOf(29, 37)

class VectorConverters {
    @TypeConverter fun encodeKind(kind: ContextKind): String = kind.name
    @TypeConverter fun decodeKind(value: String): ContextKind = ContextKind.valueOf(value)
    @TypeConverter fun encode(values: List<Double>): String {
        require(values.size in VALID_VECTOR_SIZES && values.all(Double::isFinite))
        return values.joinToString(",")
    }
    @TypeConverter fun decode(value: String): List<Double> = value.split(',').map(String::toDouble).also {
        require(it.size in VALID_VECTOR_SIZES && it.all(Double::isFinite))
    }
}

@Dao
interface CaptureDao {
    @Upsert suspend fun saveSession(session: CaptureSessionEntity)
    @Query("SELECT * FROM capture_session ORDER BY startedAtMillis DESC, rowid DESC LIMIT 1")
    fun observeSession(): Flow<CaptureSessionEntity?>
    @Query("SELECT * FROM capture_session WHERE id = :id")
    suspend fun session(id: String): CaptureSessionEntity?
    @Query("UPDATE capture_session SET state = 'INTERRUPTED', error = 'Previous process ended before capture stopped' WHERE state = 'RUNNING'")
    suspend fun interruptStaleSessions()
    @Insert suspend fun insertSamples(samples: List<RawSensorEventEntity>)
    @Query("SELECT * FROM raw_sensor_event WHERE sessionId = :session AND timestampNanos >= :start AND timestampNanos < :end ORDER BY timestampNanos, id")
    suspend fun samples(session: String, start: Long, end: Long): List<RawSensorEventEntity>
    @Insert suspend fun insertGestures(gestures: List<RawGestureEventEntity>)
    @Query("SELECT * FROM raw_gesture_event WHERE sessionId = :session AND timestampNanos >= :start AND timestampNanos < :end ORDER BY timestampNanos, id")
    suspend fun gestures(session: String, start: Long, end: Long): List<RawGestureEventEntity>
    @Insert suspend fun insertContext(events: List<RawContextEventEntity>)
    @Query("SELECT * FROM raw_context_event WHERE sessionId = :session AND timestampNanos >= :start AND timestampNanos < :end ORDER BY timestampNanos, id")
    suspend fun contextEvents(session: String, start: Long, end: Long): List<RawContextEventEntity>
    @Upsert suspend fun saveVector(vector: FeatureVectorEntity)
    @Query("SELECT * FROM feature_vector WHERE sessionId = :session AND windowStartNanos = :start AND windowEndNanos = :end LIMIT 1")
    suspend fun vector(session: String, start: Long, end: Long): FeatureVectorEntity?
    @Query("SELECT * FROM feature_vector ORDER BY persistedAtMillis DESC, id DESC LIMIT 1")
    fun observeLatestVector(): Flow<FeatureVectorEntity?>
    @Query("SELECT COUNT(*) FROM feature_vector") fun observeVectorCount(): Flow<Long>
    @Query("SELECT COUNT(*) FROM feature_vector WHERE persistedAtMillis >= :since")
    fun observeVectorCountSince(since: Long): Flow<Long>
    @Query("SELECT COUNT(*) FROM feature_vector WHERE persistedAtMillis >= :since")
    suspend fun countVectorsSince(since: Long): Long
    @Query("SELECT * FROM feature_vector WHERE persistedAtMillis >= :since AND schemaVersion = :schemaVersion ORDER BY persistedAtMillis, id")
    suspend fun vectorsSince(since: Long, schemaVersion: String): List<FeatureVectorEntity>

    /**
     * Vectors eligible for periodic retraining. Confirmed intruders are always
     * excluded; when [excludeUnreviewedAlerts] is true, alert windows also need
     * an explicit OWNER label (unreviewed alerts are quarantined).
     */
    @Query(
        "SELECT v.* FROM feature_vector v LEFT JOIN score_log s " +
        "ON s.sessionId = v.sessionId AND s.windowStartNanos = v.windowStartNanos " +
        "AND s.windowEndNanos = v.windowEndNanos " +
        "WHERE v.persistedAtMillis >= :since " +
        "AND v.schemaVersion = :schemaVersion " +
        "AND (v.ownerLabel IS NULL OR v.ownerLabel != 'INTRUDER') " +
        "AND (:excludeUnreviewedAlerts = 0 OR s.id IS NULL OR s.alert = 0 OR v.ownerLabel = 'OWNER') " +
        "ORDER BY v.persistedAtMillis, v.id"
    )
    suspend fun retrainVectors(since: Long, excludeUnreviewedAlerts: Boolean, schemaVersion: String): List<FeatureVectorEntity>

    @Query("UPDATE feature_vector SET ownerLabel = :label WHERE id IN (:ids)")
    suspend fun labelVectors(ids: List<Long>, label: String)

    /** Labels every scored anomalous window still unreviewed. Returns rows changed. */
    @Query(
        "UPDATE feature_vector SET ownerLabel = :label WHERE ownerLabel IS NULL AND EXISTS (" +
        "SELECT 1 FROM score_log s WHERE s.sessionId = feature_vector.sessionId " +
        "AND s.windowStartNanos = feature_vector.windowStartNanos " +
        "AND s.windowEndNanos = feature_vector.windowEndNanos AND s.alert = 1)"
    )
    suspend fun labelAllUnreviewedAlerts(label: String): Int

    /** Vectors scored anomalous and still unreviewed by the owner, newest first. */
    @Query(
        "SELECT v.*, s.score AS score, s.threshold AS threshold FROM feature_vector v INNER JOIN score_log s " +
        "ON s.sessionId = v.sessionId AND s.windowStartNanos = v.windowStartNanos " +
        "AND s.windowEndNanos = v.windowEndNanos " +
        "WHERE s.alert = 1 AND v.ownerLabel IS NULL " +
        "ORDER BY s.persistedAtMillis DESC, s.id DESC LIMIT :limit"
    )
    suspend fun unreviewedAnomalies(limit: Int): List<UnreviewedAnomaly>

    /** Vectors scored anomalous and already labeled by the owner, newest first. */
    @Query(
        "SELECT v.*, s.score AS score, s.threshold AS threshold FROM feature_vector v INNER JOIN score_log s " +
        "ON s.sessionId = v.sessionId AND s.windowStartNanos = v.windowStartNanos " +
        "AND s.windowEndNanos = v.windowEndNanos " +
        "WHERE s.alert = 1 AND v.ownerLabel IS NOT NULL " +
        "ORDER BY s.persistedAtMillis DESC, s.id DESC LIMIT :limit"
    )
    suspend fun reviewedAnomalies(limit: Int): List<UnreviewedAnomaly>

    @Query(
        "SELECT COUNT(*) FROM feature_vector v INNER JOIN score_log s " +
        "ON s.sessionId = v.sessionId AND s.windowStartNanos = v.windowStartNanos " +
        "AND s.windowEndNanos = v.windowEndNanos " +
        "WHERE s.alert = 1 AND v.ownerLabel IS NULL"
    )
    fun observeUnreviewedAnomalyCount(): Flow<Long>

    @Query(
        "SELECT COUNT(*) FROM feature_vector v INNER JOIN score_log s " +
        "ON s.sessionId = v.sessionId AND s.windowStartNanos = v.windowStartNanos " +
        "AND s.windowEndNanos = v.windowEndNanos " +
        "WHERE s.alert = 1 AND v.ownerLabel IS NOT NULL"
    )
    fun observeReviewedAnomalyCount(): Flow<Long>
    @Insert suspend fun insertScore(score: ScoreLogEntity)
    @Query("SELECT * FROM score_log ORDER BY persistedAtMillis DESC, id DESC LIMIT 1")
    fun observeLatestScore(): Flow<ScoreLogEntity?>
    @Query("SELECT * FROM score_log ORDER BY persistedAtMillis DESC, id DESC LIMIT :limit")
    fun observeRecentScores(limit: Int): Flow<List<ScoreLogEntity>>
    @Query("DELETE FROM score_log") suspend fun deleteAllScores()
    @Query("DELETE FROM feature_vector") suspend fun deleteAllVectors()
    @Query("DELETE FROM raw_sensor_event") suspend fun deleteAllRaw()
    @Query("DELETE FROM raw_gesture_event") suspend fun deleteAllGestures()
    @Query("DELETE FROM raw_context_event") suspend fun deleteAllContext()
    @Query("DELETE FROM raw_sensor_event WHERE sessionId = :session AND timestampNanos < :cutoff")
    suspend fun deleteRawBefore(session: String, cutoff: Long)
    @Query("DELETE FROM raw_sensor_event WHERE sessionId != :active AND ingestedAtMillis < :cutoff")
    suspend fun deleteInactiveRaw(active: String, cutoff: Long)
    @Query("DELETE FROM raw_gesture_event WHERE sessionId = :session AND timestampNanos < :cutoff")
    suspend fun deleteGesturesBefore(session: String, cutoff: Long)
    @Query("DELETE FROM raw_gesture_event WHERE sessionId != :active AND ingestedAtMillis < :cutoff")
    suspend fun deleteInactiveGestures(active: String, cutoff: Long)
    @Query("DELETE FROM raw_context_event WHERE sessionId = :session AND timestampNanos < :cutoff")
    suspend fun deleteContextBefore(session: String, cutoff: Long)
    @Query("DELETE FROM raw_context_event WHERE sessionId != :active AND ingestedAtMillis < :cutoff")
    suspend fun deleteInactiveContext(active: String, cutoff: Long)
    @Query("DELETE FROM feature_vector WHERE persistedAtMillis < :cutoff")
    suspend fun deleteVectorsBefore(cutoff: Long)
    @Query("DELETE FROM capture_session WHERE id != :active AND startedAtMillis < :cutoff AND state != 'RUNNING'")
    suspend fun deleteOldSessions(active: String, cutoff: Long)
}

data class UnreviewedAnomaly(
    @Embedded val vector: FeatureVectorEntity,
    val score: Double,
    val threshold: Double,
)

val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `score_log` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`sessionId` TEXT NOT NULL, `windowStartNanos` INTEGER NOT NULL, " +
                "`windowEndNanos` INTEGER NOT NULL, `score` REAL NOT NULL, " +
                "`threshold` REAL NOT NULL, `alert` INTEGER NOT NULL, " +
                "`persistedAtMillis` INTEGER NOT NULL)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_score_log_persistedAtMillis` ON `score_log` (`persistedAtMillis`)")
    }
}

val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `feature_vector` ADD COLUMN `ownerLabel` TEXT DEFAULT NULL")
    }
}

val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `raw_gesture_event` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`sessionId` TEXT NOT NULL, `timestampNanos` INTEGER NOT NULL, " +
                "`startNanos` INTEGER NOT NULL, `type` TEXT NOT NULL, " +
                "`durationMs` REAL NOT NULL, `distancePx` REAL NOT NULL, " +
                "`velocityPxMs` REAL NOT NULL, `ingestedAtMillis` INTEGER NOT NULL)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_raw_gesture_event_sessionId_timestampNanos` ON `raw_gesture_event` (`sessionId`, `timestampNanos`)")
        db.execSQL("ALTER TABLE `capture_session` ADD COLUMN `touchAvailable` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `feature_vector` ADD COLUMN `gestureCount` INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `raw_context_event` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`sessionId` TEXT NOT NULL, `timestampNanos` INTEGER NOT NULL, " +
                "`startNanos` INTEGER NOT NULL, `kind` TEXT NOT NULL, " +
                "`appKey` TEXT, `interactive` INTEGER, " +
                "`wallClockMillis` INTEGER NOT NULL, " +
                "`sessionStartMillis` INTEGER NOT NULL DEFAULT 0, " +
                "`ingestedAtMillis` INTEGER NOT NULL)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_raw_context_event_sessionId_timestampNanos` ON `raw_context_event` (`sessionId`, `timestampNanos`)")
        db.execSQL("ALTER TABLE `capture_session` ADD COLUMN `usageAvailable` INTEGER NOT NULL DEFAULT 0")
    }
}

@Database(
    entities = [CaptureSessionEntity::class, RawSensorEventEntity::class, RawGestureEventEntity::class, RawContextEventEntity::class, FeatureVectorEntity::class, ScoreLogEntity::class],
    version = 5, exportSchema = true,
)
@TypeConverters(VectorConverters::class)
abstract class PatternGuardDatabase : RoomDatabase() {
    abstract fun captureDao(): CaptureDao
}
