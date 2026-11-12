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
    val sourceLabels: String,
    val diagnostics: String,
    val persistedAtMillis: Long,
)

class VectorConverters {
    @TypeConverter fun encode(values: List<Double>): String {
        require(values.size == 29 && values.all(Double::isFinite))
        return values.joinToString(",")
    }
    @TypeConverter fun decode(value: String): List<Double> = value.split(',').map(String::toDouble).also {
        require(it.size == 29 && it.all(Double::isFinite))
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
    @Upsert suspend fun saveVector(vector: FeatureVectorEntity)
    @Query("SELECT * FROM feature_vector WHERE sessionId = :session AND windowStartNanos = :start AND windowEndNanos = :end LIMIT 1")
    suspend fun vector(session: String, start: Long, end: Long): FeatureVectorEntity?
    @Query("SELECT * FROM feature_vector ORDER BY persistedAtMillis DESC, id DESC LIMIT 1")
    fun observeLatestVector(): Flow<FeatureVectorEntity?>
    @Query("SELECT COUNT(*) FROM feature_vector") fun observeVectorCount(): Flow<Long>
    @Query("DELETE FROM raw_sensor_event WHERE sessionId = :session AND timestampNanos < :cutoff")
    suspend fun deleteRawBefore(session: String, cutoff: Long)
    @Query("DELETE FROM raw_sensor_event WHERE sessionId != :active AND ingestedAtMillis < :cutoff")
    suspend fun deleteInactiveRaw(active: String, cutoff: Long)
    @Query("DELETE FROM feature_vector WHERE persistedAtMillis < :cutoff")
    suspend fun deleteVectorsBefore(cutoff: Long)
    @Query("DELETE FROM capture_session WHERE id != :active AND startedAtMillis < :cutoff AND state != 'RUNNING'")
    suspend fun deleteOldSessions(active: String, cutoff: Long)
}

@Database(entities = [CaptureSessionEntity::class, RawSensorEventEntity::class, FeatureVectorEntity::class], version = 1, exportSchema = true)
@TypeConverters(VectorConverters::class)
abstract class PatternGuardDatabase : RoomDatabase() {
    abstract fun captureDao(): CaptureDao
}
