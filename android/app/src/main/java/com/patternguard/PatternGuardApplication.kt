package com.patternguard

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.room.Room
import com.patternguard.data.CaptureRepository
import com.patternguard.data.PatternGuardDatabase
import com.patternguard.extraction.CaptureClock
import kotlinx.coroutines.*

class PatternGuardApplication : Application() {
    val container by lazy { AppContainer(this) }
    override fun onCreate() {
        super.onCreate()
        container
    }
}

class AppContainer(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val database = Room.databaseBuilder(context, PatternGuardDatabase::class.java, "motion.db")
        .addMigrations(com.patternguard.data.MIGRATION_1_2).build()
    val captureError = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val repository = CaptureRepository(database)
    val modelStore = com.patternguard.model.ModelStore(java.io.File(context.filesDir, "model"))
    val scorer = com.patternguard.model.Scorer(modelStore)
    val enrollment = com.patternguard.enrollment.EnrollmentManager(
        repository = repository,
        modelStore = modelStore,
        scorer = scorer,
        prefs = context.getSharedPreferences("enrollment", Context.MODE_PRIVATE),
        nowMillis = { System.currentTimeMillis() },
    ).also { manager ->
        repository.onVectorCommitted = { vector -> manager.scoreWindow(vector) }
    }
    val ready = scope.async {
        try { repository.initialize(System.currentTimeMillis()) }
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
