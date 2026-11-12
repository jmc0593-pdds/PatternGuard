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
    val database = Room.databaseBuilder(context, PatternGuardDatabase::class.java, "motion.db").build()
    val captureError = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val repository = CaptureRepository(database)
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
