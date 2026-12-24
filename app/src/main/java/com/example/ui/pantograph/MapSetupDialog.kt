package com.example.ui.pantograph

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.model.COMMON_MOUZA_SCALES
import com.example.model.MapLayer
import com.example.model.MapPlacementOption
import com.example.model.TransformMode
import com.example.model.formatMouzaScaleShort
import com.example.model.toBengaliDigits
import com.example.ui.theme.BodyInk
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenBorder
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SegmentedTrackBg
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

/**
 * Unified setup popup:
 * - For Map 1: clean scale selection only.
 * - For Map 2/3+: scale + anchor sheet selector + cross-layout 5-direction selector
 *   (Joints lock to 2pt; Overlap lets the user choose 2pt or 4pt) + auto-place / manual pins.
 */
@Composable
fun MapSetupDialog(
    targetLayer: MapLayer,
    anchorCandidates: List<MapLayer>,
    onDismiss: () -> Unit,
    onConfirmMap1Scale: (Float?) -> Unit,
    onConfirmPlacement: (
        scale: Float?,
        anchorSlot: Int,
        placement: MapPlacementOption,
        alignMode: TransformMode,
        goToManualPins: Boolean,
    ) -> Unit,
) {
    val isMap1 = targetLayer.slotNumber == 1
    var selectedScale by remember(targetLayer.slotNumber, targetLayer.scaleInchesPerMile) {
        mutableStateOf(targetLayer.scaleInchesPerMile)
    }
    var customScaleText by remember(targetLayer.slotNumber) {
        val initial = targetLayer.scaleInchesPerMile
        mutableStateOf(
            if (initial != null && COMMON_MOUZA_SCALES.none { kotlin.math.abs(it - initial) < 0.05f }) {
                if (initial % 1f == 0f) initial.toInt().toString() else initial.toString()
            } else ""
        )
    }
    var selectedAnchorSlot by remember(targetLayer.slotNumber, targetLayer.anchorSlot, anchorCandidates) {
        val valid = anchorCandidates.firstOrNull { it.slotNumber == targetLayer.anchorSlot }?.slotNumber
            ?: anchorCandidates.firstOrNull()?.slotNumber
            ?: 1
        mutableStateOf(valid)
    }
    var selectedPlacement by remember(targetLayer.slotNumber, targetLayer.placementOption) {
        mutableStateOf(targetLayer.placementOption ?: MapPlacementOption.OVERLAP)
    }
    var selectedOverlapMode by remember(targetLayer.slotNumber, targetLayer.alignMode) {
        mutableStateOf(
            if (targetLayer.alignMode == TransformMode.FOUR_POINT) TransformMode.FOUR_POINT
            else TransformMode.TWO_POINT
        )
    }

    val effectiveScale: Float? = customScaleText.trim().toFloatOrNull()?.takeIf { it > 0f } ?: selectedScale
    val effectiveMode = if (selectedPlacement == MapPlacementOption.OVERLAP) {
        selectedOverlapMode
    } else {
        TransformMode.TWO_POINT
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PureWhite,
        title = {
            Text(
                text = if (isMap1) {
                    "নকশা ১-এর স্কেল নির্বাচন করুন"
                } else {
                    "নকশা ${toBengaliDigits(targetLayer.slotNumber)} সেটআপ ও অবস্থান"
                },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = SurveyNavy,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Scale section
                Text(
                    text = "মৌজা স্কেল (প্রতি মাইল ইঞ্চি)",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                    color = BodyInk,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    COMMON_MOUZA_SCALES.forEach { preset ->
                        val active = customScaleText.isBlank() && selectedScale != null &&
                            kotlin.math.abs(selectedScale!! - preset) < 0.05f
                        ScaleChip(
                            label = formatMouzaScaleShort(preset),
                            selected = active,
                            onClick = {
                                selectedScale = preset
                                customScaleText = ""
                            },
                            testTag = "setup_scale_${preset.toInt()}",
                        )
                    }
                    ScaleChip(
                        label = "অজানা",
                        selected = customScaleText.isBlank() && selectedScale == null,
                        onClick = {
                            selectedScale = null
                            customScaleText = ""
                        },
                        testTag = "setup_scale_unknown",
                    )
                }
                OutlinedTextField(
                    value = customScaleText,
                    onValueChange = { raw ->
                        customScaleText = raw.filter { it.isDigit() || it == '.' }
                    },
                    label = { Text("অন্য স্কেল (ইঞ্চি, ঐচ্ছিক)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("setup_custom_scale_input"),
                )

                if (!isMap1) {
                    // Anchor sheet selection (for Map 3+ when multiple sheets are loaded)
                    if (anchorCandidates.size > 1) {
                        Text(
                            text = "কোন নকশার সাথে যুক্ত করবেন?",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                            color = BodyInk,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            anchorCandidates.forEach { cand ->
                                val active = cand.slotNumber == selectedAnchorSlot
                                Surface(
                                    color = if (active) SurveyNavy else SegmentedTrackBg,
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, if (active) SurveyNavy else SubtleBorder),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(50))
                                        .clickable { selectedAnchorSlot = cand.slotNumber }
                                        .testTag("setup_anchor_${cand.slotNumber}"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(cand.colorOption.composeColor)
                                        )
                                        Text(
                                            text = "নকশা ${toBengaliDigits(cand.slotNumber)}",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = if (active) PureWhite else SurveyNavy,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Cross-layout 5-direction selector
                    Text(
                        text = "নকশা ${toBengaliDigits(selectedAnchorSlot)}-এর কোন দিকে বসাবেন?",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                        color = BodyInk,
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        DirectionTile(
                            option = MapPlacementOption.TOP,
                            icon = Icons.Filled.ArrowUpward,
                            selected = selectedPlacement == MapPlacementOption.TOP,
                            onClick = { selectedPlacement = MapPlacementOption.TOP },
                            modifier = Modifier.width(120.dp),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            DirectionTile(
                                option = MapPlacementOption.LEFT,
                                icon = Icons.Filled.ArrowBack,
                                selected = selectedPlacement == MapPlacementOption.LEFT,
                                onClick = { selectedPlacement = MapPlacementOption.LEFT },
                                modifier = Modifier.weight(1f),
                            )
                            DirectionTile(
                                option = MapPlacementOption.OVERLAP,
                                icon = Icons.Filled.Layers,
                                selected = selectedPlacement == MapPlacementOption.OVERLAP,
                                onClick = { selectedPlacement = MapPlacementOption.OVERLAP },
                                modifier = Modifier.weight(1.15f),
                            )
                            DirectionTile(
                                option = MapPlacementOption.RIGHT,
                                icon = Icons.Filled.ArrowForward,
                                selected = selectedPlacement == MapPlacementOption.RIGHT,
                                onClick = { selectedPlacement = MapPlacementOption.RIGHT },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        DirectionTile(
                            option = MapPlacementOption.BOTTOM,
                            icon = Icons.Filled.ArrowDownward,
                            selected = selectedPlacement == MapPlacementOption.BOTTOM,
                            onClick = { selectedPlacement = MapPlacementOption.BOTTOM },
                            modifier = Modifier.width(120.dp),
                        )
                    }

                    // Overlap mode toggle (2pt / 4pt); Joints stay 2pt automatically
                    if (selectedPlacement == MapPlacementOption.OVERLAP) {
                        Surface(
                            color = InfoBannerBg,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, InfoBannerBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "ওভারল্যাপ পয়েন্ট সংখ্যা",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = SurveyNavy,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(TransformMode.TWO_POINT, TransformMode.FOUR_POINT).forEach { m ->
                                        val active = selectedOverlapMode == m
                                        Surface(
                                            color = if (active) SurveyNavy else PureWhite,
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, if (active) SurveyNavy else SubtleBorder),
                                            modifier = Modifier
                                                .weight(1f)
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { selectedOverlapMode = m }
                                                .testTag("setup_overlap_${m.pointCount}pt"),
                                        ) {
                                            Text(
                                                text = m.labelBn,
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                color = if (active) PureWhite else SurveyNavy,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.padding(vertical = 9.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "জয়েন্ট (সীমানা জোড়া) মোডে ২টি কমন পয়েন্ট স্বয়ংক্রিয়ভাবে ব্যবহৃত হবে।",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedText,
                        )
                    }

                    Spacer(modifier = Modifier.height(2.dp))
                    Button(
                        onClick = {
                            onConfirmPlacement(
                                effectiveScale,
                                selectedAnchorSlot,
                                selectedPlacement,
                                effectiveMode,
                                false,
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MapGreen),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("setup_auto_place_button"),
                    ) {
                        Text("বসিয়ে দিন", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            onConfirmPlacement(
                                effectiveScale,
                                selectedAnchorSlot,
                                selectedPlacement,
                                effectiveMode,
                                true,
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("setup_manual_pins_button"),
                    ) {
                        Text("সরাসরি পয়েন্ট বসাবো (${effectiveMode.labelBn})", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        },
        confirmButton = {
            if (isMap1) {
                Button(
                    onClick = { onConfirmMap1Scale(effectiveScale) },
                    colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("setup_map1_confirm_button"),
                ) {
                    Text("ঠিক আছে")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Text(if (isMap1) "পরে দেব" else "বাতিল", color = MutedText)
            }
        },
    )
}

@Composable
private fun ScaleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        color = if (selected) SurveyNavy else SegmentedTrackBg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) SurveyNavy else SubtleBorder),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = if (selected) PureWhite else SurveyNavy,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
        )
    }
}

@Composable
private fun DirectionTile(
    option: MapPlacementOption,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = if (selected) MapGreenSoftBg else SegmentedTrackBg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(if (selected) 1.6.dp else 1.dp, if (selected) MapGreenBorder else SubtleBorder),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("setup_dir_${option.name.lowercase()}"),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = option.labelBn,
                tint = if (selected) MapGreen else SurveyNavy,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = option.labelBn,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (selected) MapGreen else BodyInk,
                maxLines = 1,
            )
        }
    }
}
