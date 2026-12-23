package com.example.ui.autodag

import android.graphics.RectF
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.toBengaliDigits
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SurveyNavy
import kotlin.math.roundToInt

/**
 * Animated overlapping-tile scanning overlay shown over the map while
 * [AutoDagTileScanEngine] scans the sheet tile-by-tile.
 */
@Composable
internal fun AutoDagTileScanOverlay(
    tileRectNorm: RectF?,
    imageLeft: Float,
    imageTop: Float,
    imageW: Float,
    imageH: Float,
    progress: Float,
    completedTiles: Int,
    totalTiles: Int,
    modifier: Modifier = Modifier,
) {
    val pct = (progress * 100f).roundToInt().coerceIn(0, 100)
    val gold = Color(0xFFFACC15)

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Subtle dim over the sheet while scanning
            drawRect(color = Color.Black.copy(alpha = 0.28f))

            if (tileRectNorm != null && imageW > 4f && imageH > 4f) {
                val tx = imageLeft + tileRectNorm.left * imageW
                val ty = imageTop + tileRectNorm.top * imageH
                val tw = ((tileRectNorm.right - tileRectNorm.left) * imageW).coerceAtLeast(8f)
                val th = ((tileRectNorm.bottom - tileRectNorm.top) * imageH).coerceAtLeast(8f)

                // Completed sweep highlight (soft translucent amber)
                drawRect(
                    color = gold.copy(alpha = 0.08f),
                    topLeft = Offset(imageLeft, imageTop),
                    size = Size(imageW, (ty - imageTop + th).coerceIn(0f, imageH)),
                )

                // Active tile rectangle with glowing yellow frame
                drawRoundRect(
                    color = gold.copy(alpha = 0.16f),
                    topLeft = Offset(tx, ty),
                    size = Size(tw, th),
                    cornerRadius = CornerRadius(4f, 4f),
                )
                drawRoundRect(
                    color = gold,
                    topLeft = Offset(tx, ty),
                    size = Size(tw, th),
                    cornerRadius = CornerRadius(4f, 4f),
                    style = Stroke(width = 3.dp.toPx()),
                )

                // Subtle dashed inner overlap guide
                val inset = minOf(tw, th) * 0.1f
                drawRect(
                    color = PureWhite.copy(alpha = 0.72f),
                    topLeft = Offset(tx + inset, ty + inset),
                    size = Size((tw - inset * 2f).coerceAtLeast(2f), (th - inset * 2f).coerceAtLeast(2f)),
                    style = Stroke(
                        width = 1.2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
                    ),
                )
            }
        }

        Surface(
            color = Color(0xFF0F172A).copy(alpha = 0.94f),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.2.dp, gold.copy(alpha = 0.65f)),
            shadowElevation = 6.dp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 26.dp, start = 16.dp, end = 16.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    color = gold,
                    trackColor = PureWhite.copy(alpha = 0.22f),
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = "ওভারল্যাপিং টাইল স্ক্যান... ${toBengaliDigits(pct)}% (${toBengaliDigits(completedTiles)}/${toBengaliDigits(totalTiles)})",
                    color = PureWhite,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/**
 * Draggable vertical Before/After divider handle + side labels comparing the raw original
 * scanned Mouza sheet (left) against the cleaned/HD/vectorized digital map (right).
 */
@Composable
internal fun AutoDagCompareDividerOverlay(
    splitFraction: Float,
    onSplitChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val gold = Color(0xFFFACC15)
    val latestSplit by rememberUpdatedState(splitFraction)
    val latestOnSplitChange by rememberUpdatedState(onSplitChange)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val totalW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val clamped = latestSplit.coerceIn(0.08f, 0.92f)
        val splitX = totalW * clamped
        val handleSizePx = with(density) { 48.dp.toPx() }

        // Crisp vertical divider line
        Box(
            modifier = Modifier
                .offset { IntOffset((splitX - 1.5f).roundToInt(), 0) }
                .fillMaxHeight()
                .width(3.dp)
                .background(gold),
        )

        // Side labels positioned cleanly at top corners away from bottom zoom/HD pill
        Surface(
            color = SurveyNavy.copy(alpha = 0.86f),
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 10.dp, top = 10.dp),
        ) {
            Text(
                text = "মূল স্ক্যান",
                color = PureWhite,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Surface(
            color = SurveyNavy.copy(alpha = 0.86f),
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 10.dp, top = 10.dp),
        ) {
            Text(
                text = "ডিজিটাল নকশা",
                color = gold,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }

        // Accessible 48dp circular drag handle
        Surface(
            color = gold,
            shape = CircleShape,
            shadowElevation = 6.dp,
            border = BorderStroke(2.dp, SurveyNavy),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset((splitX - handleSizePx * 0.5f).roundToInt(), 0) }
                .size(48.dp)
                .testTag("autodag_compare_handle")
                .pointerInput(totalW) {
                    detectHorizontalDragGestures { change, dragAmount ->
                        change.consume()
                        latestOnSplitChange((latestSplit + dragAmount / totalW).coerceIn(0.08f, 0.92f))
                    }
                },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.CompareArrows,
                    contentDescription = "আগে-পরে স্লাইডার সরান",
                    tint = SurveyNavy,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}
