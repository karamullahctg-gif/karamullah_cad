package com.example.ui.digitize

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.toBengaliDigits
import com.example.ui.theme.MapGreen
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SurveyNavy
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class RoiHandle { NONE, TL, TR, BL, BR, L, R, T, B, MOVE }

/**
 * Interactive full-sheet crop (ROI) selector exclusively for Map Digitize.
 * Lets the user frame strictly the plot area before scanning so 100% of the working
 * resolution budget goes into thin interior Mouza boundaries (zero legend / certificate box).
 */
@Composable
internal fun MapDigitizeRoiOverlay(
    bitmap: Bitmap,
    sourceRef: DigitizeSourceRef?,
    initialRoi: RectF?,
    hasExistingPlots: Boolean,
    onScanRoi: (RectF) -> Unit,
    onScanFullSheet: () -> Unit,
    onCancel: () -> Unit,
) {
    val imgBmp = remember(bitmap) { bitmap.takeIf { !it.isRecycled }?.asImageBitmap() } ?: return
    val density = LocalDensity.current

    val nativeBounds by produceState<Pair<Int, Int>?>(
        initialValue = null,
        key1 = sourceRef?.cachedSourcePath,
        key2 = sourceRef?.pdfPageIndex,
    ) {
        value = withContext(Dispatchers.IO) {
            MapDigitizeRegionDecoder.readNativeBounds(sourceRef)
        }
    }
    val resolvedBounds = nativeBounds
    val hasTrueHdSource = resolvedBounds != null &&
        (resolvedBounds.first > bitmap.width * 1.1f || resolvedBounds.second > bitmap.height * 1.1f)

    var roiL by remember(bitmap, initialRoi) { mutableFloatStateOf((initialRoi?.left ?: 0.04f).coerceIn(0f, 0.88f)) }
    var roiT by remember(bitmap, initialRoi) { mutableFloatStateOf((initialRoi?.top ?: 0.04f).coerceIn(0f, 0.88f)) }
    var roiR by remember(bitmap, initialRoi) { mutableFloatStateOf((initialRoi?.right ?: 0.96f).coerceIn(roiL + 0.08f, 1f)) }
    var roiB by remember(bitmap, initialRoi) { mutableFloatStateOf((initialRoi?.bottom ?: 0.96f).coerceIn(roiT + 0.08f, 1f)) }

    val roiW = (roiR - roiL).coerceAtLeast(0.08f)
    val roiH = (roiB - roiT).coerceAtLeast(0.08f)
    val zoomBoost = if (hasTrueHdSource && resolvedBounds != null) {
        val rawBoost = (1f / max(roiW, roiH)).coerceIn(1f, 6f)
        val hdCap = (max(resolvedBounds.first, resolvedBounds.second).toFloat() / max(bitmap.width, bitmap.height).coerceAtLeast(1)).coerceIn(1f, 6f)
        min(rawBoost, hdCap)
    } else {
        1f
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A1626))
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Top guidance strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "নকশার প্লট অংশটুকু বাছাই করুন",
                    color = PureWhite,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                )
                val boostLabel = if (hasTrueHdSource && zoomBoost >= 1.25f) {
                    val fmt = toBengaliDigits(String.format(Locale.US, "%.1f", zoomBoost))
                    "মূল ফাইল থেকে প্রায় ${fmt}x স্পষ্ট HD স্ক্যান!"
                } else {
                    "বাইরের লেখা/সনদ বক্স বাদ দিন • আইলের বাইরে সামান্য ফাঁকা রাখুন"
                }
                Text(
                    text = boostLabel,
                    color = if (hasTrueHdSource && zoomBoost >= 1.25f) Color(0xFF6EE7B7) else PureWhite.copy(alpha = 0.82f),
                    fontSize = 11.5.sp,
                )
                if (hasTrueHdSource && zoomBoost >= 1.25f) {
                    Text(
                        text = "টিপস: আইলের বাইরে সামান্য ফাঁকা রাখলে প্রান্তের প্লট কাটবে না",
                        color = PureWhite.copy(alpha = 0.72f),
                        fontSize = 10.5.sp,
                    )
                }
            }
            if (hasExistingPlots) {
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("digitize_roi_cancel"),
                ) {
                    Text("বাতিল", color = PureWhite.copy(alpha = 0.85f), fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Interactive full-sheet crop canvas
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            val viewW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val viewH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
            val fitScale = min(viewW / bitmap.width.toFloat(), viewH / bitmap.height.toFloat()).coerceAtLeast(0.01f)
            val drawW = bitmap.width * fitScale
            val drawH = bitmap.height * fitScale
            val drawX = (viewW - drawW) * 0.5f
            val drawY = (viewH - drawH) * 0.5f
            val handleHitPx = with(density) { 30.dp.toPx() }
            val cornerLenPx = with(density) { 20.dp.toPx() }

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(drawX, drawY, drawW, drawH) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val rx0 = drawX + roiL * drawW
                            val ry0 = drawY + roiT * drawH
                            val rx1 = drawX + roiR * drawW
                            val ry1 = drawY + roiB * drawH
                            val p = down.position

                            val handle = when {
                                hypot(p.x - rx0, p.y - ry0) <= handleHitPx -> RoiHandle.TL
                                hypot(p.x - rx1, p.y - ry0) <= handleHitPx -> RoiHandle.TR
                                hypot(p.x - rx0, p.y - ry1) <= handleHitPx -> RoiHandle.BL
                                hypot(p.x - rx1, p.y - ry1) <= handleHitPx -> RoiHandle.BR
                                kotlin.math.abs(p.x - rx0) <= handleHitPx * 0.7f && p.y in ry0..ry1 -> RoiHandle.L
                                kotlin.math.abs(p.x - rx1) <= handleHitPx * 0.7f && p.y in ry0..ry1 -> RoiHandle.R
                                kotlin.math.abs(p.y - ry0) <= handleHitPx * 0.7f && p.x in rx0..rx1 -> RoiHandle.T
                                kotlin.math.abs(p.y - ry1) <= handleHitPx * 0.7f && p.x in rx0..rx1 -> RoiHandle.B
                                p.x in rx0..rx1 && p.y in ry0..ry1 -> RoiHandle.MOVE
                                else -> RoiHandle.NONE
                            }
                            if (handle == RoiHandle.NONE) return@awaitEachGesture

                            var lastPos = p
                            val minSize = 0.08f
                            while (true) {
                                val event = awaitPointerEvent()
                                val ch = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!ch.pressed) break
                                val dxN = (ch.position.x - lastPos.x) / drawW.coerceAtLeast(1f)
                                val dyN = (ch.position.y - lastPos.y) / drawH.coerceAtLeast(1f)
                                lastPos = ch.position
                                ch.consume()

                                when (handle) {
                                    RoiHandle.TL -> {
                                        roiL = (roiL + dxN).coerceIn(0f, roiR - minSize)
                                        roiT = (roiT + dyN).coerceIn(0f, roiB - minSize)
                                    }
                                    RoiHandle.TR -> {
                                        roiR = (roiR + dxN).coerceIn(roiL + minSize, 1f)
                                        roiT = (roiT + dyN).coerceIn(0f, roiB - minSize)
                                    }
                                    RoiHandle.BL -> {
                                        roiL = (roiL + dxN).coerceIn(0f, roiR - minSize)
                                        roiB = (roiB + dyN).coerceIn(roiT + minSize, 1f)
                                    }
                                    RoiHandle.BR -> {
                                        roiR = (roiR + dxN).coerceIn(roiL + minSize, 1f)
                                        roiB = (roiB + dyN).coerceIn(roiT + minSize, 1f)
                                    }
                                    RoiHandle.L -> roiL = (roiL + dxN).coerceIn(0f, roiR - minSize)
                                    RoiHandle.R -> roiR = (roiR + dxN).coerceIn(roiL + minSize, 1f)
                                    RoiHandle.T -> roiT = (roiT + dyN).coerceIn(0f, roiB - minSize)
                                    RoiHandle.B -> roiB = (roiB + dyN).coerceIn(roiT + minSize, 1f)
                                    RoiHandle.MOVE -> {
                                        val w = roiR - roiL
                                        val h = roiB - roiT
                                        val nl = (roiL + dxN).coerceIn(0f, 1f - w)
                                        val nt = (roiT + dyN).coerceIn(0f, 1f - h)
                                        roiL = nl
                                        roiT = nt
                                        roiR = nl + w
                                        roiB = nt + h
                                    }
                                    RoiHandle.NONE -> Unit
                                }
                            }
                        }
                    },
            ) {
                // Draw full source sheet crisp
                drawImage(
                    image = imgBmp,
                    dstOffset = IntOffset(drawX.roundToInt(), drawY.roundToInt()),
                    dstSize = IntSize(drawW.roundToInt().coerceAtLeast(1), drawH.roundToInt().coerceAtLeast(1)),
                    filterQuality = FilterQuality.Medium,
                )

                val rx0 = drawX + roiL * drawW
                val ry0 = drawY + roiT * drawH
                val rx1 = drawX + roiR * drawW
                val ry1 = drawY + roiB * drawH
                val boxRect = Rect(rx0, ry0, rx1, ry1)

                // Dim outside selected ROI
                clipRect(rx0, ry0, rx1, ry1, clipOp = ClipOp.Difference) {
                    drawRect(
                        color = Color(0xAA07111F),
                        topLeft = Offset(drawX, drawY),
                        size = Size(drawW, drawH),
                    )
                }

                // Rule-of-thirds interior guide lines
                val thirdW = boxRect.width / 3f
                val thirdH = boxRect.height / 3f
                val guideColor = PureWhite.copy(alpha = 0.28f)
                for (k in 1..2) {
                    drawLine(guideColor, Offset(rx0 + thirdW * k, ry0), Offset(rx0 + thirdW * k, ry1), strokeWidth = 1f)
                    drawLine(guideColor, Offset(rx0, ry0 + thirdH * k), Offset(rx1, ry0 + thirdH * k), strokeWidth = 1f)
                }

                // Emerald crop frame
                drawRect(
                    color = MapGreen,
                    topLeft = Offset(rx0, ry0),
                    size = Size(boxRect.width, boxRect.height),
                    style = Stroke(width = 3f),
                )

                // Crisp L-shaped white/emerald corner brackets
                val bracketStroke = 7f
                val cColor = Color(0xFF34D399)
                // TL
                drawLine(cColor, Offset(rx0, ry0), Offset(rx0 + cornerLenPx, ry0), bracketStroke, cap = StrokeCap.Round)
                drawLine(cColor, Offset(rx0, ry0), Offset(rx0, ry0 + cornerLenPx), bracketStroke, cap = StrokeCap.Round)
                // TR
                drawLine(cColor, Offset(rx1, ry0), Offset(rx1 - cornerLenPx, ry0), bracketStroke, cap = StrokeCap.Round)
                drawLine(cColor, Offset(rx1, ry0), Offset(rx1, ry0 + cornerLenPx), bracketStroke, cap = StrokeCap.Round)
                // BL
                drawLine(cColor, Offset(rx0, ry1), Offset(rx0 + cornerLenPx, ry1), bracketStroke, cap = StrokeCap.Round)
                drawLine(cColor, Offset(rx0, ry1), Offset(rx0, ry1 - cornerLenPx), bracketStroke, cap = StrokeCap.Round)
                // BR
                drawLine(cColor, Offset(rx1, ry1), Offset(rx1 - cornerLenPx, ry1), bracketStroke, cap = StrokeCap.Round)
                drawLine(cColor, Offset(rx1, ry1), Offset(rx1, ry1 - cornerLenPx), bracketStroke, cap = StrokeCap.Round)

                // White handle dots on corners for effortless dragging
                listOf(Offset(rx0, ry0), Offset(rx1, ry0), Offset(rx0, ry1), Offset(rx1, ry1)).forEach { c ->
                    drawCircle(PureWhite, radius = 9f, center = c)
                    drawCircle(MapGreen, radius = 5.5f, center = c)
                }
            }
        }

        // Bottom actions bar
        Surface(
            color = SurveyNavy,
            border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.14f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        color = PureWhite.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                roiL = 0.04f; roiT = 0.04f; roiR = 0.96f; roiB = 0.96f
                            }
                            .testTag("digitize_roi_reset"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "রিসেট", tint = PureWhite, modifier = Modifier.size(16.dp))
                            Text("রিসেট", color = PureWhite, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    OutlinedButton(
                        onClick = onScanFullSheet,
                        border = BorderStroke(1.2.dp, PureWhite.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PureWhite),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("digitize_roi_scan_full"),
                    ) {
                        Icon(Icons.Filled.CropFree, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("পুরো পাতা", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }

                    Button(
                        onClick = { onScanRoi(RectF(roiL, roiT, roiR, roiB)) },
                        colors = ButtonDefaults.buttonColors(containerColor = MapGreen, contentColor = PureWhite),
                        modifier = Modifier
                            .weight(1.35f)
                            .height(48.dp)
                            .testTag("digitize_roi_scan_crop"),
                    ) {
                        Icon(Icons.Filled.Crop, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("এই অংশ স্ক্যান", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}
