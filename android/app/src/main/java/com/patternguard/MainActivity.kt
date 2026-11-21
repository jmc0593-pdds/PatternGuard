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
            val enrollment by model.enrollmentState.collectAsStateWithLifecycle()
            val enrolledVectors by model.enrollmentVectorCount.collectAsStateWithLifecycle()
            val enrollmentElapsed by model.enrollmentElapsed.collectAsStateWithLifecycle()
            val enrollmentResult by model.enrollmentResult.collectAsStateWithLifecycle()
            val latestScore by model.latestScore.collectAsStateWithLifecycle()
            val enrollmentError by model.enrollmentError.collectAsStateWithLifecycle()
            val scoringError by model.scoringError.collectAsStateWithLifecycle()
            val enrollmentBusy by model.enrollmentBusy.collectAsStateWithLifecycle()
            val recoveryReason by model.recoveryReason.collectAsStateWithLifecycle()
            val retrainStatus by model.retrainStatus.collectAsStateWithLifecycle()
            val pendingAnomalies by model.pendingAnomalies.collectAsStateWithLifecycle()
            val pendingAnomalyCount by model.pendingAnomalyCount.collectAsStateWithLifecycle()
            val retrainError by model.retrainError.collectAsStateWithLifecycle()
            val retrainBusy by model.retrainBusy.collectAsStateWithLifecycle()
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
                        item {
                            EnrollmentSection(
                                state = enrollment,
                                vectors = enrolledVectors,
                                elapsedMillis = enrollmentElapsed,
                                result = enrollmentResult,
                                busy = enrollmentBusy,
                                onStart = model::startEnrollment,
                                onFinish = model::finishEnrollment,
                                onCancel = model::cancelEnrollment,
                                onReset = model::resetBaseline,
                                recoveryReason = recoveryReason,
                                startedAtMillis = model.enrollmentStartedAtMillis,
                                onRecover = model::recoverBaseline,
                            )
                        }
                        if (enrollment == com.patternguard.enrollment.EnrollmentManager.State.ACTIVE) {
                            item {
                                latestScore?.let {
                                    Text("Last window score: ${String.format(Locale.ROOT, "%.4f", it.score)} " +
                                        "(threshold ${String.format(Locale.ROOT, "%.4f", it.threshold)})" +
                                        if (it.alert) " — ANOMALOUS" else "")
                                } ?: Text("No windows scored yet. An anomaly score is not a probability of owner identity.")
                            }
                            item {
                                RetrainSection(
                                    status = retrainStatus,
                                    pending = pendingAnomalies,
                                    pendingCount = pendingAnomalyCount,
                                    busy = retrainBusy,
                                    onToggle = model::setRetrainingEnabled,
                                    onPolicy = model::setRetrainPolicy,
                                    onRetrainNow = model::retrainNow,
                                    onLabel = model::labelAnomaly,
                                )
                            }
                        }
                        error?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
                        enrollmentError?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
                        retrainError?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
                        scoringError?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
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

@Composable
internal fun RetrainSection(
    status: com.patternguard.retrain.RetrainManager.Status,
    pending: List<com.patternguard.data.UnreviewedAnomaly>,
    pendingCount: Long,
    busy: Boolean,
    onToggle: (Boolean) -> Unit,
    onPolicy: (com.patternguard.retrain.RetrainManager.Policy) -> Unit,
    onRetrainNow: () -> Unit,
    onLabel: (Long, Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Baseline retraining", style = MaterialTheme.typography.titleLarge)
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Switch(checked = status.enabled, onCheckedChange = onToggle, enabled = !busy)
            Text("Periodic retraining (every 24 h, battery not low)", Modifier.padding(start = 8.dp))
        }
        if (!status.enabled) {
            Text("Retraining disabled. The current baseline stays unchanged until re-enabled.")
        } else {
            Text(
                if (status.lastRunAtMillis > 0)
                    "Last retrain: ${Instant.ofEpochMilli(status.lastRunAtMillis)} · " +
                        "${status.vectorsUsed} vectors used · ${status.excludedWindows} excluded · " +
                        "policy ${status.policy.name.lowercase().replaceFirstChar { it.uppercase() }}"
                else "No retrain has run yet."
            )
        }
        Text("Anomaly policy", style = MaterialTheme.typography.titleSmall)
        com.patternguard.retrain.RetrainManager.Policy.entries.forEach { policy ->
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                RadioButton(
                    selected = status.policy == policy,
                    onClick = { onPolicy(policy) },
                    enabled = !busy && status.enabled,
                )
                Text(
                    when (policy) {
                        com.patternguard.retrain.RetrainManager.Policy.STRICT ->
                            "Strict — unreviewed anomalous windows stay out of training"
                        com.patternguard.retrain.RetrainManager.Policy.ADAPTIVE ->
                            "Adaptive — every non-intruder window trains (drift-friendly)"
                    },
                    Modifier.padding(start = 8.dp),
                )
            }
        }
        Text(
            "Strict protects the baseline from intruder drift but can freeze it if alerts are ignored. " +
                "Adaptive follows behavior changes but may absorb an unreviewed intruder. " +
                "Your review labels are recorded in both modes.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(enabled = !busy && status.enabled, onClick = onRetrainNow) {
            Text("Retrain now")
        }
        status.lastError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (pendingCount > 0) {
            Text("Anomalous windows pending review: $pendingCount", style = MaterialTheme.typography.titleSmall)
            Text("Confirm whether these were you. Confirmed windows re-enter training under Strict; \"Not me\" marks them as intruder.", style = MaterialTheme.typography.bodySmall)
            pending.forEach { anomaly ->
                Row(
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "${Instant.ofEpochMilli(anomaly.vector.persistedAtMillis)} · " +
                            "score ${String.format(Locale.ROOT, "%.4f", anomaly.score)}",
                        Modifier.weight(1f),
                    )
                    TextButton(enabled = !busy, onClick = { onLabel(anomaly.vector.id, true) }) { Text("It was me") }
                    TextButton(enabled = !busy, onClick = { onLabel(anomaly.vector.id, false) }) { Text("Not me") }
                }
            }
        }
    }
}

@Composable
internal fun EnrollmentSection(
    state: com.patternguard.enrollment.EnrollmentManager.State,
    vectors: Long,
    elapsedMillis: Long,
    result: com.patternguard.enrollment.EnrollmentManager.Result?,
    busy: Boolean,
    onStart: () -> Unit,
    onFinish: (early: Boolean) -> Unit,
    onCancel: () -> Unit,
    onReset: () -> Unit,
    recoveryReason: String? = null,
    startedAtMillis: Long = 0L,
    onRecover: () -> Unit = {},
) {
    var confirmRecovery by remember { mutableStateOf(false) }
    val validStart = startedAtMillis > 0 && startedAtMillis <= System.currentTimeMillis()
    if (confirmRecovery && state == com.patternguard.enrollment.EnrollmentManager.State.RECOVERY_REQUIRED) AlertDialog(
        onDismissRequest = { confirmRecovery = false },
        title = { Text("Recover existing baseline?") },
        text = { Text("Rebuild using $vectors stored vectors since ${Instant.ofEpochMilli(startedAtMillis)}. " +
            "The original enrollment start and captured vectors will be kept. " +
            "Periodic retraining will be paused and remain disabled for evaluation.") },
        confirmButton = {
            TextButton(enabled = !busy && vectors > 0 && validStart, onClick = { confirmRecovery = false; onRecover() }) {
                Text("Recover using stored data")
            }
        },
        dismissButton = { TextButton(onClick = { confirmRecovery = false }) { Text("Not now") } },
    )
    var confirmReset by remember { mutableStateOf(false) }
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text("Reset baseline?") },
        text = { Text("This permanently removes the baseline, captured vectors, raw samples, and score history. This cannot be undone.") },
        confirmButton = {
            TextButton(enabled = !busy, onClick = { confirmReset = false; onReset() }) { Text("Delete baseline and data") }
        },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Keep data") } },
    )
    val minVectors = com.patternguard.enrollment.EnrollmentManager.MIN_VECTORS
    val minMillis = com.patternguard.enrollment.EnrollmentManager.MIN_DURATION_MILLIS
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Owner baseline", style = MaterialTheme.typography.titleLarge)
        when (state) {
            com.patternguard.enrollment.EnrollmentManager.State.CHECKING -> {
                Text("Checking the saved baseline before enabling scoring…")
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            com.patternguard.enrollment.EnrollmentManager.State.RECOVERY_REQUIRED -> {
                Text(recoveryReason ?: "The saved baseline needs recovery. Captured vectors have not been reset.")
                Text("Stored enrollment vectors: $vectors")
                if (validStart) Text("Original enrollment start: ${Instant.ofEpochMilli(startedAtMillis)}")
                else Text("The original enrollment start is missing or invalid. Recovery cannot select data safely.",
                    color = MaterialTheme.colorScheme.error)
                if (vectors == 0L) Text("No vectors remain for this enrollment. Keep your backup and review the data before continuing.")
                Button(enabled = !busy && vectors > 0 && validStart, onClick = { confirmRecovery = true }) {
                    Text("Recover baseline")
                }
            }
            com.patternguard.enrollment.EnrollmentManager.State.IDLE -> {
                Text("Enrollment trains an on-device baseline of how you move the phone. Nothing leaves the device. The score it produces is an anomaly score, not a probability of identity.")
                Button(enabled = !busy, onClick = onStart) { Text("Start enrollment") }
            }
            com.patternguard.enrollment.EnrollmentManager.State.ENROLLING -> {
                val hours = elapsedMillis / 3_600_000.0
                val minHours = minMillis / 3_600_000.0
                Text("Enrolling: $vectors / $minVectors vectors, ${String.format(Locale.ROOT, "%.1f", hours)} / ${String.format(Locale.ROOT, "%.1f", minHours)} h. Keep the capture running during normal use.")
                LinearProgressIndicator(
                    progress = { (vectors.toFloat() / minVectors).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(enabled = !busy && vectors > 0, onClick = { onFinish(vectors < minVectors || elapsedMillis < minMillis) }) { Text("Finish enrollment") }
                    OutlinedButton(enabled = !busy, onClick = onCancel) { Text("Cancel") }
                }
                Text("Finishing before the minimums is allowed but may produce a weak baseline.", style = MaterialTheme.typography.bodySmall)
            }
            com.patternguard.enrollment.EnrollmentManager.State.CALIBRATING -> {
                Text("Training baseline and calibrating threshold…")
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            com.patternguard.enrollment.EnrollmentManager.State.ACTIVE -> {
                result?.let {
                    Text("Baseline trained on ${it.trainingVectors} vectors, calibrated on ${it.calibrationVectors}. " +
                        "Threshold ${String.format(Locale.ROOT, "%.4f", it.threshold)} (${com.patternguard.enrollment.EnrollmentManager.OPERATING_POINT})." +
                        (if (it.lowConfidence) " Low-confidence baseline: consider recalibrating with more data." else ""))
                }
                Text("A 5% calibration target does not guarantee 5% false alerts on unseen sessions. Blocking is not enabled; scoring runs in observation mode only.")
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(enabled = !busy, onClick = onStart) { Text("Recalibrate") }
                    OutlinedButton(enabled = !busy, onClick = { confirmReset = true }) { Text("Reset baseline") }
                }
            }
        }
    }
}
