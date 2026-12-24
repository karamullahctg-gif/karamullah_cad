package com.example.ui.digitize

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.model.toBengaliDigits
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapBlueBorder
import com.example.ui.theme.MapBlueSoftBg
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapRed
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import com.example.ui.theme.SurveyNavyLight

@Composable
internal fun MapDigitizeTopHeader(
    state: MapDigitizeUiState,
    hasSheet: Boolean,
    onBack: () -> Unit,
    onSwitchPdfPage: (Int) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenGuide: () -> Unit,
    onSaveSession: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenScaleSheet: () -> Unit,
    onToggleEditMode: () -> Unit,
) {
    Surface(
        color = PureWhite,
        shadowElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(3f),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurveyNavy)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 2.dp, vertical = 5.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("digitize_ws_back"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "ফিরে যান", tint = PureWhite)
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 2.dp),
                    ) {
                        Text(
                            text = state.fileName.substringBeforeLast('.').ifBlank { "নকশা ডিজিটালাইজড" },
                            color = PureWhite,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (hasSheet) {
                                "${toBengaliDigits(state.plots.size)}টি প্লট • মোট ${MapDigitizeFormatter.formatDecimal(state.totalDecimal)} শতক"
                            } else {
                                "মৌজা নকশা নির্বাচন করুন..."
                            },
                            color = PureWhite.copy(alpha = 0.8f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (hasSheet && state.isPdfFile && state.pdfPageCount > 1) {
                        Surface(
                            color = SurveyNavyLight,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onSwitchPdfPage((state.pdfPageIndex + 1) % state.pdfPageCount) }
                                .testTag("digitize_pdf_page_chip"),
                        ) {
                            Text(
                                text = "পৃ. ${toBengaliDigits(state.pdfPageIndex + 1)}/${toBengaliDigits(state.pdfPageCount)}",
                                color = PureWhite,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                        }
                    }
                    IconButton(
                        onClick = onOpenHistory,
                        modifier = Modifier.testTag("digitize_btn_history"),
                    ) {
                        Icon(Icons.Filled.History, contentDescription = "সংরক্ষিত হিস্ট্রি", tint = PureWhite)
                    }
                    IconButton(
                        onClick = onOpenGuide,
                        modifier = Modifier.testTag("digitize_btn_help"),
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = "ব্যবহার নির্দেশিকা", tint = PureWhite)
                    }
                    if (hasSheet) {
                        IconButton(
                            onClick = onSaveSession,
                            enabled = state.plots.isNotEmpty() && !state.isScanning,
                            modifier = Modifier.testTag("digitize_save_session"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Save,
                                contentDescription = "সেশন সংরক্ষণ",
                                tint = if (state.plots.isNotEmpty() && !state.isScanning) PureWhite else PureWhite.copy(alpha = 0.35f),
                            )
                        }
                        IconButton(
                            onClick = onOpenExport,
                            modifier = Modifier.testTag("digitize_open_export"),
                        ) {
                            Icon(Icons.Filled.FileDownload, contentDescription = "এক্সপোর্ট / প্রিন্ট", tint = PureWhite)
                        }
                    }
                }
            }

            // Compact white control strip: Scale chip + segmented Digitize | Edit pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PureWhite)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = PureWhite,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.4.dp, SurveyNavy),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onOpenScaleSheet)
                        .testTag("digitize_scale_chip"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Straighten,
                            contentDescription = null,
                            tint = SurveyNavy,
                            modifier = Modifier.size(16.dp),
                        )
                        val shortScale = state.scalePreset.labelBn.substringBefore(" =").trim()
                        Text(
                            text = "স্কেল: $shortScale",
                            color = SurveyNavy,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1,
                        )
                    }
                }

                // Segmented Digitize | Edit pill switcher
                Surface(
                    color = SoftCanvasTint,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, SubtleBorder),
                ) {
                    Row(
                        modifier = Modifier.padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val digitizeSelected = !state.activeEditMode || !hasSheet
                        ModeSegmentPill(
                            icon = Icons.Filled.GridOn,
                            label = "ডিজিটালাইজ",
                            selected = digitizeSelected,
                            selectedBg = SurveyNavy,
                            enabled = true,
                            testTag = "digitize_mode_digitize",
                            onClick = { if (state.activeEditMode) onToggleEditMode() },
                        )
                        ModeSegmentPill(
                            icon = Icons.Filled.Edit,
                            label = "এডিট",
                            selected = state.activeEditMode && hasSheet,
                            selectedBg = MapRed,
                            enabled = hasSheet,
                            testTag = "digitize_toggle_edit_mode",
                            onClick = { if (hasSheet && !state.activeEditMode) onToggleEditMode() },
                        )
                    }
                }
            }
            HorizontalDivider(color = SubtleBorder.copy(alpha = 0.7f))
        }
    }
}

@Composable
internal fun MapDigitizeScaleBanner(
    scaleDisplayLabelBn: String,
    onChangeScale: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        color = Color(0xFFFFF8E1),
        border = BorderStroke(1.dp, Color(0xFFFCD34D)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "ডিফল্ট স্কেল: $scaleDisplayLabelBn — মিলিয়ে নিন",
                color = Color(0xFF78350F),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onChangeScale) {
                Text("বদলান", color = Color(0xFFB45309), fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
            TextButton(onClick = onDismiss) {
                Text("ঠিক আছে", color = SurveyNavy, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

@Composable
internal fun MapDigitizeMultiSelectBar(
    selectedCount: Int,
    onPrint: () -> Unit,
    onExportDxf: () -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit,
) {
    Surface(color = MapBlue, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "${toBengaliDigits(selectedCount)}টি নির্বাচিত",
                color = PureWhite,
                fontWeight = FontWeight.Bold,
                fontSize = 12.5.sp,
                modifier = Modifier.padding(end = 6.dp),
            )
            TextButton(onClick = onPrint) {
                Text("প্রিন্ট", color = PureWhite, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = onExportDxf) {
                Text("DXF", color = PureWhite, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = onDelete) {
                Text("মুছুন", color = Color(0xFFFFD6D6), fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = onClear) {
                Text("বাদ দিন", color = PureWhite)
            }
        }
    }
}

@Composable
internal fun MapDigitizeBottomToolbar(
    state: MapDigitizeUiState,
    hasSheet: Boolean,
    onPickFile: () -> Unit,
    vm: MapDigitizeViewModel,
) {
    Surface(
        color = PureWhite,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Leading emerald action pill matching Pantagraph "+ আরও নকশা"
            Surface(
                color = MapGreen,
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onPickFile)
                    .testTag("digitize_bottom_pick_map"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, tint = PureWhite, modifier = Modifier.size(16.dp))
                    Text(
                        text = if (hasSheet) "নতুন নকশা" else "নকশা নিন",
                        color = PureWhite,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                    )
                }
            }

            when {
                !hasSheet -> {
                    ToolbarChip(
                        icon = Icons.Filled.Palette,
                        label = "রং ও স্ক্যান সেটিং",
                        active = false,
                        testTag = "digitize_bottom_display",
                    ) { vm.setShowDisplaySheet(true) }
                }
                state.activeEditMode -> {
                    ToolbarChip(Icons.Filled.TouchApp, "সিলেক্ট", state.activeEditTool == DigitizeEditTool.SELECT) { vm.setEditTool(DigitizeEditTool.SELECT) }
                    ToolbarChip(Icons.Filled.SelectAll, "একাধিক", state.activeEditTool == DigitizeEditTool.MULTI_SELECT) { vm.setEditTool(DigitizeEditTool.MULTI_SELECT) }
                    ToolbarChip(Icons.Filled.CropFree, "টেনে বাছাই", state.activeEditTool == DigitizeEditTool.DRAG_SELECT) { vm.setEditTool(DigitizeEditTool.DRAG_SELECT) }
                    ToolbarChip(Icons.Filled.OpenWith, "পয়েন্ট সরান", state.activeEditTool == DigitizeEditTool.MOVE_POINT) { vm.setEditTool(DigitizeEditTool.MOVE_POINT) }
                    ToolbarChip(
                        icon = Icons.Filled.CenterFocusStrong,
                        label = if (state.snapEnabled) "স্ন্যাপ: চালু" else "স্ন্যাপ: বন্ধ",
                        active = state.snapEnabled,
                        activeBg = MapGreen,
                        activeBorder = MapGreen,
                        testTag = "digitize_toggle_snap",
                    ) { vm.toggleSnapEnabled() }
                    ToolbarChip(Icons.Filled.AddCircleOutline, "পয়েন্ট যোগ", state.activeEditTool == DigitizeEditTool.ADD_POINT) { vm.setEditTool(DigitizeEditTool.ADD_POINT) }
                    ToolbarChip(Icons.Filled.RemoveCircleOutline, "পয়েন্ট মুছুন", state.activeEditTool == DigitizeEditTool.DELETE_POINT) { vm.setEditTool(DigitizeEditTool.DELETE_POINT) }
                    ToolbarChip(Icons.Filled.Timeline, "লাইন", state.activeEditTool == DigitizeEditTool.DRAW_LINE) { vm.setEditTool(DigitizeEditTool.DRAW_LINE) }
                    ToolbarChip(Icons.Filled.RadioButtonUnchecked, "বৃত্ত", state.activeEditTool == DigitizeEditTool.DRAW_CIRCLE) { vm.setEditTool(DigitizeEditTool.DRAW_CIRCLE) }
                    ToolbarChip(Icons.Filled.TextFields, "নোট", state.activeEditTool == DigitizeEditTool.ADD_TEXT) { vm.setEditTool(DigitizeEditTool.ADD_TEXT) }
                    if (state.annotations.isNotEmpty()) {
                        ToolbarChip(
                            icon = Icons.Filled.DeleteOutline,
                            label = "নোট মুছুন",
                            active = false,
                            bg = Color(0xFFFFEBEE),
                            border = MapRed.copy(alpha = 0.45f),
                            contentColor = MapRed,
                        ) { vm.clearAllAnnotations() }
                    }
                    ToolbarChip(Icons.Filled.Straighten, "স্কেল দাগ", state.activeEditTool == DigitizeEditTool.SCALE_LINE) { vm.setEditTool(DigitizeEditTool.SCALE_LINE) }
                    ToolbarChip(Icons.AutoMirrored.Filled.Undo, "আনডু", false, enabled = state.canUndo) { vm.undo() }
                    ToolbarChip(Icons.AutoMirrored.Filled.Redo, "রিডু", false, enabled = state.canRedo) { vm.redo() }
                }
                else -> {
                    if (state.debugMask != null) {
                        ToolbarChip(
                            icon = Icons.Filled.Layers,
                            label = "ডিবাগ মাস্ক",
                            active = state.showDebugMask,
                            activeBg = SurveyNavy,
                            activeBorder = SurveyNavy,
                            testTag = "digitize_toggle_debug_mask",
                        ) { vm.toggleDebugMask() }
                    }
                    ToolbarChip(
                        icon = Icons.Filled.Crop,
                        label = "এরিয়া ক্রপ",
                        active = state.activeRoiNorm != null,
                        activeBg = MapGreen,
                        activeBorder = MapGreen,
                        testTag = "digitize_open_roi_crop",
                    ) { vm.openRoiSelector() }
                    ToolbarChip(Icons.Filled.FormatListNumbered, "অটো নম্বর", false) { vm.requestAutoNumberPlots() }
                    val qCount = state.reviewQueuePlots.size
                    ToolbarChip(
                        icon = Icons.Filled.WarningAmber,
                        label = if (qCount > 0) "দেখে নিন (${toBengaliDigits(qCount)})" else "দেখে নিন",
                        active = qCount > 0,
                        activeBg = MapRed,
                        activeBorder = MapRed,
                    ) { vm.openReviewQueue() }
                    ToolbarChip(Icons.Filled.Layers, "মূল স্ক্যান", state.display.showRawScan) { vm.toggleRawScan() }
                    ToolbarChip(Icons.Filled.Compare, "আগে-পরে", state.showCompareSlider) { vm.toggleCompareSlider() }
                    ToolbarChip(Icons.Filled.Tag, "নম্বর", state.display.showPlotNumbers) { vm.togglePlotNumbers() }
                    ToolbarChip(Icons.Filled.GridOn, "শতক", state.display.showAreaDecimal) { vm.toggleAreaDecimal() }
                    ToolbarChip(Icons.Filled.Straighten, "বাহুর মাপ", state.display.showEdgeLengths) { vm.toggleEdgeLengths() }
                    ToolbarChip(Icons.Filled.Palette, "রং সেটিং", false) { vm.setShowDisplaySheet(true) }
                    ToolbarChip(
                        icon = Icons.Filled.PictureAsPdf,
                        label = "প্রিন্ট স্টুডিও",
                        active = false,
                        bg = MapBlueSoftBg,
                        border = MapBlueBorder,
                        contentColor = SurveyNavy,
                    ) { vm.setShowPrintStudio(true) }
                    ToolbarChip(Icons.AutoMirrored.Filled.Undo, "আনডু", false, enabled = state.canUndo) { vm.undo() }
                    ToolbarChip(Icons.AutoMirrored.Filled.Redo, "রিডু", false, enabled = state.canRedo) { vm.redo() }
                }
            }
        }
    }
}
