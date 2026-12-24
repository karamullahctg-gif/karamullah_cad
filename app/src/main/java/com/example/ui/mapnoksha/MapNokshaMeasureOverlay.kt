package com.example.ui.mapnoksha

import com.example.ui.common.MeasureTool
import com.example.ui.common.GeoAreaCalculator
import com.example.ui.common.DistanceUnit
import com.example.ui.common.AreaUnit
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Architecture
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ChangeHistory
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Opacity
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Pentagon
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.example.ui.theme.PureWhite
import kotlin.math.roundToInt

private val DarkChromeBg = Color(0xEC16212E)
private val DarkChromeBorder = Color(0xFF334457)
private val AccentEmerald = Color(0xFF00C878)
private val AccentGold = Color(0xFFFFC107)
private val AccentSky = Color(0xFF42A5F5)

/**
 * Top floating dark pill toolbars for Measure mode (matching reference screenshots 1, 2, 3).
 */
@Composable
fun MeasureTopFloatingBar(
    state: MapNokshaUiState,
    onSelectTool: (MeasureTool) -> Unit,
    onSelectUnit: (DistanceUnit) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleOpacityPopup: () -> Unit,
    onBlendRatioChanged: (Float) -> Unit,
    onOpenExport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showUnitMenu by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.padding(start = 12.dp, top = 12.dp, end = 66.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Row 1: দাগ পরিমাপ | ফিতা মাপ | প্যান/জুম
        Surface(
            color = DarkChromeBg,
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, DarkChromeBorder),
            shadowElevation = 6.dp,
        ) {
            Row(
                modifier = Modifier.padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MeasureModeChip(
                    selected = state.measureTool == MeasureTool.PLOT_AREA,
                    icon = Icons.Filled.Pentagon,
                    label = "দাগ পরিমাপ",
                    accentColor = AccentEmerald,
                    onClick = { onSelectTool(MeasureTool.PLOT_AREA) },
                    testTag = "measure_tool_plot",
                )
                MeasureModeChip(
                    selected = state.measureTool == MeasureTool.TAPE_DISTANCE,
                    icon = Icons.Filled.Straighten,
                    label = "ফিতা মাপ",
                    accentColor = AccentGold,
                    onClick = { onSelectTool(MeasureTool.TAPE_DISTANCE) },
                    testTag = "measure_tool_tape",
                )
                MeasureModeChip(
                    selected = state.measureTool == MeasureTool.PAN_ZOOM,
                    icon = Icons.Filled.PanTool,
                    label = "প্যান/জুম",
                    accentColor = AccentEmerald,
                    onClick = { onSelectTool(MeasureTool.PAN_ZOOM) },
                    testTag = "measure_tool_pan",
                )
            }
        }

        // Row 2: ফুট ▾ | Undo Redo | স্বচ্ছতা | এক্সপোর্ট
        Surface(
            color = DarkChromeBg,
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, DarkChromeBorder),
            shadowElevation = 5.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Box {
                    Surface(
                        color = Color(0xFF1A3A5A),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable { showUnitMenu = true }
                            .testTag("measure_unit_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = state.distanceUnit.shortLabelBn,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                ),
                                color = AccentSky,
                                maxLines = 1,
                            )
                            Icon(
                                imageVector = Icons.Filled.ArrowDropDown,
                                contentDescription = "একক পরিবর্তন",
                                tint = AccentSky,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = showUnitMenu,
                        onDismissRequest = { showUnitMenu = false },
                        containerColor = Color(0xFF1A2636),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        DistanceUnit.entries.forEach { unit ->
                            val selected = unit == state.distanceUnit
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = unit.labelBn,
                                        color = if (selected) AccentSky else PureWhite,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    )
                                },
                                onClick = {
                                    onSelectUnit(unit)
                                    showUnitMenu = false
                                },
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onUndo,
                    enabled = state.canUndoMeasure,
                    modifier = Modifier.testTag("measure_undo_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Undo,
                        contentDescription = "Undo",
                        tint = if (state.canUndoMeasure) PureWhite else PureWhite.copy(alpha = 0.35f),
                        modifier = Modifier.size(19.dp),
                    )
                }
                IconButton(
                    onClick = onRedo,
                    enabled = state.canRedoMeasure,
                    modifier = Modifier.testTag("measure_redo_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Redo,
                        contentDescription = "Redo",
                        tint = if (state.canRedoMeasure) PureWhite else PureWhite.copy(alpha = 0.35f),
                        modifier = Modifier.size(19.dp),
                    )
                }

                Surface(
                    color = if (state.showOpacityPopup) Color(0xFF28435C) else Color.Transparent,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, if (state.showOpacityPopup) AccentSky else DarkChromeBorder),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onToggleOpacityPopup)
                        .testTag("measure_opacity_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Opacity,
                            contentDescription = "স্বচ্ছতা",
                            tint = PureWhite,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "স্বচ্ছতা",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp,
                            ),
                            color = PureWhite,
                            maxLines = 1,
                        )
                    }
                }

                Spacer(Modifier.width(2.dp))

                Surface(
                    color = Color(0xFF103F36),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, AccentEmerald),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onOpenExport)
                        .testTag("measure_export_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FileUpload,
                            contentDescription = "এক্সপোর্ট",
                            tint = AccentEmerald,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "এক্সপোর্ট",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                            ),
                            color = AccentEmerald,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Opacity Slider toggled cleanly by the "স্বচ্ছতা" chip (same 0% → 100% direction as Overlay mode)
        AnimatedVisibility(
            visible = state.showOpacityPopup,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Surface(
                color = DarkChromeBg,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, DarkChromeBorder),
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "নকশা",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = PureWhite.copy(alpha = 0.88f),
                    )
                    Slider(
                        value = state.sheetAlpha,
                        onValueChange = { onBlendRatioChanged(1f - it) },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = AccentSky,
                            activeTrackColor = AccentSky,
                            inactiveTrackColor = DarkChromeBorder,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${toBengaliDigits((state.sheetAlpha * 100f).roundToInt())}%",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = AccentSky,
                    )
                }
            }
        }
    }
}

@Composable
private fun MeasureModeChip(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        color = if (selected) accentColor.copy(alpha = 0.16f) else Color.Transparent,
        shape = RoundedCornerShape(50),
        border = if (selected) BorderStroke(1.4.dp, accentColor) else null,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) accentColor else PureWhite.copy(alpha = 0.8f),
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 11.5.sp,
                ),
                color = if (selected) accentColor else PureWhite.copy(alpha = 0.9f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Bottom floating dark summary card for Measure mode (matching screenshots 1 & 3).
 */
@Composable
fun MeasureBottomSummaryCard(
    state: MapNokshaUiState,
    onSelectPlot: (Int) -> Unit,
    onAddPlot: () -> Unit,
    onClearActive: () -> Unit,
    onCycleAreaUnit: () -> Unit,
    onUndo: () -> Unit,
    onToggleTriangulation: () -> Unit,
    onOpenDetails: () -> Unit,
    onOpenPlanning: () -> Unit,
    onRenameActivePlot: (Int) -> Unit = {},
    onSwitchToPlotArea: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showPlotMenu by remember { mutableStateOf(false) }

    Surface(
        color = DarkChromeBg,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, DarkChromeBorder),
        shadowElevation = 8.dp,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        if (state.measureTool == MeasureTool.TAPE_DISTANCE) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = AccentGold.copy(alpha = 0.16f),
                    shape = CircleShape,
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Straighten, contentDescription = null, tint = AccentGold, modifier = Modifier.size(20.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ফিতা ১ (${toBengaliDigits(state.tapePoints.size)}টি পয়েন্ট):",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                        color = PureWhite.copy(alpha = 0.72f),
                    )
                    Text(
                        text = if (state.tapePoints.size >= 2) {
                            DistanceUnit.formatMultiUnit(state.tapeLengthMeters)
                        } else {
                            "ম্যাপে ট্যাপ করে দূরত্ব মাপুন"
                        },
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                        ),
                        color = if (state.tapePoints.size >= 2) AccentGold else PureWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (state.tapePoints.isNotEmpty()) {
                    IconButton(onClick = onUndo) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", tint = AccentGold, modifier = Modifier.size(20.dp))
                    }
                    Text(
                        text = "মুছুন",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = PureWhite.copy(alpha = 0.85f),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onClearActive)
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                    )
                }
                Surface(
                    color = Color(0xFF0288D1),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onSwitchToPlotArea)
                        .testTag("switch_to_plot_area_button"),
                ) {
                    Text(
                        text = "সম্পন্ন",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = PureWhite,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
        } else {
            val active = state.activePlot
            val triCount = (active.points.size - 2).coerceAtLeast(0)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box {
                        Surface(
                            color = Color(0xFF1F2E3E),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, DarkChromeBorder),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable { showPlotMenu = true }
                                .testTag("active_plot_selector"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(active.colorArgb)),
                                )
                                Text(
                                    text = "${active.label} (${toBengaliDigits(active.points.size)})",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                    ),
                                    color = PureWhite,
                                )
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = null,
                                    tint = PureWhite.copy(alpha = 0.8f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = showPlotMenu,
                            onDismissRequest = { showPlotMenu = false },
                        ) {
                            state.plots.forEachIndexed { idx, plot ->
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(plot.colorArgb)),
                                            )
                                            val areaTxt = if (plot.points.size >= 3) {
                                                " • ${state.areaUnit.format(GeoAreaCalculator.polygonAreaSqMeters(plot.points))}"
                                            } else ""
                                            Text("${plot.label}$areaTxt")
                                        }
                                    },
                                    onClick = {
                                        onSelectPlot(idx)
                                        showPlotMenu = false
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("+ নতুন দাগ যোগ করুন", fontWeight = FontWeight.Bold) },
                                leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
                                onClick = {
                                    onAddPlot()
                                    showPlotMenu = false
                                },
                            )
                        }
                    }

                    IconButton(
                        onClick = { onRenameActivePlot(state.activePlotIndex) },
                        modifier = Modifier.testTag("measure_rename_plot_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "দাগের নাম পরিবর্তন",
                            tint = AccentSky,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    Spacer(Modifier.weight(1f))

                    // Tappable area readout cycles শতাংশ -> বর্গফুট -> কাঠা -> বিঘা -> একর
                    Surface(
                        color = Color.Transparent,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onCycleAreaUnit)
                            .testTag("measure_area_readout"),
                    ) {
                        Text(
                            text = state.areaUnit.format(state.activePlotAreaSqM),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                            ),
                            color = AccentGold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }

                if (active.points.size >= 3) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "বর্গফুট: ${toBengaliDigits("%.1f".format(state.activePlotAreaSqM * AreaUnit.SQ_FEET_PER_SQ_METER))} • কাঠা: ${toBengaliDigits("%.2f".format(state.activePlotAreaSqM * AreaUnit.SQ_FEET_PER_SQ_METER / 720.0))}",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = PureWhite.copy(alpha = 0.85f),
                        )
                        Text(
                            text = "বিস্তারিত >",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                            ),
                            color = AccentSky,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenDetails)
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                .testTag("measure_details_button"),
                        )
                    }

                    // Action row: + নতুন দাগ | ত্রিভুজ কর্ণ (N) | প্ল্যানিং | Delete
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            color = Color(0xFF0288D1),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onAddPlot)
                                .testTag("measure_add_plot_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, tint = PureWhite, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("নতুন দাগ", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp), color = PureWhite, maxLines = 1)
                            }
                        }

                        Surface(
                            color = if (state.showTriangulation) AccentSky.copy(alpha = 0.22f) else Color(0xFF1F2E3E),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (state.showTriangulation) AccentSky else DarkChromeBorder),
                            modifier = Modifier
                                .weight(1.1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onToggleTriangulation)
                                .testTag("measure_triangulation_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(Icons.Filled.ChangeHistory, contentDescription = null, tint = AccentSky, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (triCount > 0) "ত্রিভুজ (${toBengaliDigits(triCount)})" else "ত্রিভুজ কর্ণ",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
                                    color = AccentSky,
                                    maxLines = 1,
                                )
                            }
                        }

                        Surface(
                            color = Color(0xFFFF7A00),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onOpenPlanning)
                                .testTag("measure_open_planning_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(Icons.Filled.Architecture, contentDescription = null, tint = PureWhite, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("প্ল্যানিং", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp), color = PureWhite, maxLines = 1)
                            }
                        }

                        Surface(
                            color = Color(0xFF3A1F24),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFF6B2F37)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onClearActive)
                                .testTag("measure_clear_plot_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "দাগ মুছুন", tint = Color(0xFFFF6B6B), modifier = Modifier.size(19.dp))
                            }
                        }
                    }
                } else {
                    Text(
                        text = "নকশার কোণায় আঙুল দিয়ে ট্যাপ করুন — কোণা টেনে ঠিক করা যাবে",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = PureWhite.copy(alpha = 0.78f),
                    )
                }
            }
        }
    }
}
