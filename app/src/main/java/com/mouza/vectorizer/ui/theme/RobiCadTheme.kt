package com.mouza.vectorizer.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * প্যান্টাগ্রাফের মতো পরিষ্কার লাইট SurveyNavy রঙের প্যালেট।
 * বাইরের রোদে বা মাঠে কাজ করার সময় স্পষ্ট কনট্রাস্ট ও সহজ পাঠযোগ্যতার জন্য তৈরি।
 */
object CadColors {
    // মূল SurveyNavy ব্র্যান্ড ও সফট নিউট্রাল সারফেস
    val Navy = Color(0xFF0A2447)
    val NavyDark = Color(0xFF071B36)
    val NavyLight = Color(0xFF163A6B)
    val PureWhite = Color(0xFFFFFFFF)
    val SoftCanvasTint = Color(0xFFF3F6FA)
    val InfoBannerBg = Color(0xFFEDF4FF)
    val InfoBannerBorder = Color(0xFFCFE0FF)
    val SegmentedTrackBg = Color(0xFFF0F3F8)

    // সারফেস ও বর্ডার টোকেন
    val Bg = SoftCanvasTint
    val Surface = PureWhite
    val SurfaceHigh = SegmentedTrackBg
    val SurfaceHighest = Color(0xFFE3EAF4)
    val Border = Color(0xFFDCE3ED)

    // প্রধান অ্যাক্সেন্ট (SurveyNavy) — সব বিদ্যমান বাটন ও সিলেক্টেড চিপ স্বয়ংক্রিয়ভাবে মানিয়ে নেবে
    val Gold = Navy
    val GoldDark = NavyDark
    val GoldSoft = InfoBannerBg
    val OnGold = PureWhite

    // সহায়ক অ্যাক্সেন্ট
    val Cyan = Color(0xFF0077E6)
    val Emerald = Color(0xFF008F63)
    val EmeraldSoft = Color(0xFFE6F7F1)
    val EmeraldBorder = Color(0xFF9EE0C9)
    val Coral = Color(0xFFC62828)
    val CoralSoft = Color(0xFFFFEBEF)
    val Amber = Color(0xFFE65100)
    val AmberSoft = Color(0xFFFFF2E8)
    val MapRed = Color(0xFFF50036)
    val CadGoldLine = Color(0xFFFFC82C)

    // টেক্সট রঙ
    val TextPrimary = Color(0xFF132033)
    val TextSecondary = Color(0xFF475569)
    val TextMuted = Color(0xFF64748B)

    // ক্যানভাস ব্যাকগ্রাউন্ড অপশন
    val CanvasBlack = Color(0xFF000000)
    val CanvasSlate = Color(0xFF0F172A)
    val CanvasPaper = Color(0xFFFAF6EE)
    val CanvasWhite = PureWhite
}

private val RobiCadLightColorScheme = lightColorScheme(
    primary = CadColors.Navy,
    onPrimary = CadColors.PureWhite,
    primaryContainer = CadColors.InfoBannerBg,
    onPrimaryContainer = CadColors.Navy,
    secondary = CadColors.Cyan,
    onSecondary = CadColors.PureWhite,
    secondaryContainer = Color(0xFFE8F4FF),
    onSecondaryContainer = Color(0xFF004B94),
    tertiary = CadColors.Emerald,
    onTertiary = CadColors.PureWhite,
    tertiaryContainer = CadColors.EmeraldSoft,
    onTertiaryContainer = Color(0xFF004D36),
    background = CadColors.Bg,
    onBackground = CadColors.TextPrimary,
    surface = CadColors.Surface,
    onSurface = CadColors.TextPrimary,
    surfaceVariant = CadColors.SurfaceHigh,
    onSurfaceVariant = CadColors.TextSecondary,
    surfaceContainerLowest = CadColors.PureWhite,
    surfaceContainerLow = CadColors.PureWhite,
    surfaceContainer = CadColors.SoftCanvasTint,
    surfaceContainerHigh = CadColors.SegmentedTrackBg,
    surfaceContainerHighest = CadColors.SurfaceHighest,
    outline = CadColors.Border,
    outlineVariant = Color(0xFFE7ECF3),
    error = CadColors.Coral,
    onError = CadColors.PureWhite,
    errorContainer = CadColors.CoralSoft,
    onErrorContainer = CadColors.Coral,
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
        colorScheme = RobiCadLightColorScheme,
        typography = RobiCadTypography,
        shapes = RobiCadShapes,
        content = content,
    )
}
