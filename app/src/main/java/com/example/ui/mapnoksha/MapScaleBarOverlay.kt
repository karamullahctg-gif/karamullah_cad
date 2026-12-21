package com.example.ui.mapnoksha

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.toBengaliDigits
import com.example.ui.theme.PureWhite
import org.osmdroid.util.GeoPoint
import java.util.Locale
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt

private val NICE_METERS = doubleArrayOf(
    2.0, 5.0, 10.0, 20.0, 25.0, 50.0, 100.0, 200.0, 250.0, 500.0,
    1000.0, 2000.0, 5000.0, 10000.0, 25000.0, 50000.0, 100000.0,
)

/**
 * Live Web-Mercator ground scale bar (meters + feet) plus optional tappable crosshair Lat/Lng badge.
 */
@Composable
fun MapScaleBarAndCoords(
    centerPoint: GeoPoint,
    zoomLevel: Double,
    showCoordinates: Boolean,
    onCopyCoordinates: (String) -> Unit,
    metersPerPx: Float = 0f,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density.coerceAtLeast(1f)
    val cosLat = cos(Math.toRadians(centerPoint.latitude)).coerceAtLeast(0.05)
    // Prefer exact osmdroid projection meters-per-pixel scaled to dp; fall back to Web-Mercator formula
    val metersPerDp = if (metersPerPx > 0f && metersPerPx.isFinite()) {
        metersPerPx.toDouble() * density
    } else {
        (156543.03392 * cosLat) / 2.0.pow(zoomLevel.coerceIn(2.0, 22.0))
    }
    val targetMaxDp = 88.0
    val rawMaxMeters = metersPerDp * targetMaxDp
    val chosenMeters = NICE_METERS.lastOrNull { it <= rawMaxMeters } ?: NICE_METERS.first()
    val barWidthDp = (chosenMeters / metersPerDp).toFloat().coerceIn(36f, 110f)

    val metricLabel = if (chosenMeters >= 1000.0) {
        "${toBengaliDigits((chosenMeters / 1000.0).roundToInt())} কিমি."
    } else {
        "${toBengaliDigits(chosenMeters.roundToInt())} মি."
    }
    val feetLabel = "${toBengaliDigits((chosenMeters * 3.28084).roundToInt())} ফুট"
    val coordAscii = String.format(Locale.US, "%.5f, %.5f", centerPoint.latitude, centerPoint.longitude)

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Surface(
            color = Color(0xB80A2447),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(0.75.dp, PureWhite.copy(alpha = 0.45f)),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "$metricLabel / $feetLabel",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = PureWhite,
                    maxLines = 1,
                )
                Canvas(
                    modifier = Modifier
                        .width(barWidthDp.dp)
                        .height(6.dp),
                ) {
                    val stroke = 2.dp.toPx()
                    val yBase = size.height - stroke / 2f
                    drawLine(PureWhite, Offset(0f, 0f), Offset(0f, size.height), strokeWidth = stroke)
                    drawLine(PureWhite, Offset(size.width, 0f), Offset(size.width, size.height), strokeWidth = stroke)
                    drawLine(PureWhite, Offset(0f, yBase), Offset(size.width, yBase), strokeWidth = stroke)
                }
            }
        }

        if (showCoordinates) {
            Surface(
                color = Color(0xB80A2447),
                shape = RoundedCornerShape(50),
                border = BorderStroke(0.75.dp, PureWhite.copy(alpha = 0.45f)),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .clickable { onCopyCoordinates(coordAscii) }
                    .testTag("map_crosshair_coords_badge"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = coordAscii,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = PureWhite,
                        maxLines = 1,
                    )
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = "স্থানাঙ্ক কপি করুন",
                        tint = Color(0xFF8CCBFF),
                        modifier = Modifier.size(11.dp),
                    )
                }
            }
        }
    }
}
