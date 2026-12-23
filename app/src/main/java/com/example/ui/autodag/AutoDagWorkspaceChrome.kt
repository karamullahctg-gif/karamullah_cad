package com.example.ui.autodag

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.ChangeHistory
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import com.example.ui.theme.BodyInk
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapBlueBorder
import com.example.ui.theme.MapBlueSoftBg
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenBorder
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

@Composable
internal fun AutoDagTopHeader(
    state: AutoDagUiState,
    onBack: () -> Unit,
    onOpenScale: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onOpenPlots: () -> Unit,
    onToggleMenu: (Boolean) -> Unit,
    onOpenPrintStudio: () -> Unit,
    onSharePdf: () -> Unit,
    onShareCsv: () -> Unit,
    onSave: () -> Unit,
    onOpenGuide: () -> Unit,
    onReset: () -> Unit,
) {
    Surface(color = SurveyNavy, shadowElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 2.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("autodag_ws_back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "ফিরে যান", tint = PureWhite)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenScale)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = "অটো দাগ",
                        color = PureWhite,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val isManualCalibrated = kotlin.math.abs(state.pxPerChain - state.baselinePxPerChain) > 0.5f
                    val badgeText = when {
                        state.isScaleAutoFromPdf -> "PDF অটো"
                        isManualCalibrated -> "ক্যালিব্রেটেড"
                        else -> "ম্যানুয়াল"
                    }
                    val badgeColor = when {
                        state.isScaleAutoFromPdf -> MapGreen
                        isManualCalibrated -> MapBlue
                        else -> Color(0xFFD97706)
                    }
                    Surface(color = badgeColor, shape = RoundedCornerShape(50)) {
                        Text(
                            text = badgeText,
                            color = PureWhite,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val cleanScaleLabel = state.scalePreset.labelBn.substringBefore(" (")
                    Text(
                        text = "১:${AutoDagFormatter.formatNumber(state.effectiveRfDenominator)} • $cleanScaleLabel",
                        color = PureWhite.copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(
                        Icons.Filled.KeyboardArrowDown,
                        contentDescription = null,
                        tint = PureWhite.copy(alpha = 0.85f),
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            IconButton(onClick = onUndo, enabled = state.canUndo) {
                Icon(
                    Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "Undo",
                    tint = if (state.canUndo) PureWhite else PureWhite.copy(alpha = 0.35f),
                )
            }
            IconButton(onClick = onRedo, enabled = state.canRedo) {
                Icon(
                    Icons.AutoMirrored.Filled.Redo,
                    contentDescription = "Redo",
                    tint = if (state.canRedo) PureWhite else PureWhite.copy(alpha = 0.35f),
                )
            }
            IconButton(onClick = onOpenPlots, modifier = Modifier.testTag("autodag_btn_plots_list")) {
                Icon(Icons.Filled.Map, contentDescription = "দাগের তালিকা", tint = Color(0xFFFBBF24))
            }
            Box {
                IconButton(
                    onClick = { onToggleMenu(true) },
                    modifier = Modifier.testTag("autodag_btn_more_menu"),
                ) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "আরো অপশন", tint = PureWhite)
                }
                DropdownMenu(
                    expanded = state.showOverflowMenu,
                    onDismissRequest = { onToggleMenu(false) },
                ) {
                    DropdownMenuItem(
                        text = { Text("হিস্ট্রিতে সংরক্ষণ", fontWeight = FontWeight.Medium) },
                        leadingIcon = { Icon(Icons.Filled.BookmarkAdd, contentDescription = null, tint = SurveyNavy) },
                        onClick = { onToggleMenu(false); onSave() },
                    )
                    DropdownMenuItem(
                        text = { Text("প্রিন্ট স্টুডিও (CAD PDF)", fontWeight = FontWeight.SemiBold) },
                        leadingIcon = { Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = MapGreen) },
                        onClick = { onToggleMenu(false); onOpenPrintStudio() },
                    )
                    DropdownMenuItem(
                        text = { Text("দ্রুত PDF শেয়ার", fontWeight = FontWeight.Medium) },
                        leadingIcon = { Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = SurveyNavy) },
                        onClick = { onToggleMenu(false); onSharePdf() },
                    )
                    DropdownMenuItem(
                        text = { Text("CSV / এক্সেল রিপোর্ট শেয়ার", fontWeight = FontWeight.Medium) },
                        leadingIcon = { Icon(Icons.Filled.TableChart, contentDescription = null, tint = MapBlue) },
                        onClick = { onToggleMenu(false); onShareCsv() },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("ব্যবহার নির্দেশিকা", fontWeight = FontWeight.Medium) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = SurveyNavy) },
                        onClick = { onToggleMenu(false); onOpenGuide() },
                    )
                    DropdownMenuItem(
                        text = { Text("সব দাগ রিসেট", color = MapRed, fontWeight = FontWeight.SemiBold) },
                        leadingIcon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = MapRed) },
                        onClick = { onToggleMenu(false); onReset() },
                    )
                }
            }
        }
    }
}

@Composable
internal fun AutoDagModeBar(
    activeTool: AutoDagToolMode,
    onSelect: (AutoDagToolMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = PureWhite.copy(alpha = 0.96f),
        shape = RoundedCornerShape(50),
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AutoDagToolMode.entries.forEach { mode ->
                val selected = mode == activeTool
                val icon = when (mode) {
                    AutoDagToolMode.AUTO_FILL -> Icons.Filled.AutoFixHigh
                    AutoDagToolMode.MANUAL_DRAW -> Icons.Filled.Create
                    AutoDagToolMode.TAPE -> Icons.Filled.Straighten
                    AutoDagToolMode.SCALE_LINE -> Icons.Filled.Tune
                    AutoDagToolMode.PAN -> Icons.Filled.PanTool
                }
                Surface(
                    color = if (selected) SurveyNavy else Color.Transparent,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .clickable { onSelect(mode) }
                        .testTag("autodag_mode_${mode.name.lowercase()}"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (selected) PureWhite else MutedText,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = mode.labelBn,
                            color = if (selected) PureWhite else BodyInk,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun FloatingCircleAction(
    icon: ImageVector,
    tint: Color,
    desc: String,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        color = PureWhite.copy(alpha = 0.96f),
        shape = CircleShape,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Box(
            modifier = Modifier.size(40.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = desc, tint = tint, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
internal fun AutoDagSelectedPlotBar(
    plot: AutoDagPlot,
    isAddVertexMode: Boolean,
    isDeleteVertexMode: Boolean,
    isSplitMode: Boolean,
    onFocus: () -> Unit,
    onSendToPlanning: () -> Unit,
    onToggleDiagonals: () -> Unit,
    onToggleSplit: () -> Unit,
    onToggleAddVertex: () -> Unit,
    onToggleDeleteVertex: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = PureWhite,
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(top = 6.dp, bottom = 6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(Color(plot.colorArgb))
                )
                Text(
                    text = plot.label,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    color = SurveyNavy,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    color = MapBlueSoftBg,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MapBlueBorder),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onFocus)
                        .testTag("autodag_plot_focus"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Filled.CenterFocusStrong, contentDescription = null, tint = MapBlue, modifier = Modifier.size(15.dp))
                        Text("ফোকাস", color = MapBlue, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
                Surface(
                    color = Color(0xFFFFF3E0),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFFFB74D)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onSendToPlanning)
                        .testTag("autodag_plot_planning"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Filled.GridView, contentDescription = null, tint = Color(0xFFD97706), modifier = Modifier.size(15.dp))
                        Text("দাগ বন্টন", color = Color(0xFFB45309), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = "বন্ধ", tint = MutedText, modifier = Modifier.size(18.dp))
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Spacer(modifier = Modifier.width(4.dp))
                Surface(
                    color = if (plot.showDiagonals) MapBlue else PureWhite,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MapBlue),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onToggleDiagonals)
                        .testTag("autodag_toggle_diagonals"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            Icons.Filled.ChangeHistory,
                            contentDescription = null,
                            tint = if (plot.showDiagonals) PureWhite else MapBlue,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            "ত্রিভুজ কর্ণ",
                            color = if (plot.showDiagonals) PureWhite else MapBlue,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                        )
                    }
                }
                Surface(
                    color = if (isSplitMode) Color(0xFFD97706) else Color(0xFFFFF8E1),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFD97706)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onToggleSplit)
                        .testTag("autodag_split_plot"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            Icons.Filled.ContentCut,
                            contentDescription = null,
                            tint = if (isSplitMode) PureWhite else Color(0xFFB45309),
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            "২ বিন্দুতে ভাগ",
                            color = if (isSplitMode) PureWhite else Color(0xFFB45309),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                        )
                    }
                }
                Surface(
                    color = if (isAddVertexMode) MapGreen else MapGreenSoftBg,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MapGreenBorder),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onToggleAddVertex)
                        .testTag("autodag_add_vertex"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            Icons.Filled.AddLocationAlt,
                            contentDescription = null,
                            tint = if (isAddVertexMode) PureWhite else MapGreen,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            "+ বিন্দু যোগ",
                            color = if (isAddVertexMode) PureWhite else MapGreen,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                        )
                    }
                }
                Surface(
                    color = if (isDeleteVertexMode) MapRed else Color(0xFFFFEBEE),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MapRed.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onToggleDeleteVertex)
                        .testTag("autodag_delete_vertex"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            Icons.Filled.RemoveCircleOutline,
                            contentDescription = null,
                            tint = if (isDeleteVertexMode) PureWhite else MapRed,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            "- বিন্দু বাদ",
                            color = if (isDeleteVertexMode) PureWhite else MapRed,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))
            }
        }
    }
}

@Composable
internal fun AutoDagBottomSummaryBar(
    state: AutoDagUiState,
    onOpenPlots: () -> Unit,
    onOpenReport: () -> Unit,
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
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenPlots)
                    .padding(vertical = 2.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "চিহ্নিত দাগ (${AutoDagFormatter.formatNumber(state.plots.size)}টি)",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MutedText,
                    )
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = MutedText, modifier = Modifier.size(16.dp))
                }
                Text(
                    text = "মোট: ${AutoDagFormatter.formatArea(state.totalSqFeet, state.displaySettings.areaUnit)}",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = SurveyNavy,
                )
                Text(
                    text = "শতক: ${AutoDagFormatter.formatDecimal(state.totalDecimal)} • কাঠা: ${AutoDagFormatter.formatKatha(state.totalKatha)} • বর্গফুট: ${AutoDagFormatter.formatSqFt(state.totalSqFeet)}",
                    fontSize = 10.5.sp,
                    color = MutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                color = MapGreen,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenReport)
                    .testTag("autodag_btn_report"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("বিস্তারিত রিপোর্ট", color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = PureWhite, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
internal fun AutoDagPageChip(
    pageIndex: Int,
    pageCount: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    Surface(
        color = PureWhite.copy(alpha = 0.96f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, SubtleBorder),
        shadowElevation = 2.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        ) {
            IconButton(onClick = onPrev, enabled = pageIndex > 0) {
                Icon(Icons.Filled.Remove, contentDescription = "আগের পৃষ্ঠা", modifier = Modifier.size(16.dp))
            }
            Text(
                text = "পৃষ্ঠা ${AutoDagFormatter.formatNumber(pageIndex + 1)}/${AutoDagFormatter.formatNumber(pageCount)}",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = SurveyNavy,
            )
            IconButton(onClick = onNext, enabled = pageIndex < pageCount - 1) {
                Icon(Icons.Filled.Add, contentDescription = "পরের পৃষ্ঠা", modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
internal fun AutoDagManualDrawBar(
    pointCount: Int,
    onUndoPoint: () -> Unit,
    onClear: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = PureWhite,
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MapBlueBorder),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "বিন্দু: ${AutoDagFormatter.formatNumber(pointCount)}",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = SurveyNavy,
                modifier = Modifier.weight(1f),
            )
            if (pointCount > 0) {
                Surface(
                    color = MapBlueSoftBg,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(10.dp)).clickable(onClick = onUndoPoint),
                ) {
                    Text("মুছুন", color = MapBlue, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
                }
                Surface(
                    color = Color(0xFFFFEBEE),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClear),
                ) {
                    Text("বাতিল", color = MapRed, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
                }
            }
            Surface(
                color = if (pointCount >= 3) MapGreen else MutedText.copy(alpha = 0.4f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = pointCount >= 3, onClick = onFinish),
            ) {
                Text(
                    "দাগ সম্পন্ন",
                    color = PureWhite,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
internal fun AutoDagZoomHdPill(
    zoomPercent: Int,
    hdTile: AutoDagHdTile?,
    isRenderingHdTile: Boolean,
    onFitSheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = PureWhite.copy(alpha = 0.94f),
        shape = RoundedCornerShape(50),
        shadowElevation = 3.dp,
        border = BorderStroke(1.dp, if (hdTile != null) Color(0xFF00A66C).copy(alpha = 0.45f) else SubtleBorder),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onFitSheet),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.FitScreen, contentDescription = "পুরো নকশা", tint = SurveyNavy, modifier = Modifier.size(14.dp))
            Text(
                text = " ${AutoDagFormatter.formatNumber(zoomPercent)}%",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = SurveyNavy,
            )
            if (hdTile != null) {
                val dpiText = if (hdTile.effectiveDpi > 0) {
                    " • HD ${AutoDagFormatter.formatNumber(hdTile.effectiveDpi)} DPI"
                } else {
                    " • HD"
                }
                Text(
                    text = dpiText,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF008F63),
                )
            } else if (isRenderingHdTile) {
                Text(
                    text = " • HD লোড...",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF0284C7),
                )
            }
        }
    }
}
