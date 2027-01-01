package com.patternguard

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.room.Room
import com.patternguard.data.CaptureRepository
import com.patternguard.data.PatternGuardDatabase
import com.patternguard.extraction.CaptureClock
import kotlinx.coroutines.*

private const val KEY_CAPTURE_CONSENT = "capture_consent"

class PatternGuardApplication : Application() {
    val container by lazy { AppContainer(this) }
    override fun onCreate() {
        super.onCreate()
        container
    }
    companion object {
        /** Active capture session id consumed by the accessibility service; null when capture is stopped. */
        @Volatile var currentSessionId: String? = null
        val touchGestures = kotlinx.coroutines.channels.Channel<com.patternguard.data.RawGestureEventEntity>(4096)
        val touchDropped = java.util.concurrent.atomic.AtomicLong()
        /** Context rows (app spans, screen spans, ticks) produced by usage/accessibility sources. */
        val contextEvents = kotlinx.coroutines.channels.Channel<com.patternguard.data.RawContextEventEntity>(4096)
        val contextDropped = java.util.concurrent.atomic.AtomicLong()
        /** True when the usage-stats source owns app spans; the accessibility fallback must stay silent. */
        @Volatile var usageStatsActive = false
    }
}

class AppContainer(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val database = Room.databaseBuilder(context, PatternGuardDatabase::class.java, "motion.db")
        .addMigrations(com.patternguard.data.MIGRATION_1_2, com.patternguard.data.MIGRATION_2_3, com.patternguard.data.MIGRATION_3_4, com.patternguard.data.MIGRATION_4_5).build()
    val captureError = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    private val uiPrefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
    val captureConsent = kotlinx.coroutines.flow.MutableStateFlow(uiPrefs.getBoolean(KEY_CAPTURE_CONSENT, false))

    fun setCaptureConsent(granted: Boolean) {
        check(uiPrefs.edit().putBoolean(KEY_CAPTURE_CONSENT, granted).commit()) { "Could not save the capture consent" }
        captureConsent.value = granted
    }
    val repository = CaptureRepository(database)
    private val modelLifecycleMutex = kotlinx.coroutines.sync.Mutex()
    val modelStore = com.patternguard.model.ModelStore(java.io.File(context.filesDir, "model"))
    val scorer = com.patternguard.model.Scorer(modelStore)
    val enrollment: com.patternguard.enrollment.EnrollmentManager = com.patternguard.enrollment.EnrollmentManager(
        repository = repository,
        modelStore = modelStore,
        scorer = scorer,
        prefs = context.getSharedPreferences("enrollment", Context.MODE_PRIVATE),
        lifecycleMutex = modelLifecycleMutex,
        beforeRecovery = { retrain.setEnabled(false) },
        nowMillis = { System.currentTimeMillis() },
    ).also { manager ->
        repository.onVectorCommitted = { vector -> manager.scoreWindow(vector) }
    }
    val retrain: com.patternguard.retrain.RetrainManager = com.patternguard.retrain.RetrainManager(
        repository = repository,
        modelStore = modelStore,
        scorer = scorer,
        prefs = context.getSharedPreferences("retrain", Context.MODE_PRIVATE),
        enrollmentState = { enrollment.state.value },
        lifecycleMutex = modelLifecycleMutex,
        nowMillis = { System.currentTimeMillis() },
        applySchedule = { enabled ->
            if (enabled) com.patternguard.retrain.RetrainScheduler.schedule(context)
            else com.patternguard.retrain.RetrainScheduler.cancel(context)
        },
    )
    val ready = scope.async {
        try {
            repository.initialize(System.currentTimeMillis())
            enrollment.initialize()
            if (retrain.isEnabled && enrollment.state.value != com.patternguard.enrollment.EnrollmentManager.State.RECOVERY_REQUIRED) {
                com.patternguard.retrain.RetrainScheduler.schedule(context)
            }
        }
        catch (error: Exception) {
            captureError.value = "Local storage initialization failed. Capture cannot start."
            throw error
        }
    }
    val clock = object : CaptureClock {
        override fun nanos() = SystemClock.elapsedRealtimeNanos()
        override fun millis() = System.currentTimeMillis()
    }
}
