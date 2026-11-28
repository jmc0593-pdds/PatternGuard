package com.patternguard.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.patternguard.data.CaptureSessionEntity
import com.patternguard.data.FeatureVectorEntity
import com.patternguard.features.FeatureSchema
import com.patternguard.ui.components.*
import com.patternguard.ui.theme.pg
import java.time.Instant
import java.util.Locale

@Composable
fun DiagnosticsScreen(
    session: CaptureSessionEntity?,
    vectorCount: Long,
    vector: FeatureVectorEntity?,
    sessionError: String?,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackRow("Settings", onBack)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.padding(top = 6.dp, bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Diagnostics", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    DevTag()
                }
                Text("Session and latest persisted vector", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.pg.muted)
            }

            PgCard {
                CardTitle("Sensors")
                LabeledRow("Accelerometer") {
                    StatusChip(if (session?.accelAvailable == true) "Registered" else "Unavailable",
                        if (session?.accelAvailable == true) PgKind.Ok else PgKind.Neutral)
                }
                LabeledRow("Gyroscope") {
                    StatusChip(if (session?.gyroAvailable == true) "Registered" else "Unavailable",
                        if (session?.gyroAvailable == true) PgKind.Ok else PgKind.Neutral)
                }
                session?.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                sessionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }

            PgCard {
                CardTitle("Samples")
                val cells = listOf(
                    "Accepted" to (session?.samples ?: 0L),
                    "Initial partial" to (session?.partialSamples ?: 0L),
                    "Late" to (session?.lateSamples ?: 0L),
                    "Invalid" to (session?.invalidSamples ?: 0L),
                    "Dropped" to (session?.droppedSamples ?: 0L),
                    "Stored vectors" to vectorCount,
                )
                cells.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                        row.forEach { (label, value) ->
                            androidx.compose.material3.Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(Modifier.padding(10.dp, 12.dp)) {
                                    Text(label, style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.pg.muted)
                                    Text(String.format(Locale.ROOT, "%,d", value),
                                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            PgCard {
                if (vector == null) {
                    CardTitle("Latest vector")
                    Text("Waiting for a complete nonempty 30-second window. The first result can take 30–60 seconds plus finalization delay.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.pg.muted)
                } else {
                    CardTitle("Latest vector · schema ${vector.schemaVersion}")
                    Text(
                        "session ${vector.sessionId.take(8)}… · " +
                            "${(vector.windowEndNanos - vector.windowStartNanos) / 1_000_000_000} s · " +
                            "accel=${vector.accelCount} gyro=${vector.gyroCount}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.pg.muted,
                    )
                    Text("Window: [${vector.windowStartNanos}, ${vector.windowEndNanos})\nSaved: ${Instant.ofEpochMilli(vector.persistedAtMillis)}\nSources: ${vector.sourceLabels}\nDiagnostics (session cumulative): ${vector.diagnostics}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.pg.muted,
                        modifier = Modifier.padding(top = 8.dp))
                    FeatureSchema.names.forEachIndexed { index, name ->
                        val observed = when (index) {
                            in 12..19 -> vector.accelCount > 0
                            in 20..27 -> vector.gyroCount > 0
                            else -> false
                        }
                        LabeledRow(name) {
                            Text(
                                String.format(Locale.ROOT, "%.6f", vector.values[index]) +
                                    if (observed) "" else " (not observed)",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
