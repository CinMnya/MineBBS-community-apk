package net.cinmnya.minebbs.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF1668DC),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE9FF),
    onPrimaryContainer = Color(0xFF0B3A7A),
    secondary = Color(0xFF4A5A70),
    onSecondary = Color.White,
    background = Color(0xFFF3F5F8),
    onBackground = Color(0xFF1B1F24),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1B1F24),
    surfaceVariant = Color(0xFFEDF1F6),
    onSurfaceVariant = Color(0xFF5B6470),
    outline = Color(0xFFD9E0E8),
    outlineVariant = Color(0xFFE6EBF1),
    error = Color(0xFFC0392B)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF6DA8FF),
    onPrimary = Color(0xFF06192F),
    primaryContainer = Color(0xFF1B2F4D),
    onPrimaryContainer = Color(0xFFD6E6FF),
    secondary = Color(0xFFA9B7C9),
    onSecondary = Color(0xFF10161E),
    background = Color(0xFF0F1216),
    onBackground = Color(0xFFE7EBF0),
    surface = Color(0xFF181C22),
    onSurface = Color(0xFFE7EBF0),
    surfaceVariant = Color(0xFF222932),
    onSurfaceVariant = Color(0xFF9AA6B5),
    outline = Color(0xFF2D3642),
    outlineVariant = Color(0xFF232B35),
    error = Color(0xFFFF7A6B)
)

/** 当前是否使用深色主题：设置里选浅色/深色时以设置为准，跟随系统时看系统。 */
@Composable
fun useDarkTheme(): Boolean = when (AppSettings.themeMode) {
    1 -> false
    2 -> true
    else -> isSystemInDarkTheme()
}

@Composable
fun MineBbsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (useDarkTheme()) DarkColors else LightColors,
        content = content
    )
}
