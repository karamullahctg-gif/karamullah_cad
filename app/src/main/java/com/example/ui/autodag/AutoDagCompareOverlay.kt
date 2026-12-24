package com.example.ui.autodag

import android.graphics.RectF
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.toBengaliDigits
import com.example.ui.theme.PureWhite
import kotlin.math.roundToInt

/**
 * Animated overlapping-tile scanning overlay shown over the map while
 * [AutoDagAdaptiveTileScanner] scans the sheet tile-by-tile.
 * Displays a real-time 0% -> 100% Linear Progress Card with stage label,
 * tile counter, large percentage, and Cancel button.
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
    stageLabelBn: String,
    onCancelScan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clampedProgress = progress.coerceIn(0f, 1f)
    val pct = (clampedProgress * 100f).roundToInt().coerceIn(0, 100)
    val gold = Color(0xFFFACC15)

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(color = Color.Black.copy(alpha = 0.28f))

            if (tileRectNorm != null && imageW > 4f && imageH > 4f) {
                val tx = imageLeft + tileRectNorm.left * imageW
                val ty = imageTop + tileRectNorm.top * imageH
                val tw = ((tileRectNorm.right - tileRectNorm.left) * imageW).coerceAtLeast(8f)
                val th = ((tileRectNorm.bottom - tileRectNorm.top) * imageH).coerceAtLeast(8f)

                drawRect(
                    color = gold.copy(alpha = 0.08f),
                    topLeft = Offset(imageLeft, imageTop),
                    size = Size(imageW, (ty - imageTop + th).coerceIn(0f, imageH)),
                )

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
            color = Color(0xFF0F172A).copy(alpha = 0.96f),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.2.dp, gold.copy(alpha = 0.7f)),
            shadowElevation = 8.dp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp, start = 16.dp, end = 16.dp)
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .testTag("autodag_tile_scan_card"),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        color = gold.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.GridOn,
                                contentDescription = null,
                                tint = gold,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "স্মার্ট টাইল স্ক্যান চলছে",
                            color = PureWhite,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (totalTiles > 0) {
                                "$stageLabelBn • ভাগ ${toBengaliDigits(completedTiles)}/${toBengaliDigits(totalTiles)}"
                            } else {
                                stageLabelBn
                            },
                            color = PureWhite.copy(alpha = 0.76f),
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = "${toBengaliDigits(pct)}%",
                        color = gold,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }

                LinearProgressIndicator(
                    progress = { clampedProgress },
                    color = gold,
                    trackColor = PureWhite.copy(alpha = 0.18f),
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(50)),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "অসম আলো ও ফিকে আইল স্বয়ংক্রিয়ভাবে স্পষ্ট করা হচ্ছে",
                        color = PureWhite.copy(alpha = 0.65f),
                        fontSize = 10.5.sp,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Surface(
                        color = Color(0xFFEF4444).copy(alpha = 0.18f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.65f)),
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onCancelScan)
                            .testTag("autodag_cancel_scan_btn"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "স্ক্যান বাতিল করুন",
                                tint = Color(0xFFFCA5A5),
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "বাতিল",
                                color = Color(0xFFFEE2E2),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}
