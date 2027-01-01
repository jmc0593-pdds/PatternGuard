package com.patternguard.capture

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import com.patternguard.MainActivity
import com.patternguard.PatternGuardApplication
import com.patternguard.data.RawContextEventEntity
import com.patternguard.data.RawSensorEventEntity
import com.patternguard.extraction.*
import com.patternguard.features.SensorKind
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

class MonitoringForegroundService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val samples = Channel<RawSensorEventEntity>(GuardConfig.BUFFER_CAPACITY)
    private val dropped = AtomicLong()
    private var worker: Job? = null
    private lateinit var source: MotionSensorSource
    private lateinit var contextCollector: UsageContextCollector
    @Volatile private var stopping = false

    override fun onCreate() {
        super.onCreate()
        source = MotionSensorSource(getSystemService(SensorManager::class.java))
        contextCollector = UsageContextCollector(this) {
            if (PatternGuardApplication.contextEvents.trySend(it).isFailure) {
                PatternGuardApplication.contextDropped.incrementAndGet()
            }
        }
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            requestStop()
            return START_NOT_STICKY
        }
        showNotification()
        if (worker == null) worker = scope.launch { monitor() }
        return START_STICKY
    }
    private suspend fun monitor() {
        val container = (application as PatternGuardApplication).container
        val engine = CaptureEngine(container.repository, container.clock)
        var initialized = false
        var failure: String? = null
        try {
            container.ready.await()
            drainTouchQueue()
            drainContextQueue()
            val availability = source.available()
            val usageAccess = UsageAccessStatus.isGranted(this)
            val id = "${container.clock.millis()}-${container.clock.nanos()}-${UUID.randomUUID()}"
            engine.start(id, availability.getValue(SensorKind.ACCEL), availability.getValue(SensorKind.GYRO),
                touch = AccessibilityStatus.isEnabled(this), usage = usageAccess)
            PatternGuardApplication.currentSessionId = id
            PatternGuardApplication.usageStatsActive = usageAccess
            contextCollector.start(id, usageAccess)
            initialized = true
            if (!stopping) {
                val registered = source.start(id) { if (samples.trySend(it).isFailure) dropped.incrementAndGet() }
                engine.updateAvailability(registered.getValue(SensorKind.ACCEL), registered.getValue(SensorKind.GYRO))
            }
            val batch = mutableListOf<RawSensorEventEntity>()
            val gestureBatch = mutableListOf<com.patternguard.data.RawGestureEventEntity>()
            val contextBatch = mutableListOf<RawContextEventEntity>()
            var lastFlush = -1L
            var lastCommit = container.clock.nanos()
            while (currentCoroutineContext().isActive) {
                val item = withTimeoutOrNull(500) { samples.receiveCatching().getOrNull() }
                item?.let(batch::add)
                while (batch.size < GuardConfig.BATCH_SIZE) batch.add(samples.tryReceive().getOrNull() ?: break)
                while (gestureBatch.size < GuardConfig.BATCH_SIZE)
                    gestureBatch.add(PatternGuardApplication.touchGestures.tryReceive().getOrNull() ?: break)
                while (contextBatch.size < GuardConfig.BATCH_SIZE)
                    contextBatch.add(PatternGuardApplication.contextEvents.tryReceive().getOrNull() ?: break)
                val now = container.clock.nanos()
                contextCollector.poll(now)
                if (batch.size >= GuardConfig.BATCH_SIZE || now - lastCommit >= 500_000_000L || stopping) {
                    engine.accept(batch, dropped.getAndSet(0))
                    batch.clear()
                    lastCommit = now
                }
                if (gestureBatch.isNotEmpty()) {
                    engine.acceptGestures(gestureBatch, PatternGuardApplication.touchDropped.getAndSet(0))
                    gestureBatch.clear()
                }
                if (contextBatch.isNotEmpty()) {
                    engine.acceptContext(contextBatch, PatternGuardApplication.contextDropped.getAndSet(0))
                    contextBatch.clear()
                }
                if (!stopping && now >= engine.session.nextWindowStart + GuardConfig.WINDOW_NANOS && lastFlush != engine.session.nextWindowStart) {
                    source.flush()
                    lastFlush = engine.session.nextWindowStart
                }
                if (now - GuardConfig.GRACE_NANOS >= engine.session.nextWindowStart + GuardConfig.WINDOW_NANOS) {
                    do {
                        while (batch.size < GuardConfig.BATCH_SIZE) batch.add(samples.tryReceive().getOrNull() ?: break)
                        while (gestureBatch.size < GuardConfig.BATCH_SIZE)
                            gestureBatch.add(PatternGuardApplication.touchGestures.tryReceive().getOrNull() ?: break)
                        while (contextBatch.size < GuardConfig.BATCH_SIZE)
                            contextBatch.add(PatternGuardApplication.contextEvents.tryReceive().getOrNull() ?: break)
                        val full = batch.size == GuardConfig.BATCH_SIZE
                        if (batch.isNotEmpty()) {
                            engine.accept(batch, dropped.getAndSet(0))
                            batch.clear()
                        }
                        if (gestureBatch.isNotEmpty()) {
                            engine.acceptGestures(gestureBatch, PatternGuardApplication.touchDropped.getAndSet(0))
                            gestureBatch.clear()
                        }
                        if (contextBatch.isNotEmpty()) {
                            engine.acceptContext(contextBatch, PatternGuardApplication.contextDropped.getAndSet(0))
                            contextBatch.clear()
                        }
                    } while (full)
                    finalizeWithRetry(engine, now - GuardConfig.GRACE_NANOS)
                }
                if (stopping && item == null) {
                    val stopNanos = container.clock.nanos()
                    contextCollector.flushAll(stopNanos)
                    while (contextBatch.size < GuardConfig.BATCH_SIZE)
                        contextBatch.add(PatternGuardApplication.contextEvents.tryReceive().getOrNull() ?: break)
                    if (contextBatch.isNotEmpty()) {
                        engine.acceptContext(contextBatch, PatternGuardApplication.contextDropped.getAndSet(0))
                        contextBatch.clear()
                    }
                    engine.finalizeThrough(container.clock.nanos())
                    break
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failure = "Capture stopped because sensor, extraction, or storage processing failed. Existing vectors were retained."
            container.captureError.value = failure
        } finally {
            PatternGuardApplication.currentSessionId = null
            PatternGuardApplication.usageStatsActive = false
            source.stop()
            contextCollector.stop()
            samples.close()
            drainTouchQueue()
            drainContextQueue()
            withContext(NonCancellable) {
                if (initialized) {
                    try { engine.stop(failure) } catch (_: Exception) { }
                }
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }
    private suspend fun finalizeWithRetry(engine: CaptureEngine, through: Long) {
        repeat(3) { attempt ->
            try {
                engine.finalizeThrough(through)
                return
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (attempt == 2) throw error
                delay(500)
            }
        }
    }
    /** Drops queued gestures from a previous session so their stale ids are never ingested. */
    private fun drainTouchQueue() {
        while (PatternGuardApplication.touchGestures.tryReceive().isSuccess) { }
        PatternGuardApplication.touchDropped.set(0)
    }
    /** Drops queued context rows from a previous session so their stale ids are never ingested. */
    private fun drainContextQueue() {
        while (PatternGuardApplication.contextEvents.tryReceive().isSuccess) { }
        PatternGuardApplication.contextDropped.set(0)
    }
    private fun requestStop() {
        stopping = true
        PatternGuardApplication.currentSessionId = null
        PatternGuardApplication.usageStatsActive = false
        source.stop()
        contextCollector.stop()
        samples.close()
        drainTouchQueue()
        if (worker == null) drainContextQueue()
        if (worker == null) stopSelf()
    }
    private fun showNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Motion capture", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, javaClass).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("PatternGuard motion capture")
            .setContentText("Collecting motion locally. Tap Stop to end capture.")
            .setContentIntent(open).setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build()).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, notification)
    }
    override fun onDestroy() {
        source.stop()
        contextCollector.stop()
        samples.close()
        scope.cancel()
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
    companion object {
        const val ACTION_STOP = "com.patternguard.STOP"
        private const val CHANNEL = "motion-capture"
    }
}
