package com.patternguard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.patternguard.data.CaptureSessionEntity
import com.patternguard.data.ScoreLogEntity
import com.patternguard.enrollment.EnrollmentManager
import com.patternguard.ui.components.*
import com.patternguard.ui.theme.pg
import java.util.Locale

@Composable
fun StatusScreen(
    session: CaptureSessionEntity?,
    vectorCount: Long,
    latestScore: ScoreLogEntity?,
    recentScores: List<ScoreLogEntity>,
    recentAlertCount: Int,
    pendingAnomalyCount: Long,
    enrollmentState: EnrollmentManager.State,
    consent: Boolean,
    now: Long,
    nowMillis: Long,
    captureError: String?,
    scoringError: String?,
    onStartCapture: () -> Unit,
    onStopCapture: () -> Unit,
    onConsentChange: (Boolean) -> Unit,
    onOpenReview: () -> Unit,
    onStartEnrollment: () -> Unit,
) {
    val enrolled = enrollmentState == EnrollmentManager.State.ACTIVE
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader("PatternGuard", "Observation mode · blocking is off")

        when {
            !enrolled -> HeroCard("Baseline not set", "Scoring starts after enrollment", Icons.Filled.Person, PgKind.Neutral)
            latestScore?.alert == true || recentAlertCount > 0 ->
                HeroCard("Unusual motion", "$recentAlertCount windows above threshold in 10 min", Icons.Filled.Warning, PgKind.Warn)
            else -> HeroCard("Normal motion",
                latestScore?.let { "Last window scored ${minutesAgo(it.persistedAtMillis, nowMillis)}" }
                    ?: "No windows scored yet", Icons.Filled.CheckCircle, PgKind.Ok)
        }

        if (pendingAnomalyCount > 0) {
            Surface(
                color = MaterialTheme.colorScheme.pg.warnSoft,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenReview),
            ) {
                Row(Modifier.padding(12.dp, 14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("$pendingAnomalyCount windows need review", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.pg.warn)
                        Text("Tell us if this was you.", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.pg.warn)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Review",
                        tint = MaterialTheme.colorScheme.pg.warn)
                }
            }
        }

        if (enrolled) {
            PgCard {
                CardTitle("Anomaly score")
                if (latestScore != null) {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(String.format(Locale.ROOT, "%.4f", latestScore.score),
                            style = MaterialTheme.typography.headlineLarge,
                            color = if (latestScore.alert) MaterialTheme.colorScheme.pg.warn
                                    else MaterialTheme.colorScheme.onSurface)
                        Text("threshold ${String.format(Locale.ROOT, "%.4f", latestScore.threshold)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.pg.muted)
                    }
                    ScoreGauge(latestScore.score, latestScore.threshold, Modifier.padding(top = 10.dp, bottom = 4.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("0", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.pg.muted)
                        Text("1", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.pg.muted)
                    }
                    ScoreSparkline(recentScores, Modifier.padding(top = 10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Last ${recentScores.size.coerceAtMost(60)} windows",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.pg.muted)
                        Text("now", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.pg.muted)
                    }
                } else {
                    Text("No windows scored yet. An anomaly score is not a probability of owner identity.",
                        style = MaterialTheme.typography.bodyMedium)
                }
                scoringError?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
            }
        } else {
            PgCard {
                CardTitle("Set up your baseline")
                Text("PatternGuard learns how you move the phone. Everything stays on this device. Plan for about 24 hours of normal use.",
                    style = MaterialTheme.typography.bodyMedium)
                LabeledRow("1 · Capture normal use") { StatusChip("Next") }
                LabeledRow("2 · Train the baseline") {
                    Text("automatic", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.pg.muted)
                }
                LabeledRow("3 · Calibrate the threshold") {
                    Text("automatic", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.pg.muted)
                }
                Button(onClick = onStartEnrollment, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text("Start enrollment")
                }
            }
            PgCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("I agree to local motion capture. Raw data is kept 10 minutes, vectors 30 days. Touch is not collected.",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(checked = consent, onCheckedChange = onConsentChange)
                }
            }
        }

        PgCard {
            CardTitle("Capture")
            LabeledRow("State") {
                val running = session?.state == "RUNNING"
                StatusChip(if (running) "Running" else "Stopped",
                    if (running) PgKind.Ok else PgKind.Neutral)
            }
            LabeledRow("Stored vectors") {
                Text(String.format(Locale.ROOT, "%,d", vectorCount), style = MaterialTheme.typography.bodyMedium,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            }
            if (session?.state == "RUNNING") {
                val seconds = ((session.nextWindowStart + 30_000_000_000L - now).coerceAtLeast(0) / 1_000_000_000L)
                LabeledRow("Next window") {
                    Text("$seconds s", style = MaterialTheme.typography.bodyMedium,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                }
                Text("Empty windows produce no vector. Screen-off delivery may be delayed.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.pg.muted)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                if (session?.state == "RUNNING") {
                    OutlinedButton(onClick = onStopCapture, modifier = Modifier.weight(1f)) { Text("Stop capture") }
                } else {
                    Button(enabled = consent, onClick = onStartCapture, modifier = Modifier.weight(1f)) { Text("Start capture") }
                }
            }
            if (!consent && enrolled) {
                Text("Local capture consent is off. Enable it in Settings.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.pg.muted,
                    modifier = Modifier.padding(top = 6.dp))
            }
            captureError?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
        }

        Text("An anomaly score is not a probability of owner identity.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.pg.muted)
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
internal fun ScreenHeader(title: String, subtitle: String, trailing: (@Composable RowScope.() -> Unit)? = null) {
    Column(Modifier.padding(top = 6.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            trailing?.invoke(this)
        }
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.pg.muted)
    }
}

@Composable
private fun HeroCard(title: String, subtitle: String, icon: ImageVector, kind: PgKind) {
    val pg = MaterialTheme.colorScheme.pg
    val (bg, fg) = when (kind) {
        PgKind.Ok -> pg.okSoft to pg.ok
        PgKind.Warn -> pg.warnSoft to pg.warn
        PgKind.Bad -> pg.badSoft to pg.bad
        PgKind.Neutral -> pg.surface2 to pg.muted
    }
    PgCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(54.dp).background(bg, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(28.dp))
            }
            Column {
                Text(title, style = MaterialTheme.typography.titleLarge, color = fg,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.pg.muted)
            }
        }
    }
}

internal fun minutesAgo(thenMillis: Long, nowMillis: Long): String {
    val minutes = ((nowMillis - thenMillis).coerceAtLeast(0) / 60_000L)
    return if (minutes < 1) "just now" else "$minutes min ago"
}
