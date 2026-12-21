package com.example.ui.mapnoksha

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.toBengaliDigits
import com.example.ui.theme.BodyInk
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SegmentedTrackBg
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Compact floating fine-adjustment panel for shifting (with continuous press-and-hold repeat),
 * rotating, scaling, undoing, and locking a geo-referenced Mouza layer.
 */
@Composable
fun OverlayAdjustPanel(
    adjustment: OverlayAdjustment,
    isLocked: Boolean,
    canUndo: Boolean,
    onNudge: (screenRightMeters: Double, screenUpMeters: Double) -> Unit,
    onCycleStep: () -> Unit,
    onRotateDelta: (Float) -> Unit,
    onRotateSet: (Float) -> Unit,
    onScaleDelta: (Float) -> Unit,
    onScaleSet: (Float) -> Unit,
    onCaptureUndo: () -> Unit = {},
    onUndo: () -> Unit,
    onToggleLock: () -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
    containerWidthPx: Int = 0,
    containerHeightPx: Int = 0,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    var rotUndoCaptured by remember { mutableStateOf(false) }
    var scaleUndoCaptured by remember { mutableStateOf(false) }
    var cardOffsetX by remember { mutableFloatStateOf(0f) }
    var cardOffsetY by remember { mutableFloatStateOf(0f) }
    var cardSizePx by remember { mutableStateOf(IntSize.Zero) }
    var isDraggingCard by remember { mutableStateOf(false) }

    fun clampX(rawX: Float): Float {
        if (containerWidthPx <= 0 || cardSizePx.width <= 0) return rawX
        val maxX = ((containerWidthPx - cardSizePx.width) / 2f).coerceAtLeast(0f)
        return rawX.coerceIn(-maxX, maxX)
    }

    fun clampY(rawY: Float): Float {
        if (containerHeightPx <= 0 || cardSizePx.height <= 0) return rawY
        val minY = -(containerHeightPx - cardSizePx.height).toFloat().coerceAtLeast(0f)
        return rawY.coerceIn(minY, 0f)
    }

    LaunchedEffect(containerWidthPx, containerHeightPx, cardSizePx) {
        cardOffsetX = clampX(cardOffsetX)
        cardOffsetY = clampY(cardOffsetY)
    }

    val dragModifier = Modifier
        .pointerInput(Unit) {
            detectTapGestures(
                onDoubleTap = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    cardOffsetX = 0f
                    cardOffsetY = 0f
                },
            )
        }
        .pointerInput(containerWidthPx, containerHeightPx, cardSizePx) {
            detectDragGestures(
                onDragStart = {
                    isDraggingCard = true
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                },
                onDragEnd = { isDraggingCard = false },
                onDragCancel = { isDraggingCard = false },
                onDrag = { change, dragAmount ->
                    change.consume()
                    cardOffsetX = clampX(cardOffsetX + dragAmount.x)
                    cardOffsetY = clampY(cardOffsetY + dragAmount.y)
                },
            )
        }

    val step = adjustment.nudgeStepMeters.toDouble()
    val rotText = formatSignedAngleBn(adjustment.rotationDeg)
    val scalePct = (adjustment.scaleFactor * 100f).roundToInt()

    Surface(
        color = PureWhite.copy(alpha = if (isDraggingCard) 0.90f else 0.96f),
        shape = RoundedCornerShape(20.dp),
        shadowElevation = if (isDraggingCard) 16.dp else 10.dp,
        border = BorderStroke(
            width = if (isDraggingCard) 1.6.dp else 1.dp,
            color = when {
                isDraggingCard -> SurveyNavy.copy(alpha = 0.7f)
                isLocked -> Color(0xFFF59E0B)
                else -> SubtleBorder
            },
        ),
        modifier = modifier
            .offset { IntOffset(cardOffsetX.roundToInt(), cardOffsetY.roundToInt()) }
            .onSizeChanged { cardSizePx = it }
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("overlay_adjust_panel"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // Tactile top drag grip — drag anywhere freely, double-tap to snap back to bottom-center
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp)
                    .height(18.dp)
                    .then(dragModifier)
                    .testTag("adjust_drag_handle"),
            ) {
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (isDraggingCard) SurveyNavy else MutedText.copy(alpha = 0.42f)),
                )
            }

            // Header row: draggable title area + offset badge + lock + undo + reset + close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .then(dragModifier),
                ) {
                    Icon(
                        imageVector = Icons.Filled.OpenWith,
                        contentDescription = "কার্ড টেনে সরান",
                        tint = SurveyNavy,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "এডজাস্ট",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        ),
                        color = SurveyNavy,
                    )
                    Surface(
                        color = InfoBannerBg,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, InfoBannerBorder),
                    ) {
                        Text(
                            text = "↔${formatSignedMetersBn(adjustment.offsetEastMeters)} ↕${formatSignedMetersBn(adjustment.offsetNorthMeters)}মি.",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = SurveyNavy,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleLock()
                    },
                    modifier = Modifier.testTag("adjust_lock_button"),
                ) {
                    Icon(
                        imageVector = if (isLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                        contentDescription = if (isLocked) "আনলক করুন" else "লক করুন",
                        tint = if (isLocked) Color(0xFFD97706) else MutedText,
                        modifier = Modifier.size(19.dp),
                    )
                }
                IconButton(
                    onClick = onUndo,
                    enabled = canUndo && !isLocked,
                    modifier = Modifier.testTag("adjust_undo_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Undo,
                        contentDescription = "Undo",
                        tint = if (canUndo && !isLocked) SurveyNavy else MutedText.copy(alpha = 0.35f),
                        modifier = Modifier.size(19.dp),
                    )
                }
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onReset()
                    },
                    enabled = !adjustment.isIdentity && !isLocked,
                    modifier = Modifier.testTag("adjust_reset_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "রিসেট",
                        tint = if (!adjustment.isIdentity && !isLocked) Color(0xFFBE123C) else MutedText.copy(alpha = 0.35f),
                        modifier = Modifier.size(19.dp),
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("adjust_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "বন্ধ করুন",
                        tint = MutedText,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            if (isLocked) {
                Surface(
                    color = Color(0xFFFFFBEB),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 8.dp),
                ) {
                    Text(
                        text = "লেয়ারটি লক করা আছে — সরাতে বা ঘোরাতে উপরের তালা আইকনে চাপ দিন",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Color(0xFF92400E),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            // Main Split Controls: Hold-to-Nudge D-pad (left) | Rotation & Scale sliders (right)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp)
                    .alpha(if (isLocked) 0.45f else 1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .background(SoftCanvasTint, RoundedCornerShape(18.dp))
                        .padding(2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        DpadHoldButton(
                            icon = Icons.Filled.KeyboardArrowUp,
                            contentDescription = "নকশা উপরে সরান",
                            testTag = "adjust_move_up",
                            enabled = !isLocked,
                            onStep = { onNudge(0.0, step) },
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            DpadHoldButton(
                                icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = "নকশা বামে সরান",
                                testTag = "adjust_move_left",
                                enabled = !isLocked,
                                onStep = { onNudge(-step, 0.0) },
                            )
                            Surface(
                                color = SurveyNavy,
                                shape = CircleShape,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onCycleStep()
                                    }
                                    .testTag("adjust_step_button"),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(38.dp),
                                ) {
                                    Text(
                                        text = "${formatStepBn(adjustment.nudgeStepMeters)}মি.",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = PureWhite,
                                        maxLines = 1,
                                    )
                                }
                            }
                            DpadHoldButton(
                                icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "নকশা ডানে সরান",
                                testTag = "adjust_move_right",
                                enabled = !isLocked,
                                onStep = { onNudge(step, 0.0) },
                            )
                        }
                        DpadHoldButton(
                            icon = Icons.Filled.KeyboardArrowDown,
                            contentDescription = "নকশা নিচে সরান",
                            testTag = "adjust_move_down",
                            enabled = !isLocked,
                            onStep = { onNudge(0.0, -step) },
                        )
                    }
                }

                // Right column: Rotation & Scale sliders with ± fine step buttons
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "ঘোরান (রোটেশন)",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                            ),
                            color = BodyInk,
                        )
                        Text(
                            text = rotText,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                            ),
                            color = if (abs(adjustment.rotationDeg) >= 0.1f) MapGreen else SurveyNavy,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FineStepButton(
                            icon = Icons.AutoMirrored.Filled.RotateLeft,
                            contentDescription = "বামে ০.৫ ডিগ্রি ঘোরান",
                            testTag = "adjust_rotate_ccw",
                            enabled = !isLocked,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onRotateDelta(-0.5f)
                            },
                        )
                        Slider(
                            value = adjustment.rotationDeg.coerceIn(-45f, 45f),
                            onValueChange = {
                                if (!rotUndoCaptured) {
                                    rotUndoCaptured = true
                                    onCaptureUndo()
                                }
                                onRotateSet(it)
                            },
                            onValueChangeFinished = { rotUndoCaptured = false },
                            enabled = !isLocked,
                            valueRange = -45f..45f,
                            colors = SliderDefaults.colors(
                                thumbColor = SurveyNavy,
                                activeTrackColor = SurveyNavy,
                                inactiveTrackColor = SegmentedTrackBg,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(28.dp)
                                .testTag("adjust_rotate_slider"),
                        )
                        FineStepButton(
                            icon = Icons.AutoMirrored.Filled.RotateRight,
                            contentDescription = "ডানে ০.৫ ডিগ্রি ঘোরান",
                            testTag = "adjust_rotate_cw",
                            enabled = !isLocked,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onRotateDelta(0.5f)
                            },
                        )
                    }

                    Spacer(Modifier.height(1.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "আকার (ছোট/বড়)",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                            ),
                            color = BodyInk,
                        )
                        Text(
                            text = "${toBengaliDigits(scalePct)}%",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                            ),
                            color = if (scalePct != 100) MapGreen else SurveyNavy,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FineStepButton(
                            icon = Icons.Filled.Remove,
                            contentDescription = "নকশা ১% ছোট করুন",
                            testTag = "adjust_scale_down",
                            enabled = !isLocked,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onScaleDelta(-0.01f)
                            },
                        )
                        Slider(
                            value = adjustment.scaleFactor.coerceIn(0.75f, 1.30f),
                            onValueChange = {
                                if (!scaleUndoCaptured) {
                                    scaleUndoCaptured = true
                                    onCaptureUndo()
                                }
                                onScaleSet(it)
                            },
                            onValueChangeFinished = { scaleUndoCaptured = false },
                            enabled = !isLocked,
                            valueRange = 0.75f..1.30f,
                            colors = SliderDefaults.colors(
                                thumbColor = MapGreen,
                                activeTrackColor = MapGreen,
                                inactiveTrackColor = SegmentedTrackBg,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(28.dp)
                                .testTag("adjust_scale_slider"),
                        )
                        FineStepButton(
                            icon = Icons.Filled.Add,
                            contentDescription = "নকশা ১% বড় করুন",
                            testTag = "adjust_scale_up",
                            enabled = !isLocked,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onScaleDelta(0.01f)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DpadHoldButton(
    icon: ImageVector,
    contentDescription: String,
    testTag: String,
    enabled: Boolean,
    onStep: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val currentOnStep by rememberUpdatedState(onStep)
    val currentEnabled by rememberUpdatedState(enabled)

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .pointerInput(testTag) {
                detectTapGestures(
                    onPress = {
                        if (!currentEnabled) return@detectTapGestures
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentOnStep()
                        val holdJob = scope.launch {
                            delay(320L)
                            while (currentEnabled) {
                                currentOnStep()
                                delay(105L)
                            }
                        }
                        try {
                            tryAwaitRelease()
                        } finally {
                            holdJob.cancel()
                        }
                    },
                )
            }
            .testTag(testTag),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .background(PureWhite, CircleShape),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = SurveyNavy,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun FineStepButton(
    icon: ImageVector,
    contentDescription: String,
    testTag: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.testTag(testTag),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(30.dp)
                .background(SoftCanvasTint, CircleShape),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = SurveyNavy,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun formatStepBn(step: Float): String {
    return if (abs(step - step.roundToInt()) < 0.05f) {
        toBengaliDigits(step.roundToInt())
    } else {
        toBengaliDigits(String.format(Locale.US, "%.1f", step))
    }
}

private fun formatSignedAngleBn(deg: Float): String {
    val clean = if (abs(deg) < 0.05f) 0f else deg
    val sign = if (clean > 0f) "+" else ""
    return "$sign${toBengaliDigits(String.format(Locale.US, "%.1f", clean))}°"
}

private fun formatSignedMetersBn(meters: Double): String {
    val rounded = meters.roundToInt()
    val sign = if (rounded > 0) "+" else ""
    return "$sign${toBengaliDigits(rounded)}"
}
