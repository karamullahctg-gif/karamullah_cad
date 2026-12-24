package com.example.ui.mapnoksha

import com.example.ui.common.MeasureTool
import com.example.ui.common.MapWorkspaceMode
import com.example.ui.common.DistanceUnit
import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.CameraState
import com.example.model.DEFAULT_MOUZA_SCALE_INCHES
import com.example.model.PointFData
import com.example.model.formatMouzaScaleShort
import com.example.model.toBengaliDigits
import com.example.processing.MapImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.util.GeoPoint
import kotlin.math.abs

class MapNokshaViewModel(application: Application) : AndroidViewModel(application) {

    private val historyRepo = MapNokshaHistoryRepository(application)

    internal val uiStateInternal = MutableStateFlow(
        MapNokshaUiState(historyEntries = historyRepo.loadAll())
    )
    private val _uiState get() = uiStateInternal
    val uiState: StateFlow<MapNokshaUiState> = uiStateInternal.asStateFlow()

    internal var cachedReferencePaperLumInternal: Float = 235f
    private var cachedReferencePaperLum: Float
        get() = cachedReferencePaperLumInternal
        set(value) { cachedReferencePaperLumInternal = value }
    internal val tileControllerInternal = MapNokshaTileController(application, viewModelScope, uiStateInternal)
    private val tileController get() = tileControllerInternal
    internal val measureControllerInternal = MapNokshaMeasureController(uiStateInternal, ::saveCurrentToHistory)
    private val measureController get() = measureControllerInternal
    internal val overlayAdjusterInternal = MapNokshaOverlayAdjuster(uiStateInternal, ::saveCurrentToHistory, ::showStatusMessage)
    private val overlayAdjuster get() = overlayAdjusterInternal
    private var searchJob: Job? = null

    internal fun saveCurrentToHistoryInternal() = saveCurrentToHistory()

    // ── Workspace & Tool Mode ──────────────────────────────────────────────
    fun setWorkspaceMode(mode: MapWorkspaceMode) {
        _uiState.update {
            it.copy(
                workspaceMode = mode,
                step = if (mode == MapWorkspaceMode.MEASURE) MapNokshaStep.MAP else it.step,
                showOpacityPopup = false,
                showOverflowMenu = false,
                showAdjustPanel = if (mode == MapWorkspaceMode.MEASURE) false else it.showAdjustPanel,
            )
        }
    }

    fun toggleWorkspaceMode() {
        val next = if (_uiState.value.workspaceMode == MapWorkspaceMode.OVERLAY) {
            MapWorkspaceMode.MEASURE
        } else {
            MapWorkspaceMode.OVERLAY
        }
        setWorkspaceMode(next)
    }

    fun setMeasureTool(tool: MeasureTool) { _uiState.update { it.copy(measureTool = tool) } }
    fun setDistanceUnit(unit: DistanceUnit) { _uiState.update { it.copy(distanceUnit = unit) } }
    fun cycleAreaUnit() { _uiState.update { it.copy(areaUnit = it.areaUnit.next()) } }
    fun toggleOpacityPopup() { _uiState.update { it.copy(showOpacityPopup = !it.showOpacityPopup) } }
    fun toggleTriangulation() { _uiState.update { it.copy(showTriangulation = !it.showTriangulation) } }
    fun setShowPlotDetailSheet(show: Boolean) { _uiState.update { it.copy(showPlotDetailSheet = show) } }
    fun setShowOverflowMenu(show: Boolean) { _uiState.update { it.copy(showOverflowMenu = show) } }

    fun toggleFullScreenControls() {
        _uiState.update { it.copy(isFullScreenControls = !it.isFullScreenControls, showOverflowMenu = false) }
    }

    fun toggleAdjustButtonHidden() {
        val current = _uiState.value
        val nextHidden = !current.isAdjustButtonHidden
        val shouldSave = nextHidden && current.showAdjustPanel
        _uiState.update {
            it.copy(
                isAdjustButtonHidden = nextHidden,
                showAdjustPanel = if (nextHidden) false else it.showAdjustPanel,
                showOverflowMenu = false,
                statusMessage = if (nextHidden) {
                    "এডজাস্ট বাটন লুকানো হয়েছে — ⋮ মেনু থেকে দেখাতে পারবেন"
                } else {
                    "এডজাস্ট বাটন আবার দেখানো হয়েছে"
                },
            )
        }
        if (shouldSave) saveCurrentToHistory()
    }

    fun selectMode(mode: MapNokshaMode) {
        if (_uiState.value.isActiveLayerLocked) {
            showStatusMessage("লেয়ারটি লক করা আছে — মোড বদলাতে আগে আনলক করুন")
            return
        }
        _uiState.update { current ->
            val maxPts = mode.pointCount
            current.copy(
                mode = mode,
                sheetPoints = current.sheetPoints.take(maxPts),
                mapPoints = current.mapPoints.take(maxPts),
                overlayAdjustment = if (mode != current.mode) OverlayAdjustment() else current.overlayAdjustment,
                showAdjustPanel = if (mode != current.mode) false else current.showAdjustPanel,
            )
        }
    }

    fun selectStep(step: MapNokshaStep) {
        _uiState.update {
            it.copy(
                step = step,
                showAdjustPanel = if (step == MapNokshaStep.SHEET) false else it.showAdjustPanel,
            )
        }
    }

    fun setMapLayerType(layerType: NokshaMapLayerType) {
        _uiState.update { it.copy(mapLayerType = layerType, showLayerSheet = false) }
    }

    fun setShowLayerSheet(show: Boolean) = _uiState.update { it.copy(showLayerSheet = show) }
    fun setShowSourceDialog(show: Boolean, cancelAdding: Boolean = true) = _uiState.update {
        it.copy(
            showSourceDialog = show,
            pendingSheetScale = if (show) DEFAULT_MOUZA_SCALE_INCHES else it.pendingSheetScale,
            isAddingExtraSheet = if (show) false else if (cancelAdding) false else it.isAddingExtraSheet,
            showOverflowMenu = false,
        )
    }
    fun setPendingSheetScale(scale: Float) = _uiState.update { it.copy(pendingSheetScale = scale.coerceIn(1f, 500f)) }
    fun setShowScaleDialog(show: Boolean) = _uiState.update { it.copy(showScaleDialog = show, showOverflowMenu = false) }

    fun setActiveSheetScale(scale: Float) {
        val clean = scale.coerceIn(1f, 500f)
        _uiState.update {
            it.copy(
                activeSheetScale = clean,
                showScaleDialog = false,
                statusMessage = "নকশার স্কেল সেট হয়েছে: ${formatMouzaScaleShort(clean)} = ১ মাইল",
            )
        }
        saveCurrentToHistory()
    }

    fun setShowHelpSheet(show: Boolean) = _uiState.update { it.copy(showHelpSheet = show, showOverflowMenu = false) }
    fun setShowHistorySheet(show: Boolean) = _uiState.update { it.copy(showHistorySheet = show, showOverflowMenu = false) }
    fun setShowExportSheet(show: Boolean) = _uiState.update { it.copy(showExportSheet = show, showOverflowMenu = false) }
    fun setShowInkStyleMenu(show: Boolean) = _uiState.update { it.copy(showInkStyleMenu = show) }
    fun setShowExtraSheetsSheet(show: Boolean) = _uiState.update { it.copy(showExtraSheetsSheet = show) }

    // ── Multi-Layer Manager Actions ────────────────────────────────────────
    fun requestAddExtraSheet() = requestAddExtraSheetImpl()
    fun toggleExtraSheetVisibility(sheetId: String) = toggleExtraSheetVisibilityImpl(sheetId)
    fun updateExtraSheetOpacity(sheetId: String, opacity: Float) = updateExtraSheetOpacityImpl(sheetId, opacity)
    fun toggleExtraSheetLock(sheetId: String) = toggleExtraSheetLockImpl(sheetId)
    fun setExtraSheetTag(sheetId: String, tag: String) = setExtraSheetTagImpl(sheetId, tag)
    fun moveExtraSheet(sheetId: String, moveUp: Boolean) = moveExtraSheetImpl(sheetId, moveUp)
    fun activateExtraSheet(sheetId: String) = activateExtraSheetImpl(sheetId)
    fun setActiveLayerTag(tag: String) = setActiveLayerTagImpl(tag)
    fun toggleActiveLayerLock() = toggleActiveLayerLockImpl()
    fun removeExtraSheet(sheetId: String) = removeExtraSheetImpl(sheetId)

    // ── Location & Offline Coordinate Search ───────────────────────────────
    fun setLocationPermissionGranted(granted: Boolean) { _uiState.update { it.copy(hasLocationPermission = granted) } }

    fun updateUserLocation(
        point: GeoPoint,
        accuracyMeters: Float,
        bearing: Float?,
        providerLabel: String = "GPS",
    ) {
        _uiState.update {
            it.copy(
                userLocation = point,
                userLocationAccuracyMeters = accuracyMeters.coerceAtLeast(0f),
                userLocationBearing = bearing,
                userLocationProviderLabel = providerLabel,
                gpsStatus = GpsStatus.LOCKED,
            )
        }
    }

    fun setGpsStatus(status: GpsStatus) { _uiState.update { it.copy(gpsStatus = status) } }
    fun setLiveLocationActive(active: Boolean) { _uiState.update { it.copy(isLiveLocationActive = active) } }
    fun showStatusMessage(message: String) { _uiState.update { it.copy(statusMessage = message) } }

    fun toggleSearchBarExpanded(expanded: Boolean? = null) {
        val next = expanded ?: !_uiState.value.isSearchBarExpanded
        if (!next) searchJob?.cancel()
        _uiState.update {
            it.copy(
                isSearchBarExpanded = next,
                isSearching = if (!next) false else it.isSearching,
                searchSuggestions = if (!next) emptyList() else it.searchSuggestions,
                errorMessage = null,
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query, searchSuggestions = emptyList(), errorMessage = null) }
    }

    fun clearSearchQuery() {
        searchJob?.cancel()
        _uiState.update { it.copy(searchQuery = "", searchSuggestions = emptyList(), isSearching = false, errorMessage = null) }
    }

    fun selectSearchResult(result: SearchLocationResult) {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                isSearching = false,
                isSearchBarExpanded = false,
                searchSuggestions = emptyList(),
                step = MapNokshaStep.MAP,
                mapCameraTarget = result.point,
                mapCameraZoom = result.recommendedZoom,
                mapMoveVersion = it.mapMoveVersion + 1,
                statusMessage = "গিয়েছেন: ${result.title}",
            )
        }
    }

    fun updateCrosshairViewport(center: GeoPoint, zoom: Double, metersPerPx: Float = 0f) {
        _uiState.update { current ->
            val nextMeters = if (metersPerPx > 0f && metersPerPx.isFinite()) metersPerPx else current.currentMetersPerPx
            val same = abs(current.crosshairGeoPoint.latitude - center.latitude) < 1e-7 &&
                abs(current.crosshairGeoPoint.longitude - center.longitude) < 1e-7 &&
                abs(current.currentZoomLevel - zoom) < 0.005 &&
                abs(current.currentMetersPerPx - nextMeters) < 0.002f
            if (same) current
            else current.copy(crosshairGeoPoint = center, currentZoomLevel = zoom, currentMetersPerPx = nextMeters)
        }
    }

    fun runSearch() {
        val query = _uiState.value.searchQuery.trim()
        if (query.isEmpty()) return
        searchJob?.cancel()

        // 1. Instant 100% offline coordinate/DMS/full-URL parsing
        val offline = PlaceSearchService.resolveOffline(query)
        if (offline != null) {
            selectSearchResult(offline)
            return
        }

        // 2. Short Google Maps URL or free place-name search (zero billing, zero API key)
        val context = getApplication<Application>()
        _uiState.update { it.copy(isSearching = true, searchSuggestions = emptyList(), errorMessage = null) }
        searchJob = viewModelScope.launch {
            val shortUrl = PlaceSearchService.extractShortMapsUrl(query)
            if (shortUrl != null) {
                val resolved = PlaceSearchService.resolveShortMapsUrl(shortUrl)
                if (resolved != null) {
                    selectSearchResult(resolved)
                } else {
                    _uiState.update {
                        it.copy(
                            isSearching = false,
                            errorMessage = "সংক্ষিপ্ত লিংকটি খোলা যায়নি — ইন্টারনেট দেখুন বা সরাসরি Lat, Lng দিন",
                        )
                    }
                }
                return@launch
            }

            val results = PlaceSearchService.searchPlacesFree(context, query)
            when {
                results.size == 1 -> selectSearchResult(results.first())
                results.isNotEmpty() -> _uiState.update {
                    it.copy(isSearching = false, searchSuggestions = results)
                }
                else -> _uiState.update {
                    it.copy(
                        isSearching = false,
                        errorMessage = "কোনো জায়গা পাওয়া যায়নি — বানান ঠিক করুন, ইন্টারনেট দেখুন বা Lat, Lng লিখুন",
                    )
                }
            }
        }
    }

    fun moveMapTo(point: GeoPoint, zoom: Double? = null) {
        _uiState.update {
            it.copy(
                mapCameraTarget = point,
                mapCameraZoom = zoom ?: it.mapCameraZoom,
                mapMoveVersion = it.mapMoveVersion + 1,
            )
        }
    }

    fun resetMapOrientation() { _uiState.update { it.copy(mapResetOrientationVersion = it.mapResetOrientationVersion + 1) } }
    fun fitToOverlayBounds() { _uiState.update { it.copy(fitToOverlayVersion = it.fitToOverlayVersion + 1) } }

    // ── Sheet Loading & History ────────────────────────────────────────────
    fun loadSheetFromUri(uri: Uri) = loadSheetFromUriImpl(uri)

    fun restoreFromHistory(entry: MapNokshaHistoryEntry) = restoreFromHistoryImpl(entry)

    fun deleteHistoryEntry(id: String) {
        val updated = historyRepo.delete(id)
        _uiState.update { it.copy(historyEntries = updated) }
    }

    private fun saveCurrentToHistory() {
        val s = _uiState.value
        if (!s.hasSheet || s.mapPoints.isEmpty()) return
        val updated = historyRepo.saveOrUpdate(MapNokshaHistoryHelper.toHistoryEntry(s))
        _uiState.update { it.copy(historyEntries = updated) }
    }

    // ── Geo-Referencing Pin Actions ────────────────────────────────────────
    fun updateSheetCamera(camera: CameraState) {
        _uiState.update { it.copy(sheetCamera = camera, sheetHasInitialCamera = true) }
    }

    fun pinSheetPoint(point: PointFData) {
        _uiState.update { current ->
            val targetCount = current.mode.pointCount
            if (current.sheetPoints.size >= targetCount) return@update current.copy(step = MapNokshaStep.MAP)
            val updated = current.sheetPoints + point
            val autoAdvance = updated.size >= targetCount
            current.copy(
                sheetPoints = updated,
                step = if (autoAdvance) MapNokshaStep.MAP else MapNokshaStep.SHEET,
                statusMessage = if (autoAdvance) {
                    if (targetCount == 1) "১টি পয়েন্ট বসানো হয়েছে! এবার ম্যাপে ঠিক একই জায়গায় পয়েন্ট বসান"
                    else "নকশা শিটের ${toBengaliDigits(targetCount)}টি পয়েন্ট সম্পন্ন! এবার ম্যাপে একই পয়েন্ট বসান"
                } else {
                    "নকশা শিটে পয়েন্ট ${toBengaliDigits(updated.size)} বসানো হয়েছে"
                },
            )
        }
    }

    fun pinMapPoint(geoPoint: GeoPoint) {
        var shouldSaveHistory = false
        var scaleHintMsg: String? = null
        _uiState.update { current ->
            val targetCount = current.mode.pointCount
            if (current.mapPoints.size >= targetCount) return@update current
            val updated = current.mapPoints + geoPoint
            val done = updated.size >= targetCount && current.sheetPoints.size >= targetCount
            if (done) {
                shouldSaveHistory = true
                scaleHintMsg = MapNokshaTileHelper.computeScaleMismatchWarning(
                    sheetPoints = current.sheetPoints,
                    mapPoints = updated,
                    pdfPageWidthPt = current.pdfPageWidthPt,
                    baseWidthPx = current.sourceBitmap?.width ?: 0,
                    selectedScaleInches = current.activeSheetScale,
                )
            }
            current.copy(
                mapPoints = updated,
                isOverlayVisible = if (done) true else current.isOverlayVisible,
                statusMessage = when {
                    done && current.mode == MapNokshaMode.ONE_POINT ->
                        "নকশা ১ পয়েন্টে বসেছে! ‘এডজাস্ট’ দিয়ে ঘুরিয়ে বা ছোট-বড় করে মিলিয়ে নিন"
                    done && scaleHintMsg != null -> scaleHintMsg
                    done -> "নকশা ম্যাপের ওপর বসানো হয়েছে! চাইলে ‘মাপুন’ বাটনে গিয়ে দাগ মাপুন"
                    else -> "ম্যাপে পয়েন্ট ${toBengaliDigits(updated.size)} বসানো হয়েছে"
                },
            )
        }
        if (shouldSaveHistory) saveCurrentToHistory()
    }

    fun undoLastPin() {
        if (_uiState.value.isActiveLayerLocked) {
            showStatusMessage("লেয়ারটি লক করা আছে — পয়েন্ট মুছতে আগে আনলক করুন")
            return
        }
        _uiState.update { current ->
            if (current.step == MapNokshaStep.SHEET) {
                if (current.sheetPoints.isEmpty()) current else current.copy(sheetPoints = current.sheetPoints.dropLast(1))
            } else {
                if (current.mapPoints.isEmpty()) current else current.copy(mapPoints = current.mapPoints.dropLast(1))
            }
        }
    }

    fun resetPins() {
        if (_uiState.value.isActiveLayerLocked) {
            showStatusMessage("লেয়ারটি লক করা আছে — রিসেট করতে আগে আনলক করুন")
            return
        }
        _uiState.update { current ->
            if (current.step == MapNokshaStep.SHEET) {
                current.copy(
                    sheetPoints = emptyList(),
                    overlayAdjustment = OverlayAdjustment(),
                    showAdjustPanel = false,
                    showOverflowMenu = false,
                    statusMessage = "নকশা শিটের পয়েন্ট রিসেট করা হয়েছে",
                )
            } else {
                current.copy(
                    mapPoints = emptyList(),
                    overlayAdjustment = OverlayAdjustment(),
                    showAdjustPanel = false,
                    showOverflowMenu = false,
                    statusMessage = "ম্যাপের পয়েন্ট রিসেট করা হয়েছে",
                )
            }
        }
    }

    // ── Overlay Fine Adjustment Delegates ──────────────────────────────────
    fun captureAdjustUndo() = overlayAdjuster.captureAdjustUndo()
    fun undoOverlayAdjustment() = overlayAdjuster.undoOverlayAdjustment()
    fun toggleAdjustPanel() = overlayAdjuster.toggleAdjustPanel()
    fun closeAdjustPanel() = overlayAdjuster.closeAdjustPanel()
    fun nudgeOverlay(screenRightMeters: Double, screenUpMeters: Double, mapOrientationDeg: Float = 0f) =
        overlayAdjuster.nudgeOverlay(screenRightMeters, screenUpMeters, mapOrientationDeg)
    fun cycleNudgeStep() = overlayAdjuster.cycleNudgeStep()
    fun adjustOverlayRotation(deltaDeg: Float) = overlayAdjuster.adjustOverlayRotation(deltaDeg)
    fun setOverlayRotation(deg: Float) = overlayAdjuster.setOverlayRotation(deg)
    fun adjustOverlayScale(delta: Float) = overlayAdjuster.adjustOverlayScale(delta)
    fun setOverlayScale(scale: Float) = overlayAdjuster.setOverlayScale(scale)
    fun resetOverlayAdjustment() = overlayAdjuster.resetOverlayAdjustment()

    // ── Plot Rename & Background KMZ Export ────────────────────────────────
    fun requestRenamePlot(index: Int) {
        _uiState.update { it.copy(renamePlotIndex = index.coerceIn(0, it.plots.lastIndex)) }
    }

    fun dismissRenamePlot() { _uiState.update { it.copy(renamePlotIndex = null) } }

    fun confirmRenamePlot(index: Int, newLabel: String) {
        val clean = newLabel.trim().take(28)
        if (clean.isEmpty()) {
            dismissRenamePlot()
            return
        }
        _uiState.update { current ->
            if (index !in current.plots.indices) return@update current.copy(renamePlotIndex = null)
            val updated = current.plots.toMutableList().apply { set(index, get(index).copy(label = clean)) }
            current.copy(plots = updated, renamePlotIndex = null)
        }
        saveCurrentToHistory()
    }

    fun exportKmzInBackground() {
        val state = _uiState.value
        if (state.isExportingKmz) return
        val context = getApplication<Application>()
        val layers = MapNokshaHistoryHelper.buildKmzLayers(state)
        val hasVectors = state.plots.any { it.points.size >= 3 } || state.tapePoints.size >= 2
        if (layers.isEmpty() && !hasVectors) {
            _uiState.update {
                it.copy(
                    showExportSheet = false,
                    statusMessage = "এক্সপোর্ট করার আগে অন্তত একটি নকশা ম্যাপে বসান বা দাগ পরিমাপ করুন",
                )
            }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(showExportSheet = false, isExportingKmz = true, statusMessage = "সঠিক অবস্থানে KMZ তৈরি হচ্ছে...")
            }
            runCatching {
                KmlKmzExporter.exportAndShareKmzAsync(
                    context = context,
                    title = state.sheetFileName.ifBlank { "mouza_map" },
                    layers = layers,
                    mapPoints = state.effectiveMapPoints,
                    plots = state.plots,
                    tapePoints = state.tapePoints,
                    distanceUnit = state.distanceUnit,
                )
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = "KMZ এক্সপোর্ট করা যায়নি: ${err.message ?: ""}") }
            }
            _uiState.update { it.copy(isExportingKmz = false) }
        }
    }

    fun setPdfExportScope(scope: NokshaPdfExportScope) = _uiState.update { it.copy(pdfExportScope = scope) }
    fun dismissPdfExportDialog() = _uiState.update { it.copy(lastPdfExport = null) }
    fun exportPdfInBackground(scope: NokshaPdfExportScope = _uiState.value.pdfExportScope) =
        MapNokshaPdfExporter.launchExport(getApplication<Application>(), viewModelScope, _uiState, scope)

    // ── Measure Mode Delegates ─────────────────────────────────────────────
    fun onMapTappedInMeasureMode(point: GeoPoint) = measureController.onMapTapped(point)
    fun onPlotVertexDragged(plotIndex: Int, vertexIndex: Int, newPoint: GeoPoint) =
        measureController.onPlotVertexDragged(plotIndex, vertexIndex, newPoint)
    fun onTapeVertexDragged(vertexIndex: Int, newPoint: GeoPoint) =
        measureController.onTapeVertexDragged(vertexIndex, newPoint)
    fun onVertexDragFinished() = saveCurrentToHistory()
    fun undoMeasure() = measureController.undo()
    fun redoMeasure() = measureController.redo()
    fun addNewPlot() = measureController.addNewPlot()
    fun selectPlot(index: Int) = measureController.selectPlot(index)
    fun clearActivePlot() = measureController.clearActivePlot()

    // ── Styling, HD Tiles & Opacity ────────────────────────────────────────
    fun persistHistoryNow() = saveCurrentToHistory()

    fun selectInkStyle(style: NokshaInkStyle) {
        val current = _uiState.value
        _uiState.update { it.copy(sheetInkStyle = style, showInkStyleMenu = false) }
        if (current.sheetInkStyle == style) return
        saveCurrentToHistory()
        tileController.cancelAll()
        val source = current.sourceBitmap ?: return
        viewModelScope.launch {
            val recolored = withContext(Dispatchers.Default) {
                MapNokshaTileHelper.buildDisplayBitmap(source, style, cachedReferencePaperLum, _uiState.value.cleanOuterBorder)
            }
            _uiState.update { it.copy(displayBitmap = recolored, sheetHdTile = null, mapHdTile = null) }
        }
    }

    fun toggleCleanOuterBorder() {
        val current = _uiState.value
        val next = !current.cleanOuterBorder
        tileController.cancelAll()
        _uiState.update {
            it.copy(
                cleanOuterBorder = next,
                sheetHdTile = null,
                mapHdTile = null,
                statusMessage = if (next) "চারপাশের বর্ডার অটো ক্লিন চালু হয়েছে" else "মূল বর্ডার আবার দেখানো হচ্ছে",
            )
        }
        val source = current.sourceBitmap ?: return
        viewModelScope.launch {
            val rebuilt = withContext(Dispatchers.Default) {
                MapNokshaTileHelper.buildDisplayBitmap(source, current.sheetInkStyle, cachedReferencePaperLum, next)
            }
            _uiState.update { it.copy(displayBitmap = rebuilt) }
        }
    }

    fun requestSheetHdTile(
        baseLeft: Float,
        baseTop: Float,
        baseRight: Float,
        baseBottom: Float,
        desiredWidthPx: Float,
        desiredHeightPx: Float,
    ) = tileController.requestSheetHdTile(baseLeft, baseTop, baseRight, baseBottom, desiredWidthPx, desiredHeightPx)

    fun requestMapHdTile(
        baseLeft: Float,
        baseTop: Float,
        baseRight: Float,
        baseBottom: Float,
        desiredWidthPx: Float,
        desiredHeightPx: Float,
    ) = tileController.requestMapHdTile(baseLeft, baseTop, baseRight, baseBottom, desiredWidthPx, desiredHeightPx)

    override fun onCleared() {
        tileController.cancelAll()
        super.onCleared()
    }

    fun updateMapBlendRatio(ratio: Float) { _uiState.update { it.copy(mapBlendRatio = ratio.coerceIn(0f, 1f)) } }
    fun toggleCrosshair() { _uiState.update { it.copy(showCrosshair = !it.showCrosshair) } }
    fun toggleOverlayVisibility() { _uiState.update { it.copy(isOverlayVisible = !it.isOverlayVisible) } }
    fun clearMessages() { _uiState.update { it.copy(errorMessage = null, statusMessage = null) } }
}
