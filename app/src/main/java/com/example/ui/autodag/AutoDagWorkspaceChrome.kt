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
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.ui.theme.BodyInk
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

@Composable
internal fun AutoDagTopHeader(
    state: AutoDagUiState,
    onBack: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenScale: () -> Unit,
    onSelectTool: (AutoDagToolMode) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onPickNewMap: () -> Unit,
    onToggleMenu: (Boolean) -> Unit,
    onOpenPrintStudio: () -> Unit,
    onSharePdf: () -> Unit,
    onShareCsv: () -> Unit,
    onSave: () -> Unit,
    onOpenGuide: () -> Unit,
    onReset: () -> Unit,
    onToggleSnap: () -> Unit = {},
) {
    val hasSheet = state.sourceBitmap != null
    Surface(
        color = PureWhite,
        shadowElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(3f),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Pantagraph-style deep SurveyNavy top bar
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
                    IconButton(onClick = onBack, modifier = Modifier.testTag("autodag_ws_back")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "ফিরে যান",
                            tint = PureWhite,
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 2.dp),
                    ) {
                        Text(
                            text = "নকশায় অটো দাগ",
                            color = PureWhite,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val sub = if (hasSheet) {
                            "${state.fileName.ifBlank { state.sessionTitle }} • ১:${AutoDagFormatter.formatNumber(state.effectiveRfDenominator)}"
                        } else {
                            "মৌজা নকশা নির্বাচন করুন..."
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(
                                text = sub,
                                color = PureWhite.copy(alpha = 0.8f),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (hasSheet) {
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
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = onOpenHistory,
                        modifier = Modifier.testTag("autodag_btn_history"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = "সংরক্ষিত হিস্ট্রি",
                            tint = PureWhite,
                        )
                    }

                    if (hasSheet) {
                        IconButton(onClick = onUndo, enabled = state.canUndo) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Undo,
                                contentDescription = "Undo",
                                tint = if (state.canUndo) PureWhite else PureWhite.copy(alpha = 0.35f),
                            )
                        }
                        IconButton(onClick = onRedo, enabled = state.canRedo) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Redo,
                                contentDescription = "Redo",
                                tint = if (state.canRedo) PureWhite else PureWhite.copy(alpha = 0.35f),
                            )
                        }
                    } else {
                        IconButton(
                            onClick = onOpenGuide,
                            modifier = Modifier.testTag("autodag_btn_help"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                                contentDescription = "ব্যবহার নির্দেশিকা",
                                tint = PureWhite,
                            )
                        }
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
                                text = { Text("নতুন নকশা নিন", fontWeight = FontWeight.SemiBold) },
                                leadingIcon = { Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = MapGreen) },
                                onClick = { onToggleMenu(false); onPickNewMap() },
                            )
                            DropdownMenuItem(
                                text = { Text("হিস্ট্রিতে সংরক্ষণ", fontWeight = FontWeight.Medium) },
                                leadingIcon = { Icon(Icons.Filled.BookmarkAdd, contentDescription = null, tint = SurveyNavy) },
                                enabled = hasSheet,
                                onClick = { onToggleMenu(false); onSave() },
                            )
                            DropdownMenuItem(
                                text = { Text("প্রিন্ট স্টুডিও (CAD PDF)", fontWeight = FontWeight.SemiBold) },
                                leadingIcon = { Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = MapGreen) },
                                enabled = hasSheet,
                                onClick = { onToggleMenu(false); onOpenPrintStudio() },
                            )
                            DropdownMenuItem(
                                text = { Text("দ্রুত PDF শেয়ার", fontWeight = FontWeight.Medium) },
                                leadingIcon = { Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = SurveyNavy) },
                                enabled = hasSheet,
                                onClick = { onToggleMenu(false); onSharePdf() },
                            )
                            DropdownMenuItem(
                                text = { Text("CSV / এক্সেল রিপোর্ট শেয়ার", fontWeight = FontWeight.Medium) },
                                leadingIcon = { Icon(Icons.Filled.TableChart, contentDescription = null, tint = MapBlue) },
                                enabled = hasSheet && state.plots.isNotEmpty(),
                                onClick = { onToggleMenu(false); onShareCsv() },
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("ব্যবহার নির্দেশিকা", fontWeight = FontWeight.Medium) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = SurveyNavy) },
                                onClick = { onToggleMenu(false); onOpenGuide() },
                            )
                            if (hasSheet) {
                                DropdownMenuItem(
                                    text = { Text("সব দাগ রিসেট", color = MapRed, fontWeight = FontWeight.SemiBold) },
                                    leadingIcon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = MapRed) },
                                    enabled = state.plots.isNotEmpty() || state.tapePoints.isNotEmpty(),
                                    onClick = { onToggleMenu(false); onReset() },
                                )
                            }
                        }
                    }
                }
            }

            // Pantagraph-style compact single-line control strip (Scale chip + scrollable Tool Pills)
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
                        .clickable(onClick = onOpenScale)
                        .testTag("autodag_scale_chip"),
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

                AutoDagModeBar(
                    activeTool = state.activeTool,
                    enabled = hasSheet,
                    onSelect = onSelectTool,
                )

                val snapOn = state.displaySettings.enableMagneticSnap
                Surface(
                    color = if (snapOn) MapGreen else SoftCanvasTint,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.2.dp, if (snapOn) MapGreen else SubtleBorder),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = hasSheet, onClick = onToggleSnap)
                        .testTag("autodag_snap_toggle"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.NearMe,
                            contentDescription = null,
                            tint = when {
                                snapOn -> PureWhite
                                hasSheet -> MutedText
                                else -> MutedText.copy(alpha = 0.45f)
                            },
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = if (snapOn) "স্ন্যাপ: চালু" else "স্ন্যাপ: বন্ধ",
                            color = when {
                                snapOn -> PureWhite
                                hasSheet -> BodyInk
                                else -> MutedText.copy(alpha = 0.5f)
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
            HorizontalDivider(color = SubtleBorder.copy(alpha = 0.7f))
        }
    }
}

@Composable
internal fun AutoDagModeBar(
    activeTool: AutoDagToolMode,
    enabled: Boolean = true,
    onSelect: (AutoDagToolMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = SoftCanvasTint,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AutoDagToolMode.entries.forEach { mode ->
                val selected = enabled && mode == activeTool
                val icon = when (mode) {
                    AutoDagToolMode.AUTO_FILL -> Icons.Filled.AutoFixHigh
                    AutoDagToolMode.MANUAL_DRAW -> Icons.Filled.Create
                    AutoDagToolMode.TAPE -> Icons.Filled.Straighten
                    AutoDagToolMode.SCALE_LINE -> Icons.Filled.Tune
                    AutoDagToolMode.PAN -> Icons.Filled.PanTool
                }
                Surface(
                    color = if (selected) SurveyNavy else Color.Transparent,
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(9.dp))
                        .clickable(enabled = enabled) { onSelect(mode) }
                        .testTag("autodag_mode_${mode.name.lowercase()}"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = when {
                                selected -> PureWhite
                                enabled -> MutedText
                                else -> MutedText.copy(alpha = 0.45f)
                            },
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = mode.labelBn,
                            color = when {
                                selected -> PureWhite
                                enabled -> BodyInk
                                else -> MutedText.copy(alpha = 0.5f)
                            },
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
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Surface(
        color = PureWhite.copy(alpha = if (enabled) 0.96f else 0.78f),
        shape = CircleShape,
        shadowElevation = if (enabled) 4.dp else 2.dp,
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag),
    ) {
        Box(
            modifier = Modifier.size(40.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = desc,
                tint = if (enabled) tint else tint.copy(alpha = 0.35f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
