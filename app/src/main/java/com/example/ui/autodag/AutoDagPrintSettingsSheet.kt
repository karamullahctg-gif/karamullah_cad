package com.example.ui.autodag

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapBlueSoftBg
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

/**
 * 4-tab CAD Print Studio Settings Bottom Sheet:
 * 0 = টেমপ্লেট (8 templates + 3 page sizes/orientations)
 * 1 = হেডার (institution, title, mouza, JL, khatian, upazila/district, owner, scale grid)
 * 2 = বডি + মাপ (halo, edge lengths, labels, corner dots, CAD ruler border, mini table, sliders)
 * 3 = ফুটার (surveyor name, note, dual signature blocks)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AutoDagPrintSettingsSheet(
    state: AutoDagUiState,
    initialTab: Int = 0,
    onUpdatePrintSettings: ((AutoDagPrintSettings) -> AutoDagPrintSettings) -> Unit,
    onUpdateMetadata: (title: String, mouza: String, owner: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeTab by remember { mutableIntStateOf(initialTab.coerceIn(0, 3)) }
    val ps = state.printSettings
    val tabs = listOf("টেমপ্লেট", "হেডার", "বডি + মাপ", "ফুটার")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PureWhite,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .heightIn(max = 620.dp)
                .padding(bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(color = MapGreenSoftBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Tune, contentDescription = null, tint = MapGreen, modifier = Modifier.size(22.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("প্রিন্ট স্টুডিও সেটিংস", fontWeight = FontWeight.Bold, fontSize = 16.5.sp, color = SurveyNavy)
                    Text(
                        "${ps.template.labelBn} • ${ps.pageSize.labelBn}",
                        fontSize = 12.sp,
                        color = MutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "বন্ধ করুন", tint = MutedText)
                }
            }

            ScrollableTabRow(
                selectedTabIndex = activeTab,
                containerColor = PureWhite,
                contentColor = SurveyNavy,
                edgePadding = 12.dp,
            ) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = activeTab == idx,
                        onClick = { activeTab = idx },
                        text = {
                            Text(
                                text = title,
                                fontWeight = if (activeTab == idx) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.sp,
                                maxLines = 1,
                            )
                        },
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (activeTab) {
                    0 -> TemplateTabContent(ps, onUpdatePrintSettings)
                    1 -> HeaderTabContent(state, ps, onUpdatePrintSettings, onUpdateMetadata)
                    2 -> BodyAndMeasureTabContent(ps, onUpdatePrintSettings)
                    else -> FooterTabContent(ps, onUpdatePrintSettings)
                }
            }

            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = MapGreen),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(48.dp),
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = PureWhite, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("প্রয়োগ সম্পন্ন", color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun TemplateTabContent(
    ps: AutoDagPrintSettings,
    onUpdate: ((AutoDagPrintSettings) -> AutoDagPrintSettings) -> Unit,
) {
    Text("পৃষ্ঠার সাইজ ও দিকনির্দেশনা", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = SurveyNavy)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AutoDagPageSize.entries.forEach { size ->
            val selected = ps.pageSize == size
            Surface(
                color = if (selected) MapBlueSoftBg else SoftCanvasTint,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) MapBlue else SubtleBorder),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onUpdate { it.copy(pageSize = size) } },
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(size.shortLabelBn, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = if (selected) MapBlue else SurveyNavy, maxLines = 1)
                    Text(size.dimLabelBn, fontSize = 9.5.sp, color = MutedText, maxLines = 1)
                }
            }
        }
    }

    Text("নকশা ঘোরানো (Rotation)", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = SurveyNavy)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0 to "০°", 90 to "৯০°", 180 to "১৮০°", 270 to "২৭০°").forEach { (deg, lbl) ->
            val selected = ((ps.mapRotationDeg % 360) + 360) % 360 == deg
            Surface(
                color = if (selected) MapGreenSoftBg else SoftCanvasTint,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) MapGreen else SubtleBorder),
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onUpdate { it.copy(mapRotationDeg = deg) } },
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                    Text(
                        text = lbl,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = if (selected) MapGreen else SurveyNavy,
                    )
                }
            }
        }
    }

    Text("৮টি প্রফেশনাল CAD টেমপ্লেট", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = SurveyNavy)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AutoDagCadTemplate.entries.chunked(2).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { tpl ->
                    val selected = ps.template == tpl
                    Surface(
                        color = if (selected) tpl.softBgColor else PureWhite,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) tpl.primaryColor else SubtleBorder),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onUpdate { it.copy(template = tpl) } },
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(Modifier.size(16.dp).clip(CircleShape).background(tpl.primaryColor))
                                    Box(Modifier.size(16.dp).clip(CircleShape).background(tpl.accentColor))
                                    Box(Modifier.size(16.dp).clip(CircleShape).background(tpl.footerBgColor))
                                }
                                if (selected) {
                                    Icon(Icons.Filled.Check, contentDescription = null, tint = tpl.primaryColor, modifier = Modifier.size(16.dp))
                                }
                            }
                            Text(
                                tpl.labelBn,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                color = tpl.primaryColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(tpl.subtitleBn, fontSize = 10.sp, color = MutedText, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderTabContent(
    state: AutoDagUiState,
    ps: AutoDagPrintSettings,
    onUpdate: ((AutoDagPrintSettings) -> AutoDagPrintSettings) -> Unit,
    onUpdateMetadata: (title: String, mouza: String, owner: String) -> Unit,
) {
    OutlinedTextField(
        value = ps.institutionName,
        onValueChange = { v -> onUpdate { it.copy(institutionName = v) } },
        label = { Text("প্রতিষ্ঠান / অফিসের নাম") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = ps.reportTitle.ifEmpty { state.sessionTitle },
        onValueChange = { v ->
            onUpdate { it.copy(reportTitle = v) }
            onUpdateMetadata(v, state.mouzaName, state.ownerName)
        },
        label = { Text("রিপোর্টের শিরোনাম") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = state.mouzaName,
            onValueChange = { v -> onUpdateMetadata(state.sessionTitle, v, state.ownerName) },
            label = { Text("মৌজার নাম") },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = ps.jlNo,
            onValueChange = { v -> onUpdate { it.copy(jlNo = v) } },
            label = { Text("জে.এল নং") },
            singleLine = true,
            modifier = Modifier.weight(0.7f),
        )
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = ps.khatianNo,
            onValueChange = { v -> onUpdate { it.copy(khatianNo = v) } },
            label = { Text("খতিয়ান নং") },
            singleLine = true,
            modifier = Modifier.weight(0.8f),
        )
        OutlinedTextField(
            value = state.ownerName,
            onValueChange = { v -> onUpdateMetadata(state.sessionTitle, state.mouzaName, v) },
            label = { Text("মালিকের নাম") },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
    }
    OutlinedTextField(
        value = ps.upazilaDistrict,
        onValueChange = { v -> onUpdate { it.copy(upazilaDistrict = v) } },
        label = { Text("উপজেলা / জেলা") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    PrintToggleRow(
        title = "স্কেল গ্রিড দেখান",
        subtitle = "নকশার ওপর হালকা CAD ড্রাফটিং গ্রিড",
        checked = ps.showScaleGrid,
        onCheckedChange = { c -> onUpdate { it.copy(showScaleGrid = c) } },
    )
}

@Composable
private fun BodyAndMeasureTabContent(
    ps: AutoDagPrintSettings,
    onUpdate: ((AutoDagPrintSettings) -> AutoDagPrintSettings) -> Unit,
) {
    Text("নকশার প্রদর্শনী অপশন", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = SurveyNavy)
    PrintToggleRow("সাদা হ্যালো আউটলাইন", "মাপের লেখা স্পষ্ট রাখতে সাদা বর্ডার", ps.showHaloOutline) { c ->
        onUpdate { it.copy(showHaloOutline = c) }
    }
    PrintToggleRow("বাহুর মাপ দেখান", "প্রতিটি দাগের বাহুর দৈর্ঘ্য", ps.showEdgeLengths) { c ->
        onUpdate { it.copy(showEdgeLengths = c) }
    }
    PrintToggleRow("দাগ ও শতক লেবেল", "দাগের মাঝে নম্বর ও ক্ষেত্রফল", ps.showPlotLabels) { c ->
        onUpdate { it.copy(showPlotLabels = c) }
    }
    PrintToggleRow("কোণার ডট দেখান", "প্রতিটি সীমানা বিন্দু চিহ্নিত করুন", ps.showCornerDots) { c ->
        onUpdate { it.copy(showCornerDots = c) }
    }
    PrintToggleRow("CAD রুলার বর্ডার", "চারপাশে প্রফেশনাল গ্র্যাডুয়েটেড ফ্রেম", ps.showCadRulerBorder) { c ->
        onUpdate { it.copy(showCadRulerBorder = c) }
    }
    PrintToggleRow("মিনি টেবিল দেখান", "প্রথম পৃষ্ঠায় সংক্ষিপ্ত দাগের তালিকা", ps.showMiniTable) { c ->
        onUpdate { it.copy(showMiniTable = c, showLegendTable = c) }
    }
    PrintToggleRow("ত্রিভুজ কর্ণ রেখা", "প্রিন্টে দাগের ভেতরের কর্ণ দেখান", ps.showDiagonals) { c ->
        onUpdate { it.copy(showDiagonals = c) }
    }
    PrintToggleRow("উত্তর দিক চিহ্ন", "কম্পাস তীর চিহ্ন (N/উ)", ps.showNorthArrow) { c ->
        onUpdate { it.copy(showNorthArrow = c) }
    }
    PrintToggleRow("স্কেল বার দেখান", "নকশার নিচে গ্রাফিক স্কেল বার", ps.showScaleBar) { c ->
        onUpdate { it.copy(showScaleBar = c) }
    }
    PrintToggleRow("শুধু চিহ্নিত দাগে ক্রপ", "বড় নকশা থেকে শুধু কাজের অংশ ফোকাস", ps.cropToPlots) { c ->
        onUpdate { it.copy(cropToPlots = c) }
    }

    PrintSliderRow(
        label = "লেখার সাইজ",
        valueText = "${AutoDagFormatter.formatNumber(ps.textSizePercent.toInt())}%",
        value = ps.textSizePercent,
        valueRange = 65f..160f,
        color = MapBlue,
        onValueChange = { v -> onUpdate { it.copy(textSizePercent = v) } },
    )
    PrintSliderRow(
        label = "দাগের পুরুত্ব",
        valueText = "${AutoDagFormatter.formatNumber(ps.lineWidthPercent.toInt())}%",
        value = ps.lineWidthPercent,
        valueRange = 50f..200f,
        color = MapGreen,
        onValueChange = { v -> onUpdate { it.copy(lineWidthPercent = v) } },
    )
    PrintSliderRow(
        label = "ভেতরের রঙের স্বচ্ছতা",
        valueText = "${AutoDagFormatter.formatNumber(ps.fillAlphaPercent.toInt())}%",
        value = ps.fillAlphaPercent,
        valueRange = 0f..60f,
        color = Color(0xFFD97706),
        onValueChange = { v -> onUpdate { it.copy(fillAlphaPercent = v) } },
    )
}

@Composable
private fun FooterTabContent(
    ps: AutoDagPrintSettings,
    onUpdate: ((AutoDagPrintSettings) -> AutoDagPrintSettings) -> Unit,
) {
    OutlinedTextField(
        value = ps.surveyorName,
        onValueChange = { v -> onUpdate { it.copy(surveyorName = v) } },
        label = { Text("সার্ভেয়ার / আমিনের নাম ও পদবী") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = ps.reportNote,
        onValueChange = { v -> onUpdate { it.copy(reportNote = v) } },
        label = { Text("মন্তব্য / ফুটার নোট") },
        minLines = 2,
        maxLines = 4,
        modifier = Modifier.fillMaxWidth(),
    )
    PrintToggleRow(
        title = "স্বাক্ষর ব্লক দেখান",
        subtitle = "সার্ভেয়ার ও মালিক/সাক্ষীর স্বাক্ষরের স্থান",
        checked = ps.showSignatures,
        onCheckedChange = { c -> onUpdate { it.copy(showSignatures = c) } },
    )
}

@Composable
private fun PrintToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Surface(
        color = SoftCanvasTint,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = BodyInk)
                Text(subtitle, fontSize = 10.5.sp, color = MutedText)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(checkedTrackColor = MapGreen, checkedThumbColor = PureWhite),
            )
        }
    }
}

@Composable
private fun PrintSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    color: Color,
    onValueChange: (Float) -> Unit,
) {
    Surface(
        color = SoftCanvasTint,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(label, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = SurveyNavy)
                Surface(color = color.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp)) {
                    Text(
                        valueText,
                        color = color,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            Slider(
                value = value,
                onValueChange = onValueChange,
                valueRange = valueRange,
                colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color),
            )
        }
    }
}
