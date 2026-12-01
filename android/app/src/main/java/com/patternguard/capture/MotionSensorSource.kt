package com.patternguard.capture

import android.hardware.*
import android.os.Handler
import android.os.HandlerThread
import com.patternguard.data.RawSensorEventEntity
import com.patternguard.features.SensorKind

class MotionSensorSource(private val manager: SensorManager) : SensorEventListener2 {
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    @Volatile private var callback: ((RawSensorEventEntity) -> Unit)? = null
    private var session = ""
    fun available() = SensorKind.entries.associateWith { manager.getDefaultSensor(type(it)) != null }

    fun start(sessionId: String, onSample: (RawSensorEventEntity) -> Unit): Map<SensorKind, Boolean> {
        session = sessionId
        callback = onSample
        val worker = HandlerThread("motion-capture").also { it.start() }
        thread = worker
        handler = Handler(worker.looper)
        return SensorKind.entries.associateWith { kind ->
            manager.getDefaultSensor(type(kind))?.let {
                manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME, 250_000, handler)
            } ?: false
        }
    }
    fun flush() { manager.flush(this) }
    fun stop() {
        manager.unregisterListener(this)
        callback = null
        thread?.quitSafely()
        thread = null
        handler = null
    }
    override fun onSensorChanged(event: SensorEvent) {
        val kind = when (event.sensor.type) {
            Sensor.TYPE_LINEAR_ACCELERATION -> SensorKind.ACCEL
            Sensor.TYPE_GYROSCOPE -> SensorKind.GYRO
            else -> return
        }
        callback?.invoke(copySample(session, event.timestamp, kind, event.values, System.currentTimeMillis()))
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    override fun onFlushCompleted(sensor: Sensor?) = Unit

    private fun type(kind: SensorKind) = if (kind == SensorKind.ACCEL) Sensor.TYPE_LINEAR_ACCELERATION else Sensor.TYPE_GYROSCOPE
    companion object {
        fun copySample(session: String, timestamp: Long, kind: SensorKind, values: FloatArray, millis: Long) =
            RawSensorEventEntity(sessionId = session, timestampNanos = timestamp, kind = kind.name,
                x = values[0].toDouble(), y = values[1].toDouble(), z = values[2].toDouble(), ingestedAtMillis = millis)
    }
}
