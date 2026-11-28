package com.patternguard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.patternguard.enrollment.EnrollmentManager
import com.patternguard.ui.components.*
import com.patternguard.ui.theme.pg
import java.time.Instant
import java.util.Locale

@Composable
fun BackRow(label: String, onBack: () -> Unit) {
    Row(
        Modifier.clickable(onClick = onBack).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back",
            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Text(label, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun EnrollmentScreen(
    state: EnrollmentManager.State,
    vectors: Long,
    elapsedMillis: Long,
    result: EnrollmentManager.Result?,
    busy: Boolean,
    recoveryReason: String?,
    startedAtMillis: Long,
    onStart: () -> Unit,
    onFinish: (early: Boolean) -> Unit,
    onCancel: () -> Unit,
    onRecover: () -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
    operationError: String? = null,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackRow("Status", onBack)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ScreenHeader("Owner baseline", "Keep capture running during normal use")
            StepsRow(state)
            operationError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            when (state) {
                EnrollmentManager.State.CHECKING -> {
                    PgCard {
                        Text("Checking the saved baseline before enabling scoring…",
                            style = MaterialTheme.typography.bodyMedium)
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
                    }
                }
                EnrollmentManager.State.RECOVERY_REQUIRED -> {
                    RecoveryCard(vectors, busy, recoveryReason, startedAtMillis, onRecover)
                }
                EnrollmentManager.State.IDLE -> {
                    PgCard {
                        Text("Enrollment trains an on-device baseline of how you move the phone. Nothing leaves the device. The score it produces is an anomaly score, not a probability of identity.",
                            style = MaterialTheme.typography.bodyMedium)
                        Button(enabled = !busy, onClick = onStart,
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("Start enrollment") }
                    }
                }
                EnrollmentManager.State.ENROLLING -> {
                    PgCard {
                        CardTitle("Progress")
                        val minVectors = EnrollmentManager.MIN_VECTORS
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom) {
                            Text(String.format(Locale.ROOT, "%,d", vectors),
                                style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                            Text("of ${String.format(Locale.ROOT, "%,d", minVectors)} vectors",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.pg.muted)
                        }
                        LinearProgressIndicator(
                            progress = { (vectors.toFloat() / minVectors).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                        val hours = elapsedMillis / 3_600_000.0
                        val minHours = EnrollmentManager.MIN_DURATION_MILLIS / 3_600_000.0
                        LabeledRow("Elapsed") {
                            Text("${String.format(Locale.ROOT, "%.1f", hours)} h of ${String.format(Locale.ROOT, "%.1f", minHours)} h",
                                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(12.dp, 14.dp)) {
                            Text("Tip", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text("Use the phone as you normally do. Let others use it only after enrollment.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                    Text("Finishing before the minimums is allowed but may produce a weak baseline.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.pg.muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(enabled = !busy && vectors > 0, modifier = Modifier.weight(1f),
                            onClick = {
                                onFinish(vectors < EnrollmentManager.MIN_VECTORS ||
                                    elapsedMillis < EnrollmentManager.MIN_DURATION_MILLIS)
                            }) { Text("Finish enrollment") }
                        OutlinedButton(enabled = !busy, onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Cancel") }
                    }
                }
                EnrollmentManager.State.CALIBRATING -> {
                    PgCard {
                        Text("Training baseline and calibrating threshold…",
                            style = MaterialTheme.typography.bodyMedium)
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
                    }
                }
                EnrollmentManager.State.ACTIVE -> {
                    BaselineCard(state, result, busy, onRecalibrate = onStart, onReset = onReset)
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun StepsRow(state: EnrollmentManager.State) {
    val current = when (state) {
        EnrollmentManager.State.IDLE, EnrollmentManager.State.CHECKING,
        EnrollmentManager.State.RECOVERY_REQUIRED, EnrollmentManager.State.ENROLLING -> 0
        EnrollmentManager.State.CALIBRATING -> 2
        EnrollmentManager.State.ACTIVE -> 3
    }
    val labels = listOf("Capture", "Train", "Calibrate", "Active")
    val pg = MaterialTheme.colorScheme.pg
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        labels.forEachIndexed { i, label ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(
                            when {
                                i < current -> pg.ok
                                i == current -> MaterialTheme.colorScheme.primary
                                else -> pg.line
                            },
                            RoundedCornerShape(4.dp),
                        )
                )
                Text(label, style = MaterialTheme.typography.labelSmall,
                    color = if (i == current) MaterialTheme.colorScheme.onSurface else pg.muted,
                    fontWeight = if (i == current) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun RecoveryCard(
    vectors: Long,
    busy: Boolean,
    recoveryReason: String?,
    startedAtMillis: Long,
    onRecover: () -> Unit,
) {
    var confirmRecovery by remember { mutableStateOf(false) }
    val validStart = startedAtMillis > 0 && startedAtMillis <= System.currentTimeMillis()
    if (confirmRecovery) AlertDialog(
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
    PgCard {
        Text(recoveryReason ?: "The saved baseline needs recovery. Captured vectors have not been reset.",
            style = MaterialTheme.typography.bodyMedium)
        LabeledRow("Stored enrollment vectors") {
            Text("$vectors", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
        if (validStart) {
            LabeledRow("Original enrollment start") {
                Text("${Instant.ofEpochMilli(startedAtMillis)}", style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold)
            }
        } else {
            Text("The original enrollment start is missing or invalid. Recovery cannot select data safely.",
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (vectors == 0L) {
            Text("No vectors remain for this enrollment. Keep your backup and review the data before continuing.",
                style = MaterialTheme.typography.bodySmall)
        }
        Button(enabled = !busy && vectors > 0 && validStart, onClick = { confirmRecovery = true },
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) { Text("Recover baseline") }
    }
}
