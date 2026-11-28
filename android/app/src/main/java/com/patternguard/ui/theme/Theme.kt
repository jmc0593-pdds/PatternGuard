package com.patternguard.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** App-specific semantic colors that have no Material 3 slot. */
class PgColors(
    val ok: Color,
    val okSoft: Color,
    val warn: Color,
    val warnSoft: Color,
    val bad: Color,
    val badSoft: Color,
    val muted: Color,
    val line: Color,
    val surface2: Color,
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF1F5F7A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE1EEF3),
    onPrimaryContainer = Color(0xFF1F5F7A),
    secondary = Color(0xFF5B6877),
    background = Color(0xFFEEF1F4),
    onBackground = Color(0xFF14202B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF14202B),
    surfaceVariant = Color(0xFFF4F6F8),
    onSurfaceVariant = Color(0xFF5B6877),
    outline = Color(0xFFDDE2E8),
    error = Color(0xFFB3261E),
    errorContainer = Color(0xFFF9E1DF),
    onErrorContainer = Color(0xFFB3261E),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF6FB7D1),
    onPrimary = Color(0xFF0B1A21),
    primaryContainer = Color(0xFF1B3441),
    onPrimaryContainer = Color(0xFF6FB7D1),
    secondary = Color(0xFF97A5B3),
    background = Color(0xFF0F1519),
    onBackground = Color(0xFFE6ECF1),
    surface = Color(0xFF172027),
    onSurface = Color(0xFFE6ECF1),
    surfaceVariant = Color(0xFF1D2831),
    onSurfaceVariant = Color(0xFF97A5B3),
    outline = Color(0xFF2A3641),
    error = Color(0xFFF08A82),
    errorContainer = Color(0xFF3B1C1A),
    onErrorContainer = Color(0xFFF08A82),
)

private val LightPg = PgColors(
    ok = Color(0xFF2E7D5B), okSoft = Color(0xFFE1F1EA),
    warn = Color(0xFFB45309), warnSoft = Color(0xFFFBEBD6),
    bad = Color(0xFFB3261E), badSoft = Color(0xFFF9E1DF),
    muted = Color(0xFF5B6877), line = Color(0xFFDDE2E8), surface2 = Color(0xFFF4F6F8),
)

private val DarkPg = PgColors(
    ok = Color(0xFF5CC49B), okSoft = Color(0xFF16322A),
    warn = Color(0xFFE8A24A), warnSoft = Color(0xFF3A2B14),
    bad = Color(0xFFF08A82), badSoft = Color(0xFF3B1C1A),
    muted = Color(0xFF97A5B3), line = Color(0xFF2A3641), surface2 = Color(0xFF1D2831),
)

val LocalPgColors = staticCompositionLocalOf { LightPg }

val ColorScheme.pg: PgColors
    @Composable @ReadOnlyComposable get() = LocalPgColors.current

@Composable
fun PatternGuardTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalPgColors provides if (darkTheme) DarkPg else LightPg) {
        MaterialTheme(colorScheme = if (darkTheme) DarkScheme else LightScheme, content = content)
    }
}
