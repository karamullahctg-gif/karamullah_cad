package com.example.ui.autodag

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BodyInk
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AutoDagPlotsListSheet(
    state: AutoDagUiState,
    onSelectPlot: (String) -> Unit,
    onRenamePlot: (String, String) -> Unit,
    onDeletePlot: (String) -> Unit,
    onSendToPlanning: (AutoDagPlot) -> Unit,
    onSaveSession: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var renamingPlot by remember { mutableStateOf<AutoDagPlot?>(null) }
    var renameText by remember { mutableStateOf("") }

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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(color = Color(0xFFFFF8E1), shape = RoundedCornerShape(12.dp), modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Map, contentDescription = null, tint = Color(0xFFD97706), modifier = Modifier.size(21.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "চিহ্নিত দাগের তালিকা (${AutoDagFormatter.formatNumber(state.plots.size)}টি)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = SurveyNavy,
                    )
                    Text(
                        "মোট: ${AutoDagFormatter.formatArea(state.totalSqFeet, state.displaySettings.areaUnit)}",
                        fontSize = 12.sp,
                        color = MapGreen,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "বন্ধ করুন", tint = MutedText)
                }
            }

            if (state.plots.isEmpty()) {
                Surface(
                    color = SoftCanvasTint,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, SubtleBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "এখনো কোনো দাগ চিহ্নিত হয়নি। ‘অটো ফিল’ মোডে দাগের ভেতরে ট্যাপ করুন।",
                        fontSize = 13.sp,
                        color = MutedText,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            } else {
                state.plots.forEach { plot ->
                    val selected = plot.id == state.selectedPlotId
                    Surface(
                        color = if (selected) MapGreenSoftBg else SoftCanvasTint,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(if (selected) 1.4.dp else 1.dp, if (selected) MapGreen else SubtleBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectPlot(plot.id) },
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(Color(plot.colorArgb)))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(plot.label, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = BodyInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val sqFt = plot.areaSqFeet(state.feetPerPx)
                                Text(
                                    "${AutoDagFormatter.formatArea(sqFt, state.displaySettings.areaUnit)} • ${AutoDagFormatter.formatLength(plot.perimeterFeet(state.feetPerPx), state.displaySettings.lengthUnit)}",
                                    fontSize = 11.5.sp,
                                    color = MutedText,
                                )
                            }
                            IconButton(onClick = { onSendToPlanning(plot) }) {
                                Icon(Icons.Filled.GridView, contentDescription = "দাগ বন্টন", tint = Color(0xFFD97706), modifier = Modifier.size(20.dp))
                            }
                            IconButton(onClick = { renamingPlot = plot; renameText = plot.label }) {
                                Icon(Icons.Filled.Edit, contentDescription = "নাম পরিবর্তন", tint = SurveyNavy, modifier = Modifier.size(19.dp))
                            }
                            IconButton(onClick = { onDeletePlot(plot.id) }) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "মুছুন", tint = MapRed, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onSaveSession,
                colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Icon(Icons.Filled.BookmarkAdd, contentDescription = null, tint = PureWhite, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("হিস্ট্রিতে সংরক্ষণ করুন", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = PureWhite)
            }
        }
    }

    renamingPlot?.let { plot ->
        AlertDialog(
            onDismissRequest = { renamingPlot = null },
            title = { Text("দাগের নাম পরিবর্তন", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("দাগ নম্বর / নাম") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = { onRenamePlot(plot.id, renameText); renamingPlot = null }) {
                    Text("সংরক্ষণ", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingPlot = null }) { Text("বাতিল") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AutoDagReportSheet(
    state: AutoDagUiState,
    onOpenPrintStudio: () -> Unit,
    onExportPdf: () -> Unit,
    onExportCsv: () -> Unit,
    onExportFormat: (AutoDagExportFormat) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fpp = state.feetPerPx
    val areaUnit = state.displaySettings.areaUnit
    val lengthUnit = state.displaySettings.lengthUnit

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
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(color = MapGreenSoftBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = MapGreen, modifier = Modifier.size(21.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("বিস্তারিত পরিমাপ রিপোর্ট", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = SurveyNavy)
                    Text(state.scalePreset.labelBn, fontSize = 11.5.sp, color = MutedText)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "বন্ধ করুন", tint = MutedText)
                }
            }

            // Summary KPI card
            Surface(
                color = SurveyNavy,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    ReportKpi("মোট দাগ", "${AutoDagFormatter.formatNumber(state.plots.size)}টি")
                    ReportKpi("মোট শতক", AutoDagFormatter.formatDecimal(state.totalDecimal))
                    ReportKpi("কাঠা", AutoDagFormatter.formatKatha(state.totalKatha))
                    ReportKpi("বর্গফুট", AutoDagFormatter.formatSqFt(state.totalSqFeet))
                }
            }

            state.plots.forEach { plot ->
                val sqFt = plot.areaSqFeet(fpp)
                val edges = plot.edgeLengthsFeet(fpp)
                Surface(
                    color = SoftCanvasTint,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, SubtleBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(Color(plot.colorArgb)))
                                Text(plot.label, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = BodyInk)
                            }
                            Text(
                                AutoDagFormatter.formatArea(sqFt, areaUnit),
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                color = MapGreen,
                            )
                        }
                        Text(
                            "শতক: ${AutoDagFormatter.formatDecimal(sqFt / 435.6)}  •  কাঠা: ${AutoDagFormatter.formatKatha(sqFt / 720.0)}  •  পরিসীমা: ${AutoDagFormatter.formatLength(plot.perimeterFeet(fpp), lengthUnit)}",
                            fontSize = 11.5.sp,
                            color = MutedText,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            edges.forEachIndexed { idx, ft ->
                                Surface(color = PureWhite, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, SubtleBorder)) {
                                    Text(
                                        "বাহু ${AutoDagFormatter.formatNumber(idx + 1)}: ${AutoDagFormatter.formatLength(ft, lengthUnit)}",
                                        fontSize = 11.sp,
                                        color = SurveyNavy,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onOpenPrintStudio,
                colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = PureWhite, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
                Text("প্রিন্ট স্টুডিও খুলুন (CAD লেআউট ও ক্রপ)", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = PureWhite)
            }
            Button(
                onClick = onExportPdf,
                colors = ButtonDefaults.buttonColors(containerColor = MapGreen),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = PureWhite, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("দ্রুত PDF তৈরি ও শেয়ার", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = PureWhite)
            }
            OutlinedButton(
                onClick = onExportCsv,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.2.dp, SurveyNavy),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Icon(Icons.Filled.TableChart, contentDescription = null, tint = SurveyNavy, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("CSV / এক্সেল রিপোর্ট শেয়ার", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = SurveyNavy)
            }

            Text(
                text = "অতিরিক্ত ফরম্যাট এক্সপোর্ট (CAD / GIS / ছবি)",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = SurveyNavy,
                modifier = Modifier.padding(top = 4.dp),
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AutoDagExportFormat.entries.forEach { fmt ->
                    Surface(
                        color = SoftCanvasTint,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, SubtleBorder),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onExportFormat(fmt) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, tint = SurveyNavy, modifier = Modifier.size(14.dp))
                            Text(
                                text = fmt.labelBn,
                                color = SurveyNavy,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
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
private fun ReportKpi(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = PureWhite.copy(alpha = 0.72f), fontSize = 11.sp)
        Text(value, color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
internal fun AutoDagSaveSessionDialog(
    initialTitle: String,
    initialMouza: String,
    initialOwner: String,
    onSave: (title: String, mouza: String, owner: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(initialTitle) }
    var mouza by remember { mutableStateOf(initialMouza) }
    var owner by remember { mutableStateOf(initialOwner) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("হিস্ট্রিতে সংরক্ষণ", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("শিরোনাম") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = mouza,
                    onValueChange = { mouza = it },
                    label = { Text("মৌজার নাম") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = owner,
                    onValueChange = { owner = it },
                    label = { Text("মালিকের নাম (ঐচ্ছিক)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(title, mouza, owner) }) {
                Text("সংরক্ষণ করুন", color = MapGreen, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("বাতিল") }
        },
    )
}
