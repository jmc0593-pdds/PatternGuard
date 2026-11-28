package com.patternguard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.patternguard.data.UnreviewedAnomaly
import com.patternguard.ui.components.*
import com.patternguard.ui.theme.pg
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val WHEN_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, HH:mm")

@Composable
fun ReviewScreen(
    pending: List<UnreviewedAnomaly>,
    pendingCount: Long,
    reviewed: List<UnreviewedAnomaly>,
    reviewedCount: Long,
    busy: Boolean,
    onLabel: (Long, Boolean) -> Unit,
    onLabelAll: (Boolean) -> Unit,
) {
    var segment by remember { mutableStateOf(0) }
    var confirmLabelAll by remember { mutableStateOf(false) }
    if (confirmLabelAll) AlertDialog(
        onDismissRequest = { confirmLabelAll = false },
        title = { Text("Mark all pending windows as yours?") },
        text = { Text("All $pendingCount anomalous windows awaiting review will be labeled as yours and re-enter training under Strict. Only confirm if you are sure it was you using the device during that period.") },
        confirmButton = {
            TextButton(enabled = !busy, onClick = { confirmLabelAll = false; onLabelAll(true) }) { Text("Mark all as me") }
        },
        dismissButton = { TextButton(onClick = { confirmLabelAll = false }) { Text("Cancel") } },
    )
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader("Review",
            if (pendingCount > 0) "$pendingCount anomalous windows waiting" else "All caught up")
        PgSegmented(listOf("Pending · $pendingCount", "Reviewed · $reviewedCount"), segment) { segment = it }

        if (segment == 0) {
            if (pendingCount == 0L) {
                Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(72.dp).background(MaterialTheme.colorScheme.pg.okSoft, CircleShape),
                            contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Check, contentDescription = null,
                                tint = MaterialTheme.colorScheme.pg.ok, modifier = Modifier.size(34.dp))
                        }
                        Text("Nothing to review", style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold)
                        Text("Windows scored above the threshold will show up here so you can confirm who was holding the phone.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.pg.muted)
                    }
                }
            } else {
                Text("Confirm whether these were you. Confirmed windows can re-enter training under Strict. \"Not me\" marks them as intruder.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.pg.muted)
                OutlinedButton(enabled = !busy, onClick = { confirmLabelAll = true },
                    modifier = Modifier.fillMaxWidth()) { Text("Mark all as me") }
                pending.forEach { anomaly ->
                    PgCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom) {
                            Text(anomaly.vector.persistedAtMillis.let {
                                Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(WHEN_FORMAT)
                            }, fontWeight = FontWeight.SemiBold)
                            Text(String.format(Locale.ROOT, "%.4f", anomaly.score),
                                color = MaterialTheme.colorScheme.pg.warn, fontWeight = FontWeight.SemiBold)
                        }
                        Text("30 s window · threshold ${String.format(Locale.ROOT, "%.4f", anomaly.threshold)}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.pg.muted)
                        ScoreGauge(anomaly.score, anomaly.threshold, Modifier.padding(top = 10.dp, bottom = 4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 10.dp)) {
                            OutlinedButton(enabled = !busy, modifier = Modifier.weight(1f),
                                onClick = { onLabel(anomaly.vector.id, true) }) { Text("It was me") }
                            OutlinedButton(enabled = !busy, modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.pg.bad),
                                onClick = { onLabel(anomaly.vector.id, false) }) { Text("Not me") }
                        }
                    }
                }
            }
        } else {
            if (reviewed.isEmpty()) {
                Text("No reviewed windows yet.", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.pg.muted)
            }
            reviewed.forEach { anomaly ->
                val owner = anomaly.vector.ownerLabel == "OWNER"
                PgCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(Instant.ofEpochMilli(anomaly.vector.persistedAtMillis)
                                .atZone(ZoneId.systemDefault()).format(WHEN_FORMAT),
                                fontWeight = FontWeight.SemiBold)
                            Text("Score ${String.format(Locale.ROOT, "%.4f", anomaly.score)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.pg.muted)
                        }
                        StatusChip(if (owner) "It was me" else "Not me",
                            if (owner) PgKind.Ok else PgKind.Bad)
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}
