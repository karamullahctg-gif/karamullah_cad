package com.example.ui.planning

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.toBengaliDigits
import com.example.ui.theme.BodyInk
import com.example.ui.theme.MapGreen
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
fun PlotQuickEditDialog(
    plot: PlanningPlot,
    unit: PlanningUnit,
    northAngleDeg: Float,
    onSave: (label: String, subLabel: String, fillArgb: Int, strokeArgb: Int) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var label by remember(plot.id) { mutableStateOf(plot.label) }
    var subLabel by remember(plot.id) { mutableStateOf(plot.subLabel) }
    val initialColorIdx = remember(plot.id) {
        PLANNING_FILL_PALETTE.indexOfFirst { it.first == plot.colorArgb }.takeIf { it >= 0 } ?: 0
    }
    var selectedPaletteIdx by remember(plot.id) { mutableIntStateOf(initialColorIdx) }
    val sqFt = remember(plot) { PlotGeometryEngine.areaSqFeet(plot.points) }
    val edges = remember(plot) { PlotGeometryEngine.edgeLengths(plot.points) }
    val selfCross = remember(plot) { PlotGeometryEngine.hasSelfIntersection(plot.points) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PureWhite,
        title = {
            Text(
                text = "প্লট এডিট ও জ্যামিতিক তথ্য",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = SurveyNavy,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("প্লটের নাম / দাগ নম্বর") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = subLabel,
                    onValueChange = { subLabel = it },
                    label = { Text("উপ-তথ্য / মালিকের নাম") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!plot.isRoad) {
                    Text("রঙ পরিবর্তন:", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = SurveyNavy)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PLANNING_FILL_PALETTE.forEachIndexed { idx, (fill, stroke) ->
                            val isSel = selectedPaletteIdx == idx
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(fill))
                                    .border(if (isSel) 3.dp else 1.dp, if (isSel) SurveyNavy else Color(stroke), CircleShape)
                                    .clickable { selectedPaletteIdx = idx },
                            )
                        }
                    }
                }

                HorizontalDivider(color = SubtleBorder)
                Surface(color = SoftCanvasTint, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "ক্ষেত্রফল: ${toBengaliDigits("%.1f".format(sqFt))} ব.ফু. (${PlotGeometryEngine.formatAreaSummary(sqFt)})",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = SurveyNavy,
                        )
                        if (selfCross) {
                            Text("⚠ সতর্কতা: সীমানার রেখা নিজেদের ক্রস করেছে!", color = MapRed, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                        }
                        Text(
                            text = "বাহু (${unit.labelBn}): " + edges.joinToString(", ") { unit.formatValueOnly(it) },
                            style = MaterialTheme.typography.bodySmall,
                            color = BodyInk,
                        )
                        if (!plot.isRoad && plot.points.size >= 3) {
                            val angles = plot.points.indices.joinToString(", ") { i ->
                                "${toBengaliDigits("%.0f".format(PlotGeometryEngine.interiorAngleDeg(plot.points, i)))}°"
                            }
                            Text("কোণসমূহ: $angles", style = MaterialTheme.typography.bodySmall, color = Color(0xFF6A1B9A))
                            val firstBearing = PlotGeometryEngine.formatBearingShort(
                                PlotGeometryEngine.edgeAzimuthDeg(plot.points[0], plot.points[1], northAngleDeg)
                            )
                            Text("বাহু ১ দিক: $firstBearing", style = MaterialTheme.typography.bodySmall, color = MutedText)
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onDuplicate,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp), tint = SurveyNavy)
                        Spacer(Modifier.width(4.dp))
                        Text("কপি", color = SurveyNavy, fontSize = 12.5.sp)
                    }
                    OutlinedButton(
                        onClick = onDelete,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color(0xFFFFCDD2)),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp), tint = MapRed)
                        Spacer(Modifier.width(4.dp))
                        Text("মুছুন", color = MapRed, fontSize = 12.5.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val pal = if (plot.isRoad) ROAD_FILL_COLOR to ROAD_STROKE_COLOR else PLANNING_FILL_PALETTE[selectedPaletteIdx]
                    onSave(label, subLabel, pal.first, pal.second)
                },
                colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
            ) {
                Text("সংরক্ষণ")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("বাতিল", color = MutedText) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlotProjectsSheet(
    currentName: String,
    projects: List<SavedPlanningProject>,
    onSaveProject: (String) -> Unit,
    onOpenProject: (SavedPlanningProject) -> Unit,
    onDeleteProject: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var nameInput by remember(currentName) { mutableStateOf(currentName) }
    val dateFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }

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
                .padding(horizontal = 18.dp)
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(color = SoftCanvasTint, shape = CircleShape, modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = SurveyNavy)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("প্রজেক্ট লাইব্রেরি (${toBengaliDigits(projects.size)})", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = SurveyNavy)
                    Text("একাধিক প্লট প্ল্যানিং অফলাইনে সেভ ও পুনরায় খুলুন", style = MaterialTheme.typography.bodySmall, color = MutedText)
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "বন্ধ করুন") }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("প্রজেক্টের নাম") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = { onSaveProject(nameInput) },
                    colors = ButtonDefaults.buttonColors(containerColor = MapGreen),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(52.dp).testTag("project_save_named_button"),
                ) {
                    Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("সেভ", fontWeight = FontWeight.Bold)
                }
            }

            HorizontalDivider(color = SubtleBorder)

            Column(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (projects.isEmpty()) {
                    Text("এখনো কোনো প্রজেক্ট সেভ করা হয়নি। উপরে নাম লিখে ‘সেভ’ চাপুন।", color = MutedText, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 12.dp))
                }
                projects.forEach { proj ->
                    Surface(
                        color = SoftCanvasTint.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, SubtleBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenProject(proj) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(proj.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = SurveyNavy)
                                Text(
                                    text = "${toBengaliDigits(proj.plotCount)} প্লট • ${toBengaliDigits("%.2f".format(proj.totalDecimal))} শতক • ${dateFmt.format(Date(proj.timestampMillis))}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MutedText,
                                )
                            }
                            IconButton(onClick = { onDeleteProject(proj.id) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "মুছুন", tint = MapRed, modifier = Modifier.size(19.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PlotPrintOptionsDialog(
    options: PlanningPrintOptions,
    hasSelectedRows: Boolean,
    onExport: (PlanningPrintOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(options.projectTitle) }
    var mouza by remember { mutableStateOf(options.mouzaName) }
    var jl by remember { mutableStateOf(options.jlNo) }
    var note by remember { mutableStateOf(options.surveyorNote) }
    var diag by remember { mutableStateOf(options.showDiagonals) }
    var angles by remember { mutableStateOf(options.showAngles) }
    var selectedOnly by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PureWhite,
        title = { Text("A4 PDF প্রিন্ট স্টুডিও", color = SurveyNavy, fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("রিপোর্টের শিরোনাম") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = mouza, onValueChange = { mouza = it }, label = { Text("মৌজা") }, singleLine = true, modifier = Modifier.weight(1.2f))
                    OutlinedTextField(value = jl, onValueChange = { jl = it }, label = { Text("জে.এল নং") }, singleLine = true, modifier = Modifier.weight(0.8f))
                }
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("সার্ভেয়ার মন্তব্য (ঐচ্ছিক)") }, modifier = Modifier.fillMaxWidth(), maxLines = 2)
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("ত্রিভুজ কর্ণ দেখান", color = BodyInk, fontSize = 13.5.sp)
                    Switch(checked = diag, onCheckedChange = { diag = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("ভেতরের কোণ (°) দেখান", color = BodyInk, fontSize = 13.5.sp)
                    Switch(checked = angles, onCheckedChange = { angles = it })
                }
                if (hasSelectedRows) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("শুধু নির্বাচিত প্লটগুলো প্রিন্ট", color = BodyInk, fontSize = 13.5.sp)
                        Switch(checked = selectedOnly, onCheckedChange = { selectedOnly = it })
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onExport(
                        PlanningPrintOptions(
                            projectTitle = title,
                            mouzaName = mouza,
                            jlNo = jl,
                            surveyorNote = note,
                            showDiagonals = diag,
                            showAngles = angles,
                            selectedOnly = selectedOnly,
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("PDF তৈরি ও শেয়ার")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("বাতিল", color = MutedText) } },
    )
}

@Composable
fun ConfirmActionDialog(
    title: String,
    message: String,
    confirmLabel: String,
    confirmColor: Color = MapRed,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PureWhite,
        title = { Text(title, color = SurveyNavy, fontWeight = FontWeight.Bold) },
        text = { Text(message, color = BodyInk, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            Button(onClick = onConfirm, colors = ButtonDefaults.buttonColors(containerColor = confirmColor)) {
                Text(confirmLabel, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("বাতিল", color = MutedText) } },
    )
}
