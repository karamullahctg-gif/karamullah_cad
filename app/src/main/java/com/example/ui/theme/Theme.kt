package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val PantographColorScheme = lightColorScheme(
    primary = SurveyNavy,
    onPrimary = PureWhite,
    primaryContainer = InfoBannerBg,
    onPrimaryContainer = InfoBannerText,
    secondary = MapRed,
    onSecondary = PureWhite,
    secondaryContainer = MapRedSoftBg,
    onSecondaryContainer = MapRed,
    tertiary = MapGreen,
    onTertiary = PureWhite,
    tertiaryContainer = MapGreenSoftBg,
    onTertiaryContainer = MapGreen,
    background = PureWhite,
    onBackground = BodyInk,
    surface = PureWhite,
    onSurface = BodyInk,
    surfaceVariant = SegmentedTrackBg,
    onSurfaceVariant = MutedText,
    outline = SubtleBorder,
    outlineVariant = InfoBannerBorder,
)

private val PantographShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun PantographTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PantographColorScheme,
        typography = AppTypography,
        shapes = PantographShapes,
        content = content,
    )
}
