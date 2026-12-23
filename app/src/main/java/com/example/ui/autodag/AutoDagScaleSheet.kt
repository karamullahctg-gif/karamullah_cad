package com.example.ui.autodag

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BodyInk
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenBorder
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AutoDagScaleSheet(
    preset: AutoDagScalePreset,
    pxPerChain: Float,
    effectiveRfDenominator: Int,
    isAutoFromPdf: Boolean,
    calibrationDistance: Float,
    calibrationUnit: AutoDagCalibrationUnit,
    onSelectPreset: (AutoDagScalePreset) -> Unit,
    onAdjustPxPerChain: (Float) -> Unit,
    onAdjustRfDenominator: (Int) -> Unit,
    onCalibrationDistanceChange: (Float) -> Unit,
    onCalibrationUnitChange: (AutoDagCalibrationUnit) -> Unit,
    onStartScaleLine: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val amber = Color(0xFFD97706)
    val amberSoft = Color(0xFFFFF8E1)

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
                Surface(color = amberSoft, shape = RoundedCornerShape(12.dp), modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Straighten, contentDescription = null, tint = amber, modifier = Modifier.size(21.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("স্কেল ও অনুপাত ক্যালিব্রেশন", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = SurveyNavy)
                    Text("মৌজা নকশার RF স্কেল বা ১ চেইন (১০০ লিঙ্ক) সেট করুন", fontSize = 11.5.sp, color = MutedText)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "বন্ধ করুন", tint = MutedText)
                }
            }

            if (isAutoFromPdf) {
                Surface(
                    color = MapGreenSoftBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MapGreenBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MapGreen, modifier = Modifier.size(18.dp))
                        Text(
                            "PDF থেকে অটো ক্যালিব্রেটেড (সঠিক RF স্কেল পাওয়া গেছে)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MapGreen,
                        )
                    }
                }
            }

            // 4 RF Scale Radio Cards
            AutoDagScalePreset.entries.forEach { item ->
                val selected = item == preset
                Surface(
                    color = if (selected) amberSoft else SoftCanvasTint,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(if (selected) 1.6.dp else 1.dp, if (selected) amber else SubtleBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectPreset(item) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { onSelectPreset(item) },
                            colors = RadioButtonDefaults.colors(selectedColor = amber),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.labelBn, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = if (selected) Color(0xFF92400E) else BodyInk)
                            Text(
                                text = if (selected) "সক্রিয় RF: ১:${AutoDagFormatter.formatNumber(effectiveRfDenominator)} • ১ চেইন = ${AutoDagFormatter.formatPx(pxPerChain)} px"
                                else "ডিফল্ট RF: ১:${AutoDagFormatter.formatNumber(item.rfDenominator)}",
                                fontSize = 11.sp,
                                color = if (selected) Color(0xFF92400E) else MutedText,
                            )
                        }
                        if (selected) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Surface(
                                    color = PureWhite,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, amber.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onAdjustRfDenominator(effectiveRfDenominator - 10) },
                                ) {
                                    Icon(Icons.Filled.Remove, contentDescription = "RF কমান", tint = Color(0xFF92400E), modifier = Modifier.padding(6.dp).size(16.dp))
                                }
                                Text(
                                    AutoDagFormatter.formatNumber(effectiveRfDenominator),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                    color = SurveyNavy,
                                    modifier = Modifier.padding(horizontal = 3.dp),
                                )
                                Surface(
                                    color = PureWhite,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, amber.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onAdjustRfDenominator(effectiveRfDenominator + 10) },
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = "RF বাড়ান", tint = Color(0xFF92400E), modifier = Modifier.padding(6.dp).size(16.dp))
                                }
                            }
                        }
                    }
                }
            }

            // Live Pixel Conversion Readout + Stepper
            Surface(
                color = SoftCanvasTint,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, SubtleBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("১ চেইন (১০০ লিঙ্ক):", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = BodyInk)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                color = PureWhite,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, SubtleBorder),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onAdjustPxPerChain(pxPerChain - 2f) },
                            ) {
                                Icon(Icons.Filled.Remove, contentDescription = "কমান", tint = SurveyNavy, modifier = Modifier.padding(8.dp).size(18.dp))
                            }
                            Text(
                                "${AutoDagFormatter.formatPx(pxPerChain)} px",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = SurveyNavy,
                            )
                            Surface(
                                color = PureWhite,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, SubtleBorder),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onAdjustPxPerChain(pxPerChain + 2f) },
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = "বাড়ান", tint = SurveyNavy, modifier = Modifier.padding(8.dp).size(18.dp))
                            }
                        }
                    }
                    Text(
                        text = "১ লিঙ্ক = ${AutoDagFormatter.formatPx(pxPerChain / 100f, 2)} px  •  ১ ফুট = ${AutoDagFormatter.formatPx(pxPerChain / 66f, 2)} px",
                        fontSize = 12.sp,
                        color = MutedText,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            // Custom Scale-Line Distance & Unit Selector
            Surface(
                color = SoftCanvasTint,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, SubtleBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("স্কেল দাগ ক্যালিব্রেশন দূরত্ব", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = BodyInk)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("দূরত্ব:", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = BodyInk)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                color = PureWhite,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, SubtleBorder),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onCalibrationDistanceChange((calibrationDistance - 10f).coerceAtLeast(1f)) },
                            ) {
                                Icon(Icons.Filled.Remove, contentDescription = "দূরত্ব কমান", tint = SurveyNavy, modifier = Modifier.padding(8.dp).size(18.dp))
                            }
                            val distLabel = if (calibrationDistance % 1f == 0f) {
                                AutoDagFormatter.formatNumber(calibrationDistance.toInt())
                            } else {
                                AutoDagFormatter.formatPx(calibrationDistance, 1)
                            }
                            Text(
                                "$distLabel ${calibrationUnit.labelBn}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = SurveyNavy,
                            )
                            Surface(
                                color = PureWhite,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, SubtleBorder),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onCalibrationDistanceChange((calibrationDistance + 10f).coerceAtMost(5000f)) },
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = "দূরত্ব বাড়ান", tint = SurveyNavy, modifier = Modifier.padding(8.dp).size(18.dp))
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(50f, 100f, 165f).forEach { quickDist ->
                            val active = kotlin.math.abs(calibrationDistance - quickDist) < 0.5f
                            Surface(
                                color = if (active) amberSoft else PureWhite,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (active) amber else SubtleBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onCalibrationDistanceChange(quickDist) },
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 7.dp)) {
                                    Text(
                                        "${AutoDagFormatter.formatNumber(quickDist.toInt())} ${calibrationUnit.labelBn}",
                                        color = if (active) Color(0xFF92400E) else MutedText,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AutoDagCalibrationUnit.entries.forEach { unit ->
                            val active = unit == calibrationUnit
                            Surface(
                                color = if (active) amberSoft else PureWhite,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (active) amber else SubtleBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onCalibrationUnitChange(unit) },
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 7.dp)) {
                                    Text(
                                        unit.labelBn,
                                        color = if (active) Color(0xFF92400E) else MutedText,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Amber CTA to calibrate using 2 taps on the scale bar
            Button(
                onClick = onStartScaleLine,
                colors = ButtonDefaults.buttonColors(containerColor = amber),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Icon(Icons.Filled.Straighten, contentDescription = null, tint = PureWhite, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("স্কেল দাগ টুল দিয়ে ক্যালিব্রেট করুন", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = PureWhite)
            }
        }
    }
}
