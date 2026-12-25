package com.mouza.vectorizer.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object CadColors {
    val Bg = Color(0xFF0B0E14)
    val Surface = Color(0xFF141923)
    val SurfaceHigh = Color(0xFF1D2432)
    val SurfaceHighest = Color(0xFF273042)
    val Border = Color(0xFF2A3446)

    val Gold = Color(0xFFFFC82C)
    val GoldDark = Color(0xFFD99E00)
    val GoldSoft = Color(0x28FFC82C)
    val OnGold = Color(0xFF111318)

    val Cyan = Color(0xFF38BDF8)
    val Emerald = Color(0xFF22C55E)
    val Coral = Color(0xFFF87171)
    val Amber = Color(0xFFFB923C)

    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)

    val CanvasBlack = Color(0xFF000000)
    val CanvasSlate = Color(0xFF0F172A)
    val CanvasPaper = Color(0xFFFAF6EE)
}

private val RobiCadDarkColorScheme = darkColorScheme(
    primary = CadColors.Gold,
    onPrimary = CadColors.OnGold,
    primaryContainer = Color(0xFF3B2F0B),
    onPrimaryContainer = Color(0xFFFFE58F),
    secondary = CadColors.Cyan,
    onSecondary = Color(0xFF06202E),
    secondaryContainer = Color(0xFF0F2D3D),
    onSecondaryContainer = Color(0xFFBAE6FD),
    tertiary = CadColors.Emerald,
    onTertiary = Color(0xFF052E16),
    background = CadColors.Bg,
    onBackground = CadColors.TextPrimary,
    surface = CadColors.Surface,
    onSurface = CadColors.TextPrimary,
    surfaceVariant = CadColors.SurfaceHigh,
    onSurfaceVariant = CadColors.TextSecondary,
    surfaceContainerLowest = Color(0xFF080A0F),
    surfaceContainerLow = CadColors.Surface,
    surfaceContainer = CadColors.SurfaceHigh,
    surfaceContainerHigh = CadColors.SurfaceHighest,
    surfaceContainerHighest = Color(0xFF313C52),
    outline = CadColors.Border,
    outlineVariant = Color(0xFF1F2735),
    error = CadColors.Coral,
    onError = Color(0xFF2D0A0A),
)

private val RobiCadTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 24.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 19.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontSize = 10.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
    ),
)

private val RobiCadShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun RobiCadTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RobiCadDarkColorScheme,
        typography = RobiCadTypography,
        shapes = RobiCadShapes,
        content = content,
    )
}
