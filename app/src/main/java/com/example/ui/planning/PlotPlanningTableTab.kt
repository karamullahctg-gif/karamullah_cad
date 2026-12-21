package com.example.ui.planning

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.filled.Architecture
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ForkRight
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.toBengaliDigits
import com.example.ui.theme.BodyInk
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

@Composable
fun PlotPlanningTableTab(
    state: PlotPlanningUiState,
    onFilterChange: (PlanningTableFilter) -> Unit,
    onSearchChange: (String) -> Unit,
    onTogglePlotSelection: (String) -> Unit,
    onToggleSelectAll: (List<String>) -> Unit,
    onDeleteSelected: () -> Unit,
    onExportSelectedPdf: () -> Unit,
    onExportCsv: () -> Unit,
    onFocusPlot: (String) -> Unit,
    onClearAll: () -> Unit,
    onPrintPdf: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val totalSqFt = state.totalAreaSqFeet
    val roadSqFt = state.totalRoadAreaSqFeet
    val totalDecimal = totalSqFt / 435.6
    val totalKatha = totalSqFt / 720.0
    val roadDecimal = roadSqFt / 435.6

    val visiblePlots = remember(state.plots, state.tableFilter, state.tableSearchQuery) {
        val q = state.tableSearchQuery.trim().lowercase()
        state.plots.filter { p ->
            val matchFilter = when (state.tableFilter) {
                PlanningTableFilter.ALL -> true
                PlanningTableFilter.PLOTS_ONLY -> !p.isRoad
                PlanningTableFilter.ROADS_ONLY -> p.isRoad
            }
            val matchQuery = q.isEmpty() ||
                p.label.lowercase().contains(q) ||
                p.subLabel.lowercase().contains(q)
            matchFilter && matchQuery
        }
    }
    val visibleIds = remember(visiblePlots) { visiblePlots.map { it.id } }
    val allSelected = visibleIds.isNotEmpty() && visibleIds.all { it in state.selectedTableIds }
    val selectedPlotsList = state.plots.filter { it.id in state.selectedTableIds }
    val selectedAreaDecimal = selectedPlotsList.sumOf { PlotGeometryEngine.areaSqFeet(it.points) } / 435.6

    Column(modifier = modifier.fillMaxSize().background(SoftCanvasTint)) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Modern 2x2 KPI Grid (Zero text truncation!)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiSummaryCard(
                        title = "মোট প্লট জমি",
                        value = toBengaliDigits("%.1f".format(totalSqFt)),
                        unit = "বর্গফুট (${toBengaliDigits(state.nonRoadPlotCount)} টি)",
                        icon = Icons.Filled.Architecture,
                        valueColor = SurveyNavy,
                        modifier = Modifier.weight(1f),
                    )
                    KpiSummaryCard(
                        title = "মোট শতক",
                        value = toBengaliDigits("%.2f".format(totalDecimal)),
                        unit = "শতক (Decimal)",
                        icon = Icons.Filled.Landscape,
                        valueColor = MapBlue,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiSummaryCard(
                        title = "মোট কাঠা",
                        value = toBengaliDigits("%.3f".format(totalKatha)),
                        unit = "কাঠা (৭২০ ব.ফু.)",
                        icon = Icons.Filled.GridView,
                        valueColor = MapGreen,
                        modifier = Modifier.weight(1f),
                    )
                    KpiSummaryCard(
                        title = "রাস্তার ক্ষেত্রফল",
                        value = toBengaliDigits("%.2f".format(roadDecimal)),
                        unit = "শতক (${toBengaliDigits("%.0f".format(roadSqFt))} ব.ফু.)",
                        icon = Icons.Filled.ForkRight,
                        valueColor = Color(0xFF475569),
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Search + Filter Chips Card
            Surface(
                color = PureWhite,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, SubtleBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.tableSearchQuery,
                        onValueChange = onSearchChange,
                        placeholder = { Text("প্লট বা রাস্তার নাম খুঁজুন...", fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = MutedText, modifier = Modifier.size(18.dp)) },
                        trailingIcon = {
                            if (state.tableSearchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(Icons.Filled.Close, contentDescription = "মুছুন", modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SurveyNavy,
                            unfocusedBorderColor = SubtleBorder,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        PlanningTableFilter.entries.forEach { f ->
                            val selected = state.tableFilter == f
                            Surface(
                                color = if (selected) SurveyNavy else SoftCanvasTint,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, if (selected) SurveyNavy else SubtleBorder),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(50))
                                    .clickable { onFilterChange(f) }
                                    .testTag("table_filter_${f.name.lowercase()}"),
                            ) {
                                Text(
                                    text = f.labelBn,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
                                    color = if (selected) PureWhite else BodyInk,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Contextual Bulk Action Bar (makes checkboxes genuinely useful!)
            AnimatedVisibility(visible = state.selectedTableIds.isNotEmpty()) {
                Surface(
                    color = InfoBannerBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, InfoBannerBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${toBengaliDigits(selectedPlotsList.size)}টি নির্বাচিত",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = SurveyNavy,
                            )
                            Text(
                                text = "মোট ${toBengaliDigits("%.2f".format(selectedAreaDecimal))} শতক",
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedText,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = onExportSelectedPdf,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.height(42.dp),
                            ) {
                                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp), tint = SurveyNavy)
                                Spacer(Modifier.width(4.dp))
                                Text("PDF", fontSize = 12.sp, color = SurveyNavy, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = onDeleteSelected,
                                colors = ButtonDefaults.buttonColors(containerColor = MapRed),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.height(42.dp),
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("মুছুন", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Plot-wise Measurement Table
            Surface(
                color = PureWhite,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, SubtleBorder),
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(color = SoftCanvasTint, shape = RoundedCornerShape(10.dp), modifier = Modifier.size(34.dp)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Filled.TableChart, contentDescription = null, tint = SurveyNavy, modifier = Modifier.size(18.dp))
                                }
                            }
                            Column {
                                Text("প্লট ভিত্তিক পরিমাপ তালিকা", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp), color = SurveyNavy)
                                Text("সারে ট্যাপ করলে ক্যানভাসে ফোকাস হবে", style = MaterialTheme.typography.labelSmall, color = MutedText)
                            }
                        }
                        Surface(
                            color = SoftCanvasTint,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, SubtleBorder),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onExportCsv)
                                .testTag("table_export_csv_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = "CSV শেয়ার", tint = SurveyNavy, modifier = Modifier.size(15.dp))
                                Text("CSV", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = SurveyNavy)
                            }
                        }
                    }

                    HorizontalDivider(color = SubtleBorder)

                    Box(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                        Column {
                            // Header Row
                            Row(
                                modifier = Modifier.background(Color(0xFFF3F6FA)).padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = allSelected, onCheckedChange = { onToggleSelectAll(visibleIds) })
                                TableCell("ক্রম", 44.dp, FontWeight.Bold, SurveyNavy)
                                TableCell("প্লটের নাম", 132.dp, FontWeight.Bold, SurveyNavy)
                                TableCell("বাহুসমূহ (${state.unit.labelBn})", 178.dp, FontWeight.Bold, SurveyNavy)
                                TableCell("পরিসীমা", 86.dp, FontWeight.Bold, SurveyNavy)
                                TableCell("বর্গফুট", 80.dp, FontWeight.Bold, SurveyNavy)
                                TableCell("শতক", 68.dp, FontWeight.Bold, SurveyNavy)
                                TableCell("কাঠা", 68.dp, FontWeight.Bold, SurveyNavy)
                            }

                            if (visiblePlots.isEmpty()) {
                                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                    Text("কোনো প্লট পাওয়া যায়নি", color = MutedText, fontSize = 13.sp)
                                }
                            }

                            visiblePlots.forEachIndexed { idx, plot ->
                                val sqFt = PlotGeometryEngine.areaSqFeet(plot.points)
                                val perim = PlotGeometryEngine.perimeterFeet(plot.points)
                                // FIXED: Properly convert every side length to selected unit (ফুট / কড়ি / মিটার)!
                                val sidesText = PlotGeometryEngine.edgeLengths(plot.points)
                                    .joinToString(" × ") { state.unit.formatValueOnly(it) }
                                val rowBg = if (plot.isRoad) Color(0xFFF8FAFC) else PureWhite

                                HorizontalDivider(color = SubtleBorder.copy(alpha = 0.7f))
                                Row(
                                    modifier = Modifier
                                        .background(rowBg)
                                        .clickable { onFocusPlot(plot.id) }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = plot.id in state.selectedTableIds,
                                        onCheckedChange = { onTogglePlotSelection(plot.id) },
                                    )
                                    TableCell(toBengaliDigits(idx + 1), 44.dp, FontWeight.Medium, BodyInk)
                                    Row(modifier = Modifier.width(132.dp).padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(Color(plot.colorArgb)))
                                        Column {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(plot.label, fontSize = 12.8.sp, fontWeight = FontWeight.Bold, color = SurveyNavy, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (plot.isRoad) {
                                                    Surface(color = Color(0xFFE2E8F0), shape = RoundedCornerShape(4.dp)) {
                                                        Text("রাস্তা", fontSize = 8.5.sp, color = Color(0xFF334155), fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                                                    }
                                                }
                                            }
                                            if (plot.subLabel.isNotBlank()) {
                                                Text(plot.subLabel, fontSize = 10.sp, color = MutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                    TableCell(sidesText, 178.dp, FontWeight.Normal, BodyInk)
                                    TableCell(state.unit.format(perim), 86.dp, FontWeight.Medium, BodyInk)
                                    TableCell(toBengaliDigits("%.1f".format(sqFt)), 80.dp, FontWeight.Bold, if (plot.isRoad) Color(0xFF475569) else SurveyNavy)
                                    TableCell(toBengaliDigits("%.2f".format(sqFt / 435.6)), 68.dp, FontWeight.Bold, if (plot.isRoad) Color(0xFF475569) else MapBlue)
                                    TableCell(toBengaliDigits("%.2f".format(sqFt / 720.0)), 68.dp, FontWeight.Bold, if (plot.isRoad) Color(0xFF475569) else MapGreen)
                                }
                            }

                            // Plot Subtotal Footer
                            HorizontalDivider(color = SubtleBorder)
                            Row(
                                modifier = Modifier.background(Color(0xFFEDF4FF)).padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Spacer(Modifier.width(48.dp))
                                TableCell("", 44.dp, FontWeight.Bold, SurveyNavy)
                                TableCell("মোট প্লট (${toBengaliDigits(state.nonRoadPlotCount)})", 132.dp, FontWeight.Bold, SurveyNavy)
                                TableCell("—", 178.dp, FontWeight.Normal, MutedText)
                                TableCell("—", 86.dp, FontWeight.Normal, MutedText)
                                TableCell(toBengaliDigits("%.1f".format(totalSqFt)), 80.dp, FontWeight.Bold, SurveyNavy)
                                TableCell(toBengaliDigits("%.2f".format(totalDecimal)), 68.dp, FontWeight.Bold, MapBlue)
                                TableCell(toBengaliDigits("%.2f".format(totalKatha)), 68.dp, FontWeight.Bold, MapGreen)
                            }
                            if (state.roadCount > 0) {
                                Row(
                                    modifier = Modifier.background(Color(0xFFF1F5F9)).padding(horizontal = 8.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Spacer(Modifier.width(48.dp))
                                    TableCell("", 44.dp, FontWeight.Bold, Color(0xFF334155))
                                    TableCell("মোট রাস্তা (${toBengaliDigits(state.roadCount)})", 132.dp, FontWeight.Bold, Color(0xFF334155))
                                    TableCell("—", 178.dp, FontWeight.Normal, MutedText)
                                    TableCell("—", 86.dp, FontWeight.Normal, MutedText)
                                    TableCell(toBengaliDigits("%.1f".format(roadSqFt)), 80.dp, FontWeight.Bold, Color(0xFF334155))
                                    TableCell(toBengaliDigits("%.2f".format(roadDecimal)), 68.dp, FontWeight.Bold, Color(0xFF334155))
                                    TableCell(toBengaliDigits("%.2f".format(roadSqFt / 720.0)), 68.dp, FontWeight.Bold, Color(0xFF334155))
                                }
                            }
                        }
                    }
                }
            }

            // Clear all outlined button (opens confirmation!)
            Surface(
                color = PureWhite,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.2.dp, Color(0xFFFFCDD2)),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onClearAll)
                    .testTag("planning_clear_all_button"),
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = null, tint = MapRed, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("সকল প্লট মুছে নতুন শুরু করুন", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MapRed)
                }
            }
        }

        // Fixed Bottom Bar with PDF Print Studio button
        Surface(
            color = PureWhite,
            shadowElevation = 10.dp,
            modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("প্লট + রাস্তা সর্বমোট", style = MaterialTheme.typography.labelSmall, color = MutedText)
                    val grandSqFt = totalSqFt + roadSqFt
                    Text(
                        text = "${toBengaliDigits("%.1f".format(grandSqFt))} ব.ফু. (${toBengaliDigits("%.2f".format(grandSqFt / 435.6))} শতক)",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp),
                        color = SurveyNavy,
                    )
                }
                Button(
                    onClick = onPrintPdf,
                    colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(48.dp).testTag("planning_print_studio_button"),
                ) {
                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("প্রিন্ট স্টুডিও", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun KpiSummaryCard(
    title: String,
    value: String,
    unit: String,
    icon: ImageVector,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = PureWhite,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, SubtleBorder),
        shadowElevation = 1.5.dp,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(title, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold), color = MutedText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Icon(icon, contentDescription = null, tint = valueColor, modifier = Modifier.size(16.dp))
            }
            Text(value, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 19.sp), color = valueColor, maxLines = 1)
            Text(unit, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp), color = MutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TableCell(
    text: String,
    width: androidx.compose.ui.unit.Dp,
    fontWeight: FontWeight,
    color: Color,
) {
    Text(
        text = text,
        fontSize = 12.2.sp,
        fontWeight = fontWeight,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.width(width).padding(end = 6.dp),
    )
}
