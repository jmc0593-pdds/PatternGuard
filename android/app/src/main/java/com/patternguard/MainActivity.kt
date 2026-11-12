package com.patternguard

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.patternguard.capture.MonitoringForegroundService
import com.patternguard.features.FeatureSchema
import com.patternguard.ui.StatusViewModel
import java.time.Instant
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as PatternGuardApplication).container
        setContent {
            val model: StatusViewModel = viewModel(factory = viewModelFactory { initializer { StatusViewModel(container) } })
            val session by model.session.collectAsStateWithLifecycle()
            val vector by model.vector.collectAsStateWithLifecycle()
            val count by model.count.collectAsStateWithLifecycle()
            val now by model.now.collectAsStateWithLifecycle()
            val error by model.error.collectAsStateWithLifecycle()
            var consent by remember { mutableStateOf(false) }
            val start = {
                container.captureError.value = null
                try { startForegroundService(Intent(this, MonitoringForegroundService::class.java)) }
                catch (_: RuntimeException) { container.captureError.value = "Android could not start motion capture. Keep the app visible and try again." }
                Unit
            }
            val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { start() }
            MaterialTheme {
                Scaffold { padding ->
                    LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        item { Text("PatternGuard", style = MaterialTheme.typography.headlineMedium) }
                        item { Text("Motion diagnostics only. No owner recognition or authentication decisions.") }
                        item { Text("Accelerometer and gyroscope samples stay on this device. Raw data is retained for 10 minutes; vectors for 30 days. Touch is not collected. Uninstalling removes local data.") }
                        item {
                            Row {
                                Checkbox(checked = consent, onCheckedChange = { consent = it })
                                Text("I agree to local motion capture", Modifier.padding(top = 12.dp))
                            }
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Button(enabled = consent && session?.state != "RUNNING", onClick = {
                                    if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else start()
                                }) { Text("Start capture") }
                                OutlinedButton(enabled = session?.state == "RUNNING", onClick = {
                                    startService(Intent(this@MainActivity, MonitoringForegroundService::class.java).setAction(MonitoringForegroundService.ACTION_STOP))
                                }) { Text("Stop") }
                            }
                        }
                        item { Text("Capture: ${session?.state ?: "IDLE"} · Stored vectors: $count") }
                        error?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
                        session?.let { active ->
                            item { Text("Accelerometer: ${if (active.accelAvailable) "registered" else "unavailable"} · Gyroscope: ${if (active.gyroAvailable) "registered" else "unavailable"}") }
                            item { Text("Accepted: ${active.samples} · Initial partial: ${active.partialSamples} · Late: ${active.lateSamples} · Invalid: ${active.invalidSamples} · Dropped: ${active.droppedSamples}") }
                            active.error?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
                            if (active.state == "RUNNING") item {
                                val seconds = ((active.nextWindowStart + 30_000_000_000L - now).coerceAtLeast(0) / 1_000_000_000L)
                                Text("Next complete window: ${seconds}s + finalization delay. Empty windows produce no vector. Screen-off delivery may be delayed.")
                            }
                        }
                        val stored = vector
                        if (stored == null) item { Text("Waiting for a complete nonempty 30-second window. The first result can take 30–60 seconds plus finalization delay.") }
                        else {
                            item { Text("Latest persisted vector", style = MaterialTheme.typography.titleLarge) }
                            item { Text("Session: ${stored.sessionId}\nSchema: ${stored.schemaVersion}\nWindow (monotonic ns): [${stored.windowStartNanos}, ${stored.windowEndNanos})\nDuration: ${(stored.windowEndNanos - stored.windowStartNanos) / 1_000_000_000}s\nSaved: ${Instant.ofEpochMilli(stored.persistedAtMillis)}") }
                            item { Text("Sources: ${stored.sourceLabels}\nSamples: accel=${stored.accelCount}, gyro=${stored.gyroCount}\nDiagnostics (session cumulative): ${stored.diagnostics}") }
                            itemsIndexed(FeatureSchema.names) { index, name ->
                                val observed = when (index) {
                                    in 12..19 -> stored.accelCount > 0
                                    in 20..27 -> stored.gyroCount > 0
                                    else -> false
                                }
                                Text("$name: ${String.format(Locale.ROOT, "%.6f", stored.values[index])}${if (observed) "" else " (not observed)"}")
                            }
                        }
                    }
                }
            }
        }
    }
}
