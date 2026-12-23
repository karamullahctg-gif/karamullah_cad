package com.example.ui.autodag

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.ChangeHistory
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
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
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

/**
 * Single-line horizontally scrollable plot action bar (matches Pantagraph pill style
 * while freeing maximum canvas space).
 */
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
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, top = 4.dp, bottom = 4.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Active plot pill badge
                Surface(
                    color = Color(plot.colorArgb).copy(alpha = 0.14f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, Color(plot.colorArgb).copy(alpha = 0.55f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(Color(plot.colorArgb)),
                        )
                        Text(
                            text = plot.label,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = SurveyNavy,
                            maxLines = 1,
                        )
                    }
                }

                BottomActionPill(
                    label = "ফোকাস",
                    icon = Icons.Filled.CenterFocusStrong,
                    bg = MapBlueSoftBg,
                    border = MapBlueBorder,
                    contentColor = MapBlue,
                    testTag = "autodag_plot_focus",
                    onClick = onFocus,
                )
                BottomActionPill(
                    label = "দাগ বন্টন",
                    icon = Icons.Filled.GridView,
                    bg = Color(0xFFFFF3E0),
                    border = Color(0xFFFFB74D),
                    contentColor = Color(0xFFB45309),
                    testTag = "autodag_plot_planning",
                    onClick = onSendToPlanning,
                )
                BottomActionPill(
                    label = "ত্রিভুজ কর্ণ",
                    icon = Icons.Filled.ChangeHistory,
                    bg = if (plot.showDiagonals) MapBlue else PureWhite,
                    border = MapBlue,
                    contentColor = if (plot.showDiagonals) PureWhite else MapBlue,
                    testTag = "autodag_toggle_diagonals",
                    onClick = onToggleDiagonals,
                )
                BottomActionPill(
                    label = "২ বিন্দুতে ভাগ",
                    icon = Icons.Filled.ContentCut,
                    bg = if (isSplitMode) Color(0xFFD97706) else Color(0xFFFFF8E1),
                    border = Color(0xFFD97706),
                    contentColor = if (isSplitMode) PureWhite else Color(0xFFB45309),
                    testTag = "autodag_split_plot",
                    onClick = onToggleSplit,
                )
                BottomActionPill(
                    label = "+ বিন্দু যোগ",
                    icon = Icons.Filled.AddLocationAlt,
                    bg = if (isAddVertexMode) MapGreen else MapGreenSoftBg,
                    border = MapGreenBorder,
                    contentColor = if (isAddVertexMode) PureWhite else MapGreen,
                    testTag = "autodag_add_vertex",
                    onClick = onToggleAddVertex,
                )
                BottomActionPill(
                    label = "- বিন্দু বাদ",
                    icon = Icons.Filled.RemoveCircleOutline,
                    bg = if (isDeleteVertexMode) MapRed else Color(0xFFFFEBEE),
                    border = MapRed.copy(alpha = 0.55f),
                    contentColor = if (isDeleteVertexMode) PureWhite else MapRed,
                    testTag = "autodag_delete_vertex",
                    onClick = onToggleDeleteVertex,
                )
                Spacer(Modifier.width(4.dp))
            }

            IconButton(onClick = onClose, modifier = Modifier.testTag("autodag_plot_bar_close")) {
                Icon(Icons.Filled.Close, contentDescription = "বন্ধ", tint = MutedText, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/**
 * Single-line horizontally scrollable bottom action bar modeled directly after Pantagraph's
 * bottom pill strip (+ আরও নকশা / দাগ তালিকা / রিপোর্ট / প্রিন্ট / সংরক্ষণ / রিসেট).
 */
@Composable
internal fun AutoDagBottomSummaryBar(
    state: AutoDagUiState,
    onPickNewMap: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenScale: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenPlots: () -> Unit,
    onOpenReport: () -> Unit,
    onOpenPrintStudio: () -> Unit,
    onSave: () -> Unit,
    onReset: () -> Unit,
) {
    val hasSheet = state.sourceBitmap != null
    Surface(
        color = PureWhite,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .zIndex(3f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Leading emerald action pill matching Pantagraph "+ আরও নকশা"
            Surface(
                color = MapGreen,
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onPickNewMap)
                    .testTag("autodag_bottom_pick_map"),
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

            if (hasSheet) {
                BottomActionPill(
                    label = "দাগ (${AutoDagFormatter.formatNumber(state.plots.size)}) • ${AutoDagFormatter.formatDecimal(state.totalDecimal)} শতক",
                    icon = Icons.Filled.Map,
                    bg = MapBlueSoftBg,
                    border = MapBlueBorder,
                    contentColor = SurveyNavy,
                    testTag = "autodag_bottom_plots",
                    onClick = onOpenPlots,
                )
                BottomActionPill(
                    label = "রিপোর্ট",
                    icon = Icons.Filled.Assessment,
                    bg = MapGreenSoftBg,
                    border = MapGreenBorder,
                    contentColor = MapGreen,
                    testTag = "autodag_btn_report",
                    onClick = onOpenReport,
                )
                BottomActionPill(
                    label = "প্রিন্ট স্টুডিও",
                    icon = Icons.Filled.Print,
                    bg = SoftCanvasTint,
                    border = SubtleBorder,
                    contentColor = SurveyNavy,
                    testTag = "autodag_bottom_print",
                    onClick = onOpenPrintStudio,
                )
                BottomActionPill(
                    label = "সংরক্ষণ",
                    icon = Icons.Filled.BookmarkAdd,
                    bg = SoftCanvasTint,
                    border = SubtleBorder,
                    contentColor = BodyInk,
                    testTag = "autodag_bottom_save",
                    onClick = onSave,
                )
                if (state.plots.isNotEmpty() || state.tapePoints.isNotEmpty()) {
                    BottomActionPill(
                        label = "রিসেট",
                        icon = Icons.Filled.DeleteOutline,
                        bg = Color(0xFFFFEBEE),
                        border = MapRed.copy(alpha = 0.45f),
                        contentColor = MapRed,
                        testTag = "autodag_bottom_reset",
                        onClick = onReset,
                    )
                }
            } else {
                BottomActionPill(
                    label = "হিস্ট্রি (${AutoDagFormatter.formatNumber(state.historyEntries.size)})",
                    icon = Icons.Filled.History,
                    bg = MapBlueSoftBg,
                    border = MapBlueBorder,
                    contentColor = SurveyNavy,
                    testTag = "autodag_bottom_history",
                    onClick = onOpenHistory,
                )
                BottomActionPill(
                    label = "স্কেল: ${state.scalePreset.labelBn.substringBefore(" =").trim()}",
                    icon = Icons.Filled.Straighten,
                    bg = SoftCanvasTint,
                    border = SubtleBorder,
                    contentColor = BodyInk,
                    testTag = "autodag_bottom_scale",
                    onClick = onOpenScale,
                )
                BottomActionPill(
                    label = "নির্দেশিকা",
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    bg = SoftCanvasTint,
                    border = SubtleBorder,
                    contentColor = BodyInk,
                    testTag = "autodag_bottom_guide",
                    onClick = onOpenGuide,
                )
            }
        }
    }
}

@Composable
private fun BottomActionPill(
    label: String,
    icon: ImageVector,
    bg: Color,
    border: Color,
    contentColor: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, border),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(15.dp))
            Text(
                text = label,
                color = contentColor,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1,
            )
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
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MapBlueBorder),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "বিন্দু: ${AutoDagFormatter.formatNumber(pointCount)}",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = SurveyNavy,
                maxLines = 1,
            )
            if (pointCount > 0) {
                Surface(
                    color = MapBlueSoftBg,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(50)).clickable(onClick = onUndoPoint),
                ) {
                    Text("মুছুন", color = MapBlue, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                }
                Surface(
                    color = Color(0xFFFFEBEE),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(50)).clickable(onClick = onClear),
                ) {
                    Text("বাতিল", color = MapRed, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                }
            }
            Surface(
                color = if (pointCount >= 3) MapGreen else MutedText.copy(alpha = 0.4f),
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .clickable(enabled = pointCount >= 3, onClick = onFinish),
            ) {
                Text(
                    "দাগ সম্পন্ন",
                    color = PureWhite,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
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
