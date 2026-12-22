package com.example.ui.planning

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapRed
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun NorthCompassChip(angleDeg: Float, onClick: () -> Unit) {
    Surface(
        color = PureWhite.copy(alpha = 0.96f),
        shape = CircleShape,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = Modifier.minimumInteractiveComponentSize().size(44.dp).clip(CircleShape).clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(34.dp)) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension / 2f - 3f
                val rad = Math.toRadians((angleDeg - 90f).toDouble())
                val tip = Offset(c.x + (cos(rad) * r).toFloat(), c.y + (sin(rad) * r).toFloat())
                val tail = Offset(c.x - (cos(rad) * (r * 0.7f)).toFloat(), c.y - (sin(rad) * (r * 0.7f)).toFloat())
                drawLine(Color(0xFF94A3B8), c, tail, strokeWidth = 3f, cap = StrokeCap.Round)
                drawLine(Color(0xFFDC2626), c, tip, strokeWidth = 4f, cap = StrokeCap.Round)
                drawCircle(Color(0xFF0A2447), radius = 3.2f, center = c)
            }
            Text(
                text = "উ",
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFDC2626),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 1.dp),
            )
        }
    }
}

@Composable
internal fun GroundScaleBarBadge(scalePxPerFoot: Float, unit: PlanningUnit, modifier: Modifier = Modifier) {
    val feetChoices = listOf(2.0, 5.0, 10.0, 20.0, 50.0, 100.0)
    val chosenFeet = feetChoices.firstOrNull { it * scalePxPerFoot >= 56f } ?: 10.0
    val barWidthDp = with(LocalDensity.current) { (chosenFeet * scalePxPerFoot).toFloat().coerceIn(36f, 120f).toDp() }
    Surface(
        color = PureWhite.copy(alpha = 0.88f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(unit.format(chosenFeet), fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = SurveyNavy)
            Box(modifier = Modifier.width(barWidthDp).height(4.dp).background(SurveyNavy, RoundedCornerShape(2.dp)))
        }
    }
}

@Composable
internal fun SubToolbarPill(label: String, icon: ImageVector?, bg: Color, fg: Color, border: Color, onClick: () -> Unit) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, border),
        modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (icon != null) Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
            Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 11.8.sp), color = fg, maxLines = 1)
        }
    }
}

@Composable
internal fun RoundCanvasBtn(icon: ImageVector, cd: String, onClick: () -> Unit) {
    Surface(
        color = PureWhite,
        shape = CircleShape,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = Modifier.minimumInteractiveComponentSize().clip(CircleShape).clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) {
            Icon(icon, contentDescription = cd, tint = SurveyNavy, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
internal fun BottomToolTile(label: String, icon: ImageVector, tint: Color, bg: Color, onClick: () -> Unit) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.25f)),
        modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
            Text(label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.8.sp), color = if (bg == MapGreen || bg == MapRed) PureWhite else SurveyNavy, maxLines = 1)
        }
    }
}

@Composable
internal fun DarkModeStatusBar(
    icon: ImageVector,
    iconBg: Color,
    title: String,
    subtitle: String,
    onUndo: () -> Unit,
    secondaryLabel: String?,
    onSecondary: () -> Unit,
    primaryLabel: String,
    primaryColor: Color,
    onPrimary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(color = SurveyNavy, shape = RoundedCornerShape(20.dp), shadowElevation = 8.dp, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(color = iconBg, shape = CircleShape, modifier = Modifier.size(36.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, tint = PureWhite, modifier = Modifier.size(18.dp)) }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = PureWhite, maxLines = 1)
                Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp), color = PureWhite.copy(alpha = 0.85f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (secondaryLabel != null) {
                IconButton(onClick = onUndo) { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", tint = PureWhite, modifier = Modifier.size(19.dp)) }
                Text(
                    text = secondaryLabel,
                    color = PureWhite.copy(alpha = 0.9f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.minimumInteractiveComponentSize().clickable(onClick = onSecondary).padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
            Surface(
                color = primaryColor,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(10.dp)).clickable(onClick = onPrimary),
            ) {
                Text(primaryLabel, color = PureWhite, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            }
        }
    }
}
