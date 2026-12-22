package com.example.ui.surveytools

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BodyInk
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapBlueSoftBg
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenBorder
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun SurveyToolTopBar(
    tool: SurveyToolId,
    onBack: () -> Unit,
    onOpenHistory: () -> Unit,
    onSave: () -> Unit,
) {
    Surface(color = SurveyNavy, shadowElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "ফিরে যান", tint = PureWhite)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(tool.titleBn, color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(tool.subtitleBn, color = PureWhite.copy(alpha = 0.8f), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onOpenHistory) {
                Icon(Icons.Filled.History, contentDescription = "হিস্ট্রি", tint = PureWhite)
            }
            IconButton(onClick = onSave) {
                Icon(Icons.Filled.BookmarkAdd, contentDescription = "সংরক্ষণ", tint = Color(0xFFFBBF24))
            }
        }
    }
}

@Composable
internal fun SurveyUnitSelectorBar(
    selectedUnit: SurveyLengthUnit,
    onSelect: (SurveyLengthUnit) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SurveyLengthUnit.entries.forEach { u ->
            val active = u == selectedUnit
            Surface(
                color = if (active) SurveyNavy else PureWhite,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, if (active) SurveyNavy else SubtleBorder),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .clickable { onSelect(u) },
            ) {
                Text(
                    text = u.labelBn,
                    color = if (active) PureWhite else BodyInk,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
internal fun SurveyLengthField(
    label: String,
    value: LengthValue,
    unit: SurveyLengthUnit,
    onValueChange: (LengthValue) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (unit == SurveyLengthUnit.FEET_INCH) {
        Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = value.primaryText,
                onValueChange = { s -> onValueChange(value.copy(primaryText = s.filter { it.isDigit() || it == '.' })) },
                label = { Text("$label (ফুট)", fontSize = 11.5.sp, maxLines = 1) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1.25f),
            )
            OutlinedTextField(
                value = value.inchText,
                onValueChange = { s -> onValueChange(value.copy(inchText = s.filter { it.isDigit() || it == '.' })) },
                label = { Text("ইঞ্চি", fontSize = 11.5.sp, maxLines = 1) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(0.85f),
            )
        }
    } else {
        OutlinedTextField(
            value = value.primaryText,
            onValueChange = { s -> onValueChange(value.copy(primaryText = s.filter { it.isDigit() || it == '.' })) },
            label = { Text("$label (${unit.shortBn})", fontSize = 12.sp, maxLines = 1) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = modifier,
        )
    }
}

@Composable
internal fun SurveyAreaResultCard(
    sqFeet: Double,
    titleBn: String = "মোট ক্ষেত্রফল",
    subtitleBn: String? = null,
    accentColor: Color = MapGreen,
) {
    Surface(
        color = PureWhite,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, if (sqFeet > 0.0) MapGreenBorder else SubtleBorder),
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(titleBn, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MutedText)
                    Text(
                        SurveyMathEngine.formatArea(sqFeet, SurveyAreaUnit.DECIMAL),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = accentColor,
                    )
                }
                if (!subtitleBn.isNullOrBlank()) {
                    Surface(color = MapBlueSoftBg, shape = RoundedCornerShape(10.dp)) {
                        Text(subtitleBn, color = MapBlue, fontWeight = FontWeight.Bold, fontSize = 11.5.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniUnitBox("কাঠা", SurveyMathEngine.formatNum(sqFeet / 720.0, 2), Modifier.weight(1f))
                MiniUnitBox("বিঘা", SurveyMathEngine.formatNum(sqFeet / 14400.0, 3), Modifier.weight(1f))
                MiniUnitBox("একর", SurveyMathEngine.formatNum(sqFeet / 43560.0, 3), Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniUnitBox("বর্গফুট", SurveyMathEngine.formatNum(sqFeet, 1), Modifier.weight(1f))
                MiniUnitBox("বর্গমিটার", SurveyMathEngine.formatNum(sqFeet / 10.7639104, 1), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MiniUnitBox(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = SoftCanvasTint,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, fontSize = 10.5.sp, color = MutedText)
            Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = SurveyNavy, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun SurveyActionBottomBar(
    enabled: Boolean,
    isExporting: Boolean,
    onSave: () -> Unit,
    onExportPdf: () -> Unit,
) {
    Surface(color = PureWhite, shadowElevation = 8.dp, border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                color = MapBlueSoftBg,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MapBlue.copy(alpha = 0.4f)),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = enabled, onClick = onSave),
            ) {
                Row(modifier = Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.BookmarkAdd, contentDescription = null, tint = if (enabled) MapBlue else MutedText, modifier = Modifier.size(18.dp))
                    Text("সেভ", color = if (enabled) MapBlue else MutedText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
            Button(
                onClick = onExportPdf,
                enabled = enabled && !isExporting,
                colors = ButtonDefaults.buttonColors(containerColor = MapGreen),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = PureWhite, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isExporting) "তৈরি হচ্ছে..." else "PDF রিপোর্ট ও শেয়ার", color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun SurveySaveDialog(
    defaultTitle: String,
    onSave: (title: String, mouza: String, dag: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(defaultTitle) }
    var mouza by remember { mutableStateOf("") }
    var dag by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("হিসাব সংরক্ষণ করুন", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("শিরোনাম") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(mouza, { mouza = it }, label = { Text("মৌজার নাম (ঐচ্ছিক)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(dag, { dag = it }, label = { Text("দাগ / খতিয়ান নং (ঐচ্ছিক)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(title.trim().ifBlank { defaultTitle }, mouza.trim(), dag.trim()) }) {
                Text("সংরক্ষণ", color = MapGreen, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("বাতিল") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SurveyHistorySheet(
    tool: SurveyToolId,
    entries: List<SavedSurveyCalc>,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val df = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.US) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = PureWhite) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${tool.titleBn} — সংরক্ষিত হিসাব", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = SurveyNavy, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "বন্ধ করুন", tint = MutedText) }
            }
            if (entries.isEmpty()) {
                Surface(color = SoftCanvasTint, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "এখনও কোনো হিসাব সংরক্ষণ করা হয়নি। ফলাফল পাওয়ার পর ‘সেভ’ বাটনে ট্যাপ করুন।",
                        color = MutedText,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    entries.forEach { e ->
                        Surface(
                            color = SoftCanvasTint,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, SubtleBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(e.title, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = SurveyNavy, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val sub = buildList {
                                        if (e.mouza.isNotBlank()) add("মৌজা: ${e.mouza}")
                                        if (e.dagOrKhatian.isNotBlank()) add(e.dagOrKhatian)
                                        add(df.format(Date(e.timestampMillis)))
                                    }.joinToString(" • ")
                                    Text(sub, fontSize = 11.sp, color = MutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        e.summaryText.ifBlank { SurveyMathEngine.formatArea(e.totalSqFeet, SurveyAreaUnit.DECIMAL) },
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MapGreen,
                                    )
                                }
                                IconButton(onClick = { onDelete(e.id) }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "মুছুন", tint = MapRed)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
