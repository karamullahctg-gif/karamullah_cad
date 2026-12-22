package com.example.ui.autodag

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BodyInk
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapBlueSoftBg
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MapOrange
import com.example.ui.theme.MapPurple
import com.example.ui.theme.MapPurpleSoftBg
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AutoDagDisplaySheet(
    settings: AutoDagDisplaySettings,
    onUpdate: ((AutoDagDisplaySettings) -> AutoDagDisplaySettings) -> Unit,
    onOpenFilter: () -> Unit,
    onOpenScale: () -> Unit,
    onOpenBorder: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(color = MapGreenSoftBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Settings, contentDescription = null, tint = MapGreen, modifier = Modifier.size(21.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("ডিসপ্লে ও পরিমাপ সেটিংস", fontWeight = FontWeight.Bold, fontSize = 16.5.sp, color = SurveyNavy)
                    Text("লেখার সাইজ, দাগের পুরুত্ব ও ম্যাপ ডিসপ্লে কাস্টমাইজ করুন", fontSize = 11.5.sp, color = MutedText)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "বন্ধ করুন", tint = MutedText)
                }
            }

            // Live Mini Preview Card
            AutoDagSettingsLivePreview(settings = settings)

            // Slider 1: Text Size
            SliderPresetCard(
                title = "লেখার সাইজ (Text Size)",
                valueLabel = "${AutoDagFormatter.formatNumber(settings.textSizePercent.toInt())}%",
                value = settings.textSizePercent,
                valueRange = 60f..180f,
                accentColor = MapBlue,
                presets = listOf("ছোট" to 75f, "স্বাভাবিক" to 100f, "বড়" to 130f, "অনেক বড়" to 160f),
                onChange = { v -> onUpdate { it.copy(textSizePercent = v) } },
            )

            // Slider 2: Line Width
            SliderPresetCard(
                title = "দাগের পুরুত্ব (Line Width)",
                valueLabel = "${AutoDagFormatter.formatNumber(settings.lineWidthPercent.toInt())}%",
                value = settings.lineWidthPercent,
                valueRange = 40f..220f,
                accentColor = MapGreen,
                presets = listOf("খুব চিকন" to 55f, "চিকন" to 100f, "মাঝারি" to 145f, "মোটা" to 195f),
                onChange = { v -> onUpdate { it.copy(lineWidthPercent = v) } },
            )

            // Slider 3: Fill Alpha
            SliderPresetCard(
                title = "ভেতরের রঙের স্বচ্ছতা (Fill)",
                valueLabel = "${AutoDagFormatter.formatNumber(settings.fillAlphaPercent.toInt())}%",
                value = settings.fillAlphaPercent,
                valueRange = 0f..65f,
                accentColor = Color(0xFFD97706),
                presets = listOf("রং ছাড়া" to 0f, "হালকা" to 12f, "স্বাভাবিক" to 22f, "গাঢ়" to 45f),
                onChange = { v -> onUpdate { it.copy(fillAlphaPercent = v) } },
            )

            // Measurement Units Card
            Surface(
                color = SoftCanvasTint,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, SubtleBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("দৈর্ঘ্যের একক (বাহু ও ফিতা)", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = BodyInk)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AutoDagLengthUnit.entries.forEach { unit ->
                            val active = settings.lengthUnit == unit
                            Surface(
                                color = if (active) MapBlueSoftBg else PureWhite,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (active) MapBlue else SubtleBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onUpdate { it.copy(lengthUnit = unit) } },
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)) {
                                    Text(
                                        unit.labelBn,
                                        color = if (active) MapBlue else MutedText,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    Text("ক্ষেত্রফলের একক (দাগ ও মোট)", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = BodyInk)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AutoDagAreaUnit.entries.forEach { unit ->
                            val active = settings.areaUnit == unit
                            Surface(
                                color = if (active) MapGreenSoftBg else PureWhite,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (active) MapGreen else SubtleBorder),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onUpdate { it.copy(areaUnit = unit) } },
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                    Text(
                                        unit.labelBn,
                                        color = if (active) MapGreen else MutedText,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 6 Switches
            Surface(
                color = SoftCanvasTint,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, SubtleBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                    SettingSwitchRow("ভাঙা আইল জোড়া (Gap Seal)", settings.sealSmallGaps) { v ->
                        onUpdate { it.copy(sealSmallGaps = v) }
                    }
                    SettingSwitchRow("বাহুর মাপ দেখান", settings.showEdgeLengths) { v ->
                        onUpdate { it.copy(showEdgeLengths = v) }
                    }
                    SettingSwitchRow("দাগ ও শতক লেবেল দেখান", settings.showPlotLabels) { v ->
                        onUpdate { it.copy(showPlotLabels = v) }
                    }
                    SettingSwitchRow("কোণার বিন্দু (ডট) দেখান", settings.showCornerDots) { v ->
                        onUpdate { it.copy(showCornerDots = v) }
                    }
                    SettingSwitchRow("ম্যাগনিফায়ার লুপ চালু রাখুন", settings.showMagnifier) { v ->
                        onUpdate { it.copy(showMagnifier = v) }
                    }
                    SettingSwitchRow("ম্যাগনেটিক স্ন্যাপ চালু রাখুন", settings.enableMagneticSnap) { v ->
                        onUpdate { it.copy(enableMagneticSnap = v) }
                    }
                }
            }

            // 3 Quick-Tool Shortcut Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QuickShortcutChip("নকশা ফিল্টার", Icons.Filled.AutoFixHigh, MapBlue, MapBlueSoftBg, Modifier.weight(1f), onOpenFilter)
                QuickShortcutChip("স্কেল সেট", Icons.Filled.Straighten, Color(0xFFB45309), Color(0xFFFFF3E0), Modifier.weight(1f), onOpenScale)
                QuickShortcutChip("সেন্সিটিভিটি", Icons.Filled.Tune, MapPurple, MapPurpleSoftBg, Modifier.weight(1f), onOpenBorder)
            }
        }
    }
}

@Composable
private fun AutoDagSettingsLivePreview(settings: AutoDagDisplaySettings) {
    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }
    Surface(
        color = PureWhite,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = Modifier.fillMaxWidth().height(110.dp),
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(110.dp)) {
            val step = 18.dp.toPx()
            val g = Color(0xFFE2E8F0)
            var x = 0f
            while (x < size.width) { drawLine(g, Offset(x, 0f), Offset(x, size.height), 1f); x += step }
            var y = 0f
            while (y < size.height) { drawLine(g, Offset(0f, y), Offset(size.width, y), 1f); y += step }

            val p0 = Offset(size.width * 0.22f, size.height * 0.27f)
            val p1 = Offset(size.width * 0.78f, size.height * 0.22f)
            val p2 = Offset(size.width * 0.75f, size.height * 0.78f)
            val p3 = Offset(size.width * 0.20f, size.height * 0.76f)
            val path = Path().apply {
                moveTo(p0.x, p0.y); lineTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); close()
            }
            val fillA = (settings.fillAlphaPercent / 100f).coerceIn(0f, 0.8f)
            if (fillA > 0.01f) drawPath(path, MapRed.copy(alpha = fillA))
            drawPath(
                path,
                MapRed,
                style = Stroke(
                    width = 2.2.dp.toPx() * (settings.lineWidthPercent / 100f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
            val textScale = settings.textSizePercent / 100f
            if (settings.showEdgeLengths) {
                labelPaint.textSize = 11.dp.toPx() * textScale
                labelPaint.color = android.graphics.Color.parseColor("#DC2626")
                val sampleLen = AutoDagFormatter.formatLength(45.5, settings.lengthUnit)
                drawContext.canvas.nativeCanvas.drawText(sampleLen, size.width * 0.5f, p0.y - 8.dp.toPx(), labelPaint)
            }
            if (settings.showPlotLabels) {
                labelPaint.textSize = 11.5.dp.toPx() * textScale
                labelPaint.color = android.graphics.Color.parseColor("#DC2626")
                drawContext.canvas.nativeCanvas.drawText("দাগ ১", size.width * 0.49f, size.height * 0.49f, labelPaint)
                labelPaint.color = android.graphics.Color.parseColor("#0A2447")
                val sampleArea = AutoDagFormatter.formatArea(12.5 * 435.6, settings.areaUnit)
                drawContext.canvas.nativeCanvas.drawText(sampleArea, size.width * 0.49f, size.height * 0.63f, labelPaint)
            }
            if (settings.showCornerDots) {
                listOf(p0, p1, p2, p3).forEach { pt ->
                    drawCircle(MapRed, radius = 4.5.dp.toPx(), center = pt)
                    drawCircle(PureWhite, radius = 2.5.dp.toPx(), center = pt)
                }
            }
        }
    }
}

@Composable
private fun SliderPresetCard(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    accentColor: Color,
    presets: List<Pair<String, Float>>,
    onChange: (Float) -> Unit,
) {
    Surface(
        color = SoftCanvasTint,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = BodyInk)
                Surface(color = accentColor.copy(alpha = 0.14f), shape = RoundedCornerShape(50)) {
                    Text(
                        valueLabel,
                        color = accentColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                }
            }
            Slider(
                value = value,
                onValueChange = onChange,
                valueRange = valueRange,
                colors = SliderDefaults.colors(
                    thumbColor = accentColor,
                    activeTrackColor = accentColor,
                ),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                presets.forEach { (label, target) ->
                    val active = kotlin.math.abs(value - target) <= 8f
                    Surface(
                        color = if (active) accentColor.copy(alpha = 0.16f) else PureWhite,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (active) accentColor else SubtleBorder),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onChange(target) },
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 7.dp, horizontal = 2.dp)) {
                            Text(
                                label,
                                color = if (active) accentColor else MutedText,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 11.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = BodyInk)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = PureWhite,
                checkedTrackColor = MapGreen,
            ),
        )
    }
}

@Composable
private fun QuickShortcutChip(
    label: String,
    icon: ImageVector,
    fg: Color,
    bg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.3f)),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
            Text(label, color = fg, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1)
        }
    }
}
