package net.cinmnya.minebbs.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 小黑盒风高对比度极简配色：黑/白主体排版 + 克制点睛色。 */
private val LightColors = lightColorScheme(
    primary = Color(0xFF14161A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFECEEF2),
    onPrimaryContainer = Color(0xFF14161A),
    secondary = Color(0xFF1E6BFF),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE8F0FF),
    onSecondaryContainer = Color(0xFF0E44B8),
    background = Color(0xFFF4F5F7),
    onBackground = Color(0xFF111317),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111317),
    surfaceVariant = Color(0xFFECEEF2),
    onSurfaceVariant = Color(0xFF6B7280),
    outline = Color(0xFFDDE1E7),
    outlineVariant = Color(0xFFEBECEF),
    error = Color(0xFFE53935),
    errorContainer = Color(0xFFFFEBEE),
    onErrorContainer = Color(0xFFB71C1C)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFF2F4F8),
    onPrimary = Color(0xFF0C0D10),
    primaryContainer = Color(0xFF23262E),
    onPrimaryContainer = Color(0xFFF2F4F8),
    secondary = Color(0xFF4F8BFF),
    onSecondary = Color(0xFF071636),
    secondaryContainer = Color(0xFF18243E),
    onSecondaryContainer = Color(0xFFC8DCFF),
    background = Color(0xFF0A0B0E),
    onBackground = Color(0xFFF0F2F5),
    surface = Color(0xFF14161B),
    onSurface = Color(0xFFF0F2F5),
    surfaceVariant = Color(0xFF1E2128),
    onSurfaceVariant = Color(0xFF8C93A3),
    outline = Color(0xFF262A34),
    outlineVariant = Color(0xFF1D2028),
    error = Color(0xFFFF6B6B),
    errorContainer = Color(0xFF3A1A1A),
    onErrorContainer = Color(0xFFFFD6D6)
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

private val AppTypography = Typography(
    titleLarge = TextStyle(
        fontSize = 21.sp,
        lineHeight = 27.sp,
        fontWeight = FontWeight.Black,
        letterSpacing = (-0.4).sp
    ),
    titleMedium = TextStyle(
        fontSize = 17.sp,
        lineHeight = 23.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp
    ),
    titleSmall = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Bold
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontSize = 13.5.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal
    ),
    labelMedium = TextStyle(
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.SemiBold
    )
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
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
