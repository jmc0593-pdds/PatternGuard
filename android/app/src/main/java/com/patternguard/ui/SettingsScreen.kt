package com.patternguard.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.patternguard.BuildConfig
import com.patternguard.enrollment.EnrollmentManager
import com.patternguard.retrain.RetrainManager
import com.patternguard.ui.components.*
import com.patternguard.ui.theme.pg
import java.time.Instant
import java.util.Locale

@Composable
fun SettingsScreen(
    enrollmentState: EnrollmentManager.State,
    enrollmentResult: EnrollmentManager.Result?,
    enrollmentBusy: Boolean,
    retrainStatus: RetrainManager.Status,
    retrainBusy: Boolean,
    retrainError: String? = null,
    consent: Boolean,
    onRecalibrate: () -> Unit,
    onResetBaseline: () -> Unit,
    onRetrainToggle: (Boolean) -> Unit,
    onPolicy: (RetrainManager.Policy) -> Unit,
    onRetrainNow: () -> Unit,
    onConsentChange: (Boolean) -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenEnrollment: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader("Settings", "Everything stays on this device")

        if (enrollmentState == EnrollmentManager.State.RECOVERY_REQUIRED) {
            Surface(
                color = MaterialTheme.colorScheme.pg.warnSoft,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenEnrollment),
            ) {
                Row(Modifier.padding(12.dp, 14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("The saved baseline needs recovery.", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.pg.warn, modifier = Modifier.weight(1f))
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
                        tint = MaterialTheme.colorScheme.pg.warn)
                }
            }
        }

        BaselineCard(enrollmentState, enrollmentResult, enrollmentBusy, onRecalibrate, onResetBaseline)
        RetrainingCard(retrainStatus, retrainBusy, onRetrainToggle, onPolicy, onRetrainNow)
        retrainError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        TouchCaptureCard()
        UsageStatsCard()

        PgCard {
            CardTitle("Privacy")
            LabeledRow("Raw sensor data") { Text("10 min", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold) }
            LabeledRow("Feature vectors") { Text("30 days", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold) }
            LabeledRow("Local motion capture") {
                Switch(checked = consent, onCheckedChange = onConsentChange)
            }
            Text("Raw data is retained for 10 minutes; vectors for 30 days. Only gesture metadata is collected; screen content is never read. Uninstalling removes local data.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.pg.muted,
                modifier = Modifier.padding(top = 6.dp))
        }

        if (BuildConfig.DEBUG) {
            PgCard(Modifier.clickable(onClick = onOpenDiagnostics)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Diagnostics", style = MaterialTheme.typography.bodyLarge)
                        DevTag()
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Diagnostics",
                        tint = MaterialTheme.colorScheme.pg.muted)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
fun BaselineCard(
    state: EnrollmentManager.State,
    result: EnrollmentManager.Result?,
    busy: Boolean,
    onRecalibrate: () -> Unit,
    onReset: () -> Unit,
) {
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
    PgCard {
        CardTitle("Owner baseline")
        LabeledRow("Status") {
            StatusChip(
                when (state) {
                    EnrollmentManager.State.ACTIVE -> "Active"
                    EnrollmentManager.State.ENROLLING -> "Enrolling"
                    EnrollmentManager.State.CALIBRATING -> "Calibrating"
                    EnrollmentManager.State.RECOVERY_REQUIRED -> "Recovery required"
                    else -> "Not set"
                },
                when (state) {
                    EnrollmentManager.State.ACTIVE -> PgKind.Ok
                    EnrollmentManager.State.RECOVERY_REQUIRED -> PgKind.Warn
                    else -> PgKind.Neutral
                },
            )
        }
        result?.let {
            LabeledRow("Trained on") {
                Text(String.format(Locale.ROOT, "%,d", it.trainingVectors) + " vectors",
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
            LabeledRow("Threshold") {
                Text(String.format(Locale.ROOT, "%.4f", it.threshold),
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
            if (it.lowConfidence) {
                Text("Low-confidence baseline: consider recalibrating with more data.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.pg.muted)
            }
        }
        if (state == EnrollmentManager.State.ACTIVE) {
            Text("A 5% calibration target does not guarantee 5% false alerts on unseen sessions. Blocking is not enabled; scoring runs in observation mode only.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.pg.muted,
                modifier = Modifier.padding(top = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 10.dp)) {
                OutlinedButton(enabled = !busy, onClick = onRecalibrate, modifier = Modifier.weight(1f)) { Text("Recalibrate") }
                OutlinedButton(enabled = !busy, onClick = { confirmReset = true }, modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.pg.bad)) {
                    Text("Reset baseline")
                }
            }
        }
    }
}

@Composable
private fun TouchCaptureCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var enabled by remember { mutableStateOf(com.patternguard.capture.AccessibilityStatus.isEnabled(context)) }
    DisposableEffect(Unit) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                enabled = com.patternguard.capture.AccessibilityStatus.isEnabled(context)
            }
        }
        val lifecycle = (context as? androidx.lifecycle.LifecycleOwner)?.lifecycle
            ?: (context as? androidx.activity.ComponentActivity)?.lifecycle
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    PgCard {
        CardTitle("Touch signals")
        LabeledRow("Accessibility capture") {
            StatusChip(if (enabled) "Enabled" else "Disabled", if (enabled) PgKind.Ok else PgKind.Warn)
        }
        Text("Counts taps and scroll velocity system-wide as gesture metadata. It never reads screen content. Touch features stay zero while disabled.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.pg.muted,
            modifier = Modifier.padding(top = 6.dp))
        OutlinedButton(
            enabled = !enabled,
            onClick = {
                context.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            },
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        ) { Text("Enable in accessibility settings") }
    }
}

@Composable
private fun UsageStatsCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var granted by remember { mutableStateOf(com.patternguard.capture.UsageAccessStatus.isGrantedFast(context)) }
    DisposableEffect(Unit) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                granted = com.patternguard.capture.UsageAccessStatus.isGrantedFast(context)
            }
        }
        val lifecycle = (context as? androidx.lifecycle.LifecycleOwner)?.lifecycle
            ?: (context as? androidx.activity.ComponentActivity)?.lifecycle
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    PgCard {
        CardTitle("App usage signals")
        LabeledRow("Usage access") {
            StatusChip(if (granted) "Granted" else "Not granted", if (granted) PgKind.Ok else PgKind.Warn)
        }
        Text("Counts which apps are in the foreground and when, as hashed identifiers only — app names are never stored. Without it, accessibility window events provide a partial fallback.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.pg.muted,
            modifier = Modifier.padding(top = 6.dp))
        OutlinedButton(
            enabled = !granted,
            onClick = {
                context.startActivity(
                    com.patternguard.capture.UsageAccessStatus.settingsIntent()
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            },
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        ) { Text("Grant usage access") }
    }
}

@Composable
private fun RetrainingCard(
    status: RetrainManager.Status,
    busy: Boolean,
    onToggle: (Boolean) -> Unit,
    onPolicy: (RetrainManager.Policy) -> Unit,
    onRetrainNow: () -> Unit,
) {
    PgCard {
        CardTitle("Retraining")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Periodic retraining", style = MaterialTheme.typography.bodyMedium)
                Text("Every 24 h, battery not low", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.pg.muted)
            }
            Switch(checked = status.enabled, onCheckedChange = onToggle, enabled = !busy)
        }
        if (!status.enabled) {
            Text("Retraining disabled. The current baseline stays unchanged until re-enabled.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.pg.muted,
                modifier = Modifier.padding(top = 6.dp))
        } else {
            RetrainManager.Policy.entries.forEach { policy ->
                val selected = status.policy == policy
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .selectable(
                            selected = selected,
                            enabled = !busy && status.enabled,
                            role = Role.RadioButton,
                            onClick = { onPolicy(policy) },
                        )
                        .padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = selected, onClick = null, enabled = !busy && status.enabled)
                    Column(Modifier.padding(start = 8.dp)) {
                        Text(
                            when (policy) {
                                RetrainManager.Policy.STRICT -> "Strict"
                                RetrainManager.Policy.ADAPTIVE -> "Adaptive"
                            },
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            when (policy) {
                                RetrainManager.Policy.STRICT -> "Unreviewed anomalies stay out of training"
                                RetrainManager.Policy.ADAPTIVE -> "Every non-intruder window trains"
                            },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.pg.muted)
                    }
                }
            }
            Text(
                if (status.lastRunAtMillis > 0)
                    "Last run: ${Instant.ofEpochMilli(status.lastRunAtMillis)} · " +
                        "${status.vectorsUsed} used · ${status.excludedWindows} excluded"
                else "No retrain has run yet.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.pg.muted,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                "Strict protects the baseline from intruder drift but can freeze it if alerts are ignored. " +
                    "Adaptive follows behavior changes but may absorb an unreviewed intruder.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.pg.muted,
                modifier = Modifier.padding(top = 4.dp),
            )
            OutlinedButton(enabled = !busy && status.enabled, onClick = onRetrainNow,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) { Text("Retrain now") }
        }
        status.lastError?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
    }
}
