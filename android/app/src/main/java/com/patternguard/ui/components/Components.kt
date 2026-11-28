package com.patternguard.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.patternguard.data.ScoreLogEntity
import com.patternguard.ui.theme.pg

enum class PgKind { Neutral, Ok, Warn, Bad }

@Composable
private fun kindColors(kind: PgKind): Pair<Color, Color> {
    val pg = MaterialTheme.colorScheme.pg
    return when (kind) {
        PgKind.Neutral -> MaterialTheme.colorScheme.surfaceVariant to pg.muted
        PgKind.Ok -> pg.okSoft to pg.ok
        PgKind.Warn -> pg.warnSoft to pg.warn
        PgKind.Bad -> pg.badSoft to pg.bad
    }
}

@Composable
fun PgCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.pg.line),
        elevation = CardDefaults.cardElevation(0.dp),
    ) {
        Column(Modifier.padding(14.dp, 16.dp), content = content)
    }
}

@Composable
fun CardTitle(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.pg.muted,
        modifier = Modifier.padding(bottom = 10.dp),
    )
}

@Composable
fun LabeledRow(label: String, value: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.pg.muted)
        Row(verticalAlignment = Alignment.CenterVertically, content = value)
    }
}

@Composable
fun StatusChip(text: String, kind: PgKind = PgKind.Neutral) {
    val (bg, fg) = kindColors(kind)
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = fg,
        modifier = Modifier.background(bg, CircleShape).padding(horizontal = 9.dp, vertical = 3.dp),
    )
}

@Composable
fun DevTag() {
    Text(
        "DEV",
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.pg.warn,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.pg.warnSoft, RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

/** Horizontal gauge: score fill from 0..1, tick at the threshold position. */
@Composable
fun ScoreGauge(score: Double, threshold: Double, modifier: Modifier = Modifier) {
    val pg = MaterialTheme.colorScheme.pg
    val fill = if (score >= threshold) pg.warn else pg.ok
    val track = pg.surface2
    val tick = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
    Canvas(modifier.fillMaxWidth().height(12.dp)) {
        val trackH = 8.dp.toPx()
        val top = (size.height - trackH) / 2f
        drawRoundRect(track, size = androidx.compose.ui.geometry.Size(size.width, trackH),
            topLeft = Offset(0f, top), cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackH / 2f))
        drawRoundRect(fill, size = androidx.compose.ui.geometry.Size(size.width * score.coerceIn(0.0, 1.0).toFloat(), trackH),
            topLeft = Offset(0f, top), cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackH / 2f))
        val x = size.width * threshold.coerceIn(0.0, 1.0).toFloat()
        drawRect(tick, topLeft = Offset(x - 1.dp.toPx(), 0f),
            size = androidx.compose.ui.geometry.Size(2.dp.toPx(), size.height))
    }
}

/** Sparkline of the most recent window scores with a dashed threshold and alert dots. */
@Composable
fun ScoreSparkline(scores: List<ScoreLogEntity>, modifier: Modifier = Modifier) {
    val pg = MaterialTheme.colorScheme.pg
    val lineColor = MaterialTheme.colorScheme.primary
    Canvas(modifier.fillMaxWidth().height(70.dp)) {
        if (scores.isEmpty()) return@Canvas
        val ordered = scores.asReversed()
        val max = (ordered.maxOf { it.score } * 1.15).coerceAtLeast(ordered.maxOf { it.threshold } * 1.15)
        fun y(value: Double) = size.height * (1f - (value / max).coerceIn(0.0, 1.0)).toFloat()
        fun x(index: Int) = if (ordered.size == 1) size.width else size.width * index / (ordered.size - 1)
        val thY = y(ordered.last().threshold)
        drawLine(pg.muted, Offset(0f, thY), Offset(size.width, thY), strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f)))
        val points = ordered.mapIndexed { i, s -> Offset(x(i), y(s.score)) }
        for (i in 0 until points.size - 1) {
            drawLine(lineColor, points[i], points[i + 1], strokeWidth = 2.dp.toPx())
        }
        ordered.forEachIndexed { i, s ->
            if (s.alert) drawCircle(pg.warn, radius = 3.5.dp.toPx(), center = Offset(x(i), y(s.score)))
        }
    }
}

/** Two-option segmented control, styled after the mockup's `.seg`. */
@Composable
fun PgSegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val pg = MaterialTheme.colorScheme.pg
    Row(
        Modifier
            .fillMaxWidth()
            .background(pg.surface2, RoundedCornerShape(12.dp))
            .border(1.dp, pg.line, RoundedCornerShape(12.dp))
            .padding(3.dp),
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier
                    .weight(1f)
                    .background(
                        if (on) MaterialTheme.colorScheme.surface else Color.Transparent,
                        RoundedCornerShape(9.dp),
                    )
                    .let { if (on) it.border(1.dp, pg.line, RoundedCornerShape(9.dp)) else it }
                    .clickable { onSelect(i) }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (on) MaterialTheme.colorScheme.onSurface else pg.muted,
                )
            }
        }
    }
}
