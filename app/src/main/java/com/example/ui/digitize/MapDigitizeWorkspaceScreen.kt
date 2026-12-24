package com.example.ui.digitize

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.toBengaliDigits
import com.example.ui.common.MeasuredPlot
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenBorder
import com.example.ui.theme.MapRed
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SurveyNavy
import kotlinx.coroutines.delay

@Composable
fun MapDigitizeScreen(
    onBackToHub: () -> Unit,
    onOpenPlanning: (MeasuredPlot) -> Unit,
    vm: MapDigitizeViewModel = viewModel(),
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val hasSheet = state.sourceBitmap != null

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) vm.loadFromUri(uri)
    }

    val openPicker = {
        filePicker.launch(arrayOf("application/pdf", "image/*"))
    }

    val handleBack = {
        when {
            state.showRoiSelector && state.plots.isNotEmpty() -> vm.dismissRoiSelector()
            state.activeEditMode && hasSheet -> vm.toggleEditMode()
            else -> {
                vm.flushUnsavedSession()
                onBackToHub()
            }
        }
    }

    BackHandler(onBack = handleBack)

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        if (state.statusMessage != null || state.errorMessage != null) {
            delay(3600)
            vm.clearTransientMessages()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (hasSheet) Color(state.display.theme.canvasBgArgb) else PureWhite),
    ) {
        MapDigitizeTopHeader(
            state = state,
            hasSheet = hasSheet,
            onBack = handleBack,
            onSwitchPdfPage = vm::switchPdfPage,
            onOpenHistory = { vm.setShowHistorySheet(true) },
            onOpenGuide = { vm.setShowGuideSheet(true) },
            onSaveSession = { vm.saveCurrentSession(showToast = true) },
            onOpenExport = { vm.setShowExportSheet(true) },
            onOpenScaleSheet = { vm.setShowScaleSheet(true) },
            onToggleEditMode = vm::toggleEditMode,
        )

        // Scale banner (honest wording clarifying default preset until user confirms/calibrates)
        if (hasSheet && !state.scaleBannerDismissed && !state.isScanning && !state.activeEditMode && state.plots.isNotEmpty()) {
            MapDigitizeScaleBanner(
                scaleDisplayLabelBn = state.scaleDisplayLabelBn,
                onChangeScale = { vm.setShowScaleSheet(true) },
                onDismiss = vm::dismissScaleBanner,
            )
        }

        // Multi-select action bar
        if (hasSheet && state.multiSelectedIds.isNotEmpty()) {
            MapDigitizeMultiSelectBar(
                selectedCount = state.multiSelectedIds.size,
                onPrint = vm::openPrintStudioForSelected,
                onExportDxf = {
                    vm.exportSelectedOrAll("dxf", state.plots.filter { it.id in state.multiSelectedIds })
                },
                onDelete = vm::requestDeleteMulti,
                onClear = vm::clearMultiSelection,
            )
        }

        // Main Interactive Canvas or Light Empty Canvas Card
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .zIndex(1f),
        ) {
            if (!hasSheet) {
                MapDigitizeEmptyCanvasOverlay(
                    isLoadingFile = state.isLoadingFile,
                    errorMessage = state.errorMessage,
                    historyCount = state.historyEntries.size,
                    onPickFile = openPicker,
                    onOpenHistory = { vm.setShowHistorySheet(true) },
                )
            } else {
                MapDigitizeCanvas(
                    state = state,
                    onTapImage = vm::handleCanvasTap,
                    onBeginVertexDrag = vm::beginVertexDrag,
                    onMoveVertex = vm::movePlotVertex,
                    onSelectVertex = vm::selectVertex,
                    onDragSelectPlots = vm::applyDragSelection,
                    onCompareSplitChange = vm::setCompareSplitFraction,
                    onViewportChanged = vm::updateHdTile,
                )

                // Persistent compact guide pill for multi-step Edit tools
                val toolHint = if (state.activeEditMode && !state.isScanning) {
                    when (state.activeEditTool) {
                        DigitizeEditTool.SCALE_LINE -> if (state.scaleLinePoints.isEmpty()) "স্কেল দাগের ১ম প্রান্তে ট্যাপ করুন" else "স্কেল দাগের ২য় প্রান্তে ট্যাপ করুন"
                        DigitizeEditTool.DRAW_LINE -> if (state.pendingAnnotationStart == null) "লাইনের শুরুর বিন্দুতে ট্যাপ করুন" else "লাইনের শেষ বিন্দুতে ট্যাপ করুন"
                        DigitizeEditTool.DRAW_CIRCLE -> if (state.pendingAnnotationStart == null) "বৃত্তের কেন্দ্রে ট্যাপ করুন" else "ব্যাসার্ধের বিন্দুতে ট্যাপ করুন"
                        DigitizeEditTool.ADD_TEXT -> "যেখানে নোট বসাতে চান সেখানে ট্যাপ করুন"
                        DigitizeEditTool.MOVE_POINT -> when {
                            state.selectedPlot == null -> "আগে একটি প্লটে ট্যাপ করে নির্বাচন করুন"
                            state.snapEnabled -> "কোণা টেনে সরান (স্ন্যাপ চালু — পাশের কোণায় বসবে)"
                            else -> "কোণা টেনে যেখানে খুশি বসান (স্ন্যাপ বন্ধ)"
                        }
                        DigitizeEditTool.ADD_POINT -> "যে বাহুতে নতুন কোণা যোগ করতে চান ট্যাপ করুন"
                        DigitizeEditTool.DELETE_POINT -> "মুছে ফেলার জন্য নির্দিষ্ট লাল কোণায় ট্যাপ করুন"
                        DigitizeEditTool.MULTI_SELECT -> "একাধিক প্লটে ট্যাপ করে একসাথে বাছাই করুন"
                        DigitizeEditTool.DRAG_SELECT -> "আঙুল টেনে বক্স এঁকে একসাথে প্লট বাছাই করুন"
                        DigitizeEditTool.SELECT -> null
                    }
                } else null
                if (toolHint != null && state.errorMessage == null && state.statusMessage == null) {
                    Surface(
                        color = SurveyNavy.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, MapGreenBorder.copy(alpha = 0.6f)),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 10.dp, start = 14.dp, end = 14.dp),
                    ) {
                        Text(
                            text = toolHint,
                            color = PureWhite,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                        )
                    }
                }

                // Quick inline Delete Vertex button when moving a corner (saves switching tools)
                val activeSelPlot = state.selectedPlot
                if (state.activeEditMode &&
                    state.activeEditTool == DigitizeEditTool.MOVE_POINT &&
                    activeSelPlot != null &&
                    state.selectedVertexIdx in activeSelPlot.points.indices &&
                    activeSelPlot.points.size > 3 &&
                    !state.isScanning
                ) {
                    Surface(
                        color = MapRed,
                        shape = RoundedCornerShape(50),
                        shadowElevation = 5.dp,
                        border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp, bottom = 12.dp)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = vm::deleteSelectedVertex)
                            .testTag("digitize_quick_delete_vertex"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "কোণা মুছুন", tint = PureWhite, modifier = Modifier.size(16.dp))
                            Text("কোণা মুছুন", color = PureWhite, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Live smart tile scan progress card with real-time %, linear bar, tile & plot counters
                if (state.isScanning) {
                    val pctInt = (state.scanProgress.coerceIn(0f, 1f) * 100f).toInt()
                    Surface(
                        color = SurveyNavy.copy(alpha = 0.96f),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.2.dp, MapGreen.copy(alpha = 0.78f)),
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                            .testTag("digitize_scan_progress_card"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = state.scanStageLabelBn,
                                        color = PureWhite,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val metaText = when {
                                        state.scanFoundPlots > 0 ->
                                            "${toBengaliDigits(state.scanFoundPlots)}টি প্লট পাওয়া গেছে"
                                        state.scanTotalTiles > 0 ->
                                            "টাইল ${toBengaliDigits(state.scanCompletedTiles)} / ${toBengaliDigits(state.scanTotalTiles)}"
                                        else -> "প্রস্তুত হচ্ছে..."
                                    }
                                    Text(
                                        text = metaText,
                                        color = PureWhite.copy(alpha = 0.78f),
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                    )
                                }
                                Text(
                                    text = "${toBengaliDigits(pctInt)}%",
                                    color = MapGreen,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 20.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                )
                                TextButton(
                                    onClick = vm::cancelScan,
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Text("বাতিল", color = Color(0xFFFFB4B4), fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                }
                            }
                            LinearProgressIndicator(
                                progress = { state.scanProgress.coerceIn(0f, 1f) },
                                color = MapGreen,
                                trackColor = PureWhite.copy(alpha = 0.22f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(50)),
                            )
                        }
                    }
                }

                // Status / error toast pill
                val debugPillVisible = state.showDebugMask && state.debugMask != null && !state.isScanning
                val toastText = state.errorMessage ?: if (debugPillVisible) null else state.statusMessage
                if (toastText != null && !state.isScanning) {
                    Surface(
                        color = if (state.errorMessage != null) MapRed else SurveyNavy.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, if (state.errorMessage != null) PureWhite.copy(alpha = 0.35f) else MapGreenBorder.copy(alpha = 0.55f)),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp, start = 16.dp, end = 16.dp),
                    ) {
                        Text(
                            text = toastText,
                            color = PureWhite,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                }

                val activeDebug = state.debugMask
                if (debugPillVisible && activeDebug != null) {
                    val topOffset = if (state.errorMessage != null) 54.dp else 10.dp
                    Surface(
                        color = SurveyNavy.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(16.dp),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = topOffset, start = 12.dp, end = 12.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFF00C853)))
                                    Text(
                                        "আইল: ${toBengaliDigits(activeDebug.wallPixelCount)}",
                                        color = PureWhite,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFFFF1744)))
                                    Text(
                                        "নীল: ${toBengaliDigits(activeDebug.bluePixelCount)}",
                                        color = PureWhite,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                            Text(
                                text = "কাগজ: ${toBengaliDigits(activeDebug.paperChromaMedian)} | WB p50: ${toBengaliDigits(activeDebug.inkChromaP50)} | p95: ${toBengaliDigits(activeDebug.inkChromaP95)} | সর্বোচ্চ: ${toBengaliDigits(activeDebug.inkChromaMax)}",
                                color = PureWhite.copy(alpha = 0.85f),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }

                if (state.isExporting || state.isLoadingFile) {
                    Surface(
                        color = SurveyNavy.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(14.dp),
                        shadowElevation = 6.dp,
                        modifier = Modifier.align(Alignment.Center),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(color = MapGreen, strokeWidth = 2.6.dp, modifier = Modifier.size(22.dp))
                            Text(
                                text = if (state.isExporting) "ফাইল তৈরি হচ্ছে..." else "নকশা লোড হচ্ছে...",
                                color = PureWhite,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }

        MapDigitizeBottomToolbar(
            state = state,
            hasSheet = hasSheet,
            onPickFile = openPicker,
            vm = vm,
        )
    }

    MapDigitizeOverlaysAndDialogs(
        state = state,
        vm = vm,
        onOpenPlanning = onOpenPlanning,
    )

    val roiBmp = state.sourceBitmap
    if (state.showRoiSelector && roiBmp != null && !roiBmp.isRecycled) {
        val srcRef = DigitizeSourceRef(
            cachedSourcePath = state.cachedSourcePath,
            sourceMimeType = state.sourceMimeType,
            isPdf = state.isPdfFile,
            pdfPageIndex = state.pdfPageIndex,
            pdfPageWidthPt = state.pdfPageWidthPt,
            pdfPageHeightPt = state.pdfPageHeightPt,
            baseWidthPx = roiBmp.width,
            baseHeightPx = roiBmp.height,
        )
        MapDigitizeRoiOverlay(
            bitmap = roiBmp,
            sourceRef = srcRef,
            initialRoi = state.activeRoiNorm ?: state.suggestedRoiNorm,
            hasExistingPlots = state.plots.isNotEmpty(),
            onScanRoi = vm::scanWithRoi,
            onScanFullSheet = vm::scanFullSheet,
            onCancel = vm::dismissRoiSelector,
        )
    }
}
