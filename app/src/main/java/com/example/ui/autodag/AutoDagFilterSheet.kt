package com.example.ui.autodag

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BodyInk
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapBlueSoftBg
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AutoDagFilterSheet(
    sourceBitmap: Bitmap?,
    preset: AutoDagFilterPreset,
    brightness: Float,
    contrast: Float,
    onSelectPreset: (AutoDagFilterPreset) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onContrastChange: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val thumb = remember(sourceBitmap) {
        sourceBitmap?.let { AutoDagImageFilter.createPreviewThumbnail(it, 340) }
    }
    val basePreviewBmp = remember(thumb, preset) {
        if (thumb == null) null
        else if (preset == AutoDagFilterPreset.BLACK_WHITE) {
            AutoDagImageFilter.applyFilter(thumb, preset, preset.brightness, preset.contrast)
        } else thumb
    }
    val previewColorFilter = remember(preset, brightness, contrast) {
        if (preset == AutoDagFilterPreset.BLACK_WHITE) {
            // Apply live brightness/contrast delta cleanly over the cached binary image
            val dBright = brightness - preset.brightness
            val dContrast = (contrast / preset.contrast.coerceAtLeast(0.4f)).coerceIn(0.4f, 2.5f)
            if (kotlin.math.abs(dBright) < 0.5f && kotlin.math.abs(dContrast - 1f) < 0.02f) null
            else ColorFilter.colorMatrix(ColorMatrix(AutoDagImageFilter.buildColorMatrix(AutoDagFilterPreset.NORMAL, dBright, dContrast).array))
        } else {
            ColorFilter.colorMatrix(ColorMatrix(AutoDagImageFilter.buildColorMatrix(preset, brightness, contrast).array))
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PureWhite,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(color = MapBlueSoftBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.AutoFixHigh, contentDescription = null, tint = MapBlue, modifier = Modifier.size(21.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("নকশা ফিল্টার ও স্পষ্টতা", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = SurveyNavy)
                        Surface(color = MapGreen.copy(alpha = 0.14f), shape = RoundedCornerShape(50)) {
                            Text(
                                "লাইভ প্রিভিউ",
                                color = MapGreen,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text("হালকা বা ঝাপসা স্ক্যান দাগ গাঢ় ও স্পষ্ট করুন", fontSize = 11.5.sp, color = MutedText)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "বন্ধ করুন", tint = MutedText)
                }
            }

            if (basePreviewBmp != null && !basePreviewBmp.isRecycled) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, SubtleBorder),
                    modifier = Modifier.fillMaxWidth().height(120.dp),
                ) {
                    Image(
                        bitmap = basePreviewBmp.asImageBitmap(),
                        contentDescription = "ফিল্টার প্রিভিউ",
                        contentScale = ContentScale.Crop,
                        colorFilter = previewColorFilter,
                        modifier = Modifier.fillMaxWidth().background(SoftCanvasTint),
                    )
                }
            }

            // 2×3 Preset Grid
            val rows = remember { AutoDagFilterPreset.entries.chunked(2) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { rowItems ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowItems.forEach { item ->
                            val selected = item == preset
                            Surface(
                                color = if (selected) MapBlueSoftBg else SoftCanvasTint,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(if (selected) 1.6.dp else 1.dp, if (selected) MapBlue else SubtleBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectPreset(item) },
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            item.labelBn,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp,
                                            color = if (selected) MapBlue else BodyInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (selected) {
                                            Icon(Icons.Filled.Check, contentDescription = null, tint = MapBlue, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    Text(
                                        item.subtitleBn,
                                        fontSize = 10.5.sp,
                                        color = MutedText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Manual sliders
            Surface(
                color = SoftCanvasTint,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, SubtleBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("উজ্জ্বলতা (Brightness)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = BodyInk)
                        Text(AutoDagFormatter.formatNumber(brightness.toInt()), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SurveyNavy)
                    }
                    Slider(
                        value = brightness,
                        onValueChange = onBrightnessChange,
                        valueRange = -80f..80f,
                        colors = SliderDefaults.colors(thumbColor = MapBlue, activeTrackColor = MapBlue),
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("কন্ট্রাস্ট (Contrast)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = BodyInk)
                        Text("${AutoDagFormatter.formatPx(contrast, 2)}x", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SurveyNavy)
                    }
                    Slider(
                        value = contrast,
                        onValueChange = onContrastChange,
                        valueRange = 0.5f..2.6f,
                        colors = SliderDefaults.colors(thumbColor = MapGreen, activeTrackColor = MapGreen),
                    )
                }
            }

            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = MapGreen),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = PureWhite, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("প্রয়োগ সম্পন্ন", fontWeight = FontWeight.Bold, fontSize = 14.5.sp, color = PureWhite)
            }
        }
    }
}
