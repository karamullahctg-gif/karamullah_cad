package com.example.ui.mapnoksha

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.CameraState
import com.example.model.DEFAULT_MOUZA_SCALE_INCHES
import com.example.model.InkSettings
import com.example.model.PointFData
import com.example.model.formatMouzaScaleShort
import com.example.model.toBengaliDigits
import com.example.processing.MapImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.util.GeoPoint
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

private data class MeasureSnapshot(
    val plots: List<MeasuredPlot>,
    val activePlotIndex: Int,
    val tapePoints: List<GeoPoint>,
)

class MapNokshaViewModel(application: Application) : AndroidViewModel(application) {

    private val historyRepo = MapNokshaHistoryRepository(application)

    private val _uiState = MutableStateFlow(
        MapNokshaUiState(historyEntries = historyRepo.loadAll())
    )
    val uiState: StateFlow<MapNokshaUiState> = _uiState.asStateFlow()

    private var cachedReferencePaperLum: Float = 235f
    private val undoStack = ArrayDeque<MeasureSnapshot>()
    private val redoStack = ArrayDeque<MeasureSnapshot>()
    private val adjustUndoStack = ArrayDeque<OverlayAdjustment>()
    private var sheetTileJob: Job? = null
    private var mapTileJob: Job? = null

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

    fun setMeasureTool(tool: MeasureTool) {
        _uiState.update { it.copy(measureTool = tool) }
    }

    fun setDistanceUnit(unit: DistanceUnit) {
        _uiState.update { it.copy(distanceUnit = unit) }
    }

    fun cycleAreaUnit() {
        _uiState.update { it.copy(areaUnit = it.areaUnit.next()) }
    }

    fun toggleOpacityPopup() {
        _uiState.update { it.copy(showOpacityPopup = !it.showOpacityPopup) }
    }

    fun toggleTriangulation() {
        _uiState.update { it.copy(showTriangulation = !it.showTriangulation) }
    }

    fun setShowPlotDetailSheet(show: Boolean) {
        _uiState.update { it.copy(showPlotDetailSheet = show) }
    }

    fun setShowOverflowMenu(show: Boolean) {
        _uiState.update { it.copy(showOverflowMenu = show) }
    }

    fun toggleFullScreenControls() {
        _uiState.update { it.copy(isFullScreenControls = !it.isFullScreenControls, showOverflowMenu = false) }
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
    fun setPendingSheetScale(scale: Float) = _uiState.update {
        it.copy(pendingSheetScale = scale.coerceIn(1f, 500f))
    }
    fun setShowScaleDialog(show: Boolean) = _uiState.update {
        it.copy(showScaleDialog = show, showOverflowMenu = false)
    }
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

    fun requestAddExtraSheet() {
        val current = _uiState.value
        if (!current.isGeoReferenced) {
            _uiState.update {
                it.copy(
                    statusMessage = "আগে বর্তমান নকশাটি ম্যাপে বসান, তারপর আরও নকশা যোগ করুন",
                )
            }
            return
        }
        if (current.extraSheets.size >= MapNokshaUiState.MAX_EXTRA_LAYERS) {
            _uiState.update {
                it.copy(
                    statusMessage = "সর্বোচ্চ ${toBengaliDigits(MapNokshaUiState.MAX_EXTRA_LAYERS + 1)}টি লেয়ার একসাথে রাখা যায় যাতে ফোন হ্যাং না করে",
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                showSourceDialog = true,
                pendingSheetScale = DEFAULT_MOUZA_SCALE_INCHES,
                isAddingExtraSheet = true,
                showOverflowMenu = false,
                showAdjustPanel = false,
            )
        }
    }

    fun toggleExtraSheetVisibility(sheetId: String) {
        _uiState.update { current ->
            current.copy(
                extraSheets = current.extraSheets.map { sheet ->
                    if (sheet.id == sheetId) sheet.copy(isVisible = !sheet.isVisible) else sheet
                }
            )
        }
        saveCurrentToHistory()
    }

    fun updateExtraSheetOpacity(sheetId: String, opacity: Float) {
        val clamped = opacity.coerceIn(0f, 1f)
        _uiState.update { current ->
            current.copy(
                extraSheets = current.extraSheets.map { sheet ->
                    if (sheet.id == sheetId) sheet.copy(opacity = clamped) else sheet
                }
            )
        }
    }

    fun toggleExtraSheetLock(sheetId: String) {
        _uiState.update { current ->
            current.copy(
                extraSheets = current.extraSheets.map { sheet ->
                    if (sheet.id == sheetId) sheet.copy(isLocked = !sheet.isLocked) else sheet
                }
            )
        }
        saveCurrentToHistory()
    }

    fun setExtraSheetTag(sheetId: String, tag: String) {
        _uiState.update { current ->
            current.copy(
                extraSheets = current.extraSheets.map { sheet ->
                    if (sheet.id == sheetId) sheet.copy(labelTag = tag.trim().take(20)) else sheet
                }
            )
        }
        saveCurrentToHistory()
    }

    fun moveExtraSheet(sheetId: String, moveUp: Boolean) {
        _uiState.update { current ->
            val list = current.extraSheets.toMutableList()
            val idx = list.indexOfFirst { it.id == sheetId }
            if (idx < 0) return@update current
            val targetIdx = if (moveUp) idx + 1 else idx - 1
            if (targetIdx !in list.indices) return@update current
            val item = list.removeAt(idx)
            list.add(targetIdx, item)
            current.copy(extraSheets = list)
        }
        saveCurrentToHistory()
    }

    fun activateExtraSheet(sheetId: String) {
        val current = _uiState.value
        val target = current.extraSheets.find { it.id == sheetId } ?: return
        val remaining = current.extraSheets.filterNot { it.id == sheetId }
        val updatedExtras = if (current.hasSheet && current.isGeoReferenced && current.sourceBitmap != null && current.displayBitmap != null) {
            val archived = GeoReferencedSheet(
                id = current.sessionId,
                fileName = current.sheetFileName.ifBlank { "নকশা" },
                uriString = current.sheetUriString,
                isSample = current.isSampleSheet,
                inkStyle = current.sheetInkStyle,
                sourceBitmap = current.sourceBitmap,
                displayBitmap = current.displayBitmap,
                refPaperLum = cachedReferencePaperLum,
                mode = current.mode,
                sheetPoints = current.sheetPoints,
                mapPoints = current.mapPoints,
                isVisible = current.isOverlayVisible,
                labelTag = current.activeLayerTag,
                opacity = current.sheetOpacity,
                isLocked = current.isActiveLayerLocked,
                scaleInchesPerMile = current.activeSheetScale,
                adjustment = current.overlayAdjustment,
                cachedPdfPath = current.cachedPdfPath,
                pdfPageWidthPt = current.pdfPageWidthPt,
                pdfPageHeightPt = current.pdfPageHeightPt,
            )
            remaining + archived
        } else {
            remaining
        }
        sheetTileJob?.cancel()
        mapTileJob?.cancel()
        adjustUndoStack.clear()
        cachedReferencePaperLum = target.refPaperLum
        _uiState.update {
            it.copy(
                sessionId = target.id,
                sheetFileName = target.fileName,
                sheetUriString = target.uriString,
                isSampleSheet = target.isSample,
                sheetInkStyle = target.inkStyle,
                sourceBitmap = target.sourceBitmap,
                displayBitmap = target.displayBitmap,
                cachedPdfPath = target.cachedPdfPath,
                pdfPageWidthPt = target.pdfPageWidthPt,
                pdfPageHeightPt = target.pdfPageHeightPt,
                referencePaperLum = target.refPaperLum,
                sheetHdTile = null,
                mapHdTile = null,
                mode = target.mode,
                sheetPoints = target.sheetPoints,
                mapPoints = target.mapPoints,
                overlayAdjustment = target.adjustment,
                canUndoAdjust = false,
                activeLayerTag = target.labelTag,
                isActiveLayerLocked = target.isLocked,
                activeSheetScale = target.scaleInchesPerMile,
                isOverlayVisible = target.isVisible,
                mapBlendRatio = (1f - target.opacity).coerceIn(0f, 1f),
                extraSheets = updatedExtras,
                showExtraSheetsSheet = false,
                step = MapNokshaStep.MAP,
                statusMessage = "‘${target.labelTag.ifBlank { target.fileName }}’ এখন সক্রিয় লেয়ার",
            )
        }
        saveCurrentToHistory()
    }

    fun setActiveLayerTag(tag: String) {
        _uiState.update { it.copy(activeLayerTag = tag.trim().take(20)) }
        saveCurrentToHistory()
    }

    fun toggleActiveLayerLock() {
        val next = !_uiState.value.isActiveLayerLocked
        _uiState.update {
            it.copy(
                isActiveLayerLocked = next,
                statusMessage = if (next) "লেয়ার লক করা হয়েছে (ভুলে সরবে না)" else "লেয়ার আনলক হয়েছে",
            )
        }
        saveCurrentToHistory()
    }

    fun removeExtraSheet(sheetId: String) {
        val target = _uiState.value.extraSheets.find { it.id == sheetId }
        MapImageProcessor.deleteCachedPdf(target?.cachedPdfPath)
        _uiState.update { current ->
            current.copy(extraSheets = current.extraSheets.filterNot { it.id == sheetId })
        }
        saveCurrentToHistory()
    }

    fun setLocationPermissionGranted(granted: Boolean) {
        _uiState.update { it.copy(hasLocationPermission = granted) }
    }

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

    fun setGpsStatus(status: GpsStatus) {
        _uiState.update { it.copy(gpsStatus = status) }
    }

    fun setLiveLocationActive(active: Boolean) {
        _uiState.update { it.copy(isLiveLocationActive = active) }
    }

    fun showStatusMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    // ── Offline Coordinate Search & Camera ─────────────────────────────────
    fun toggleSearchBarExpanded(expanded: Boolean? = null) {
        _uiState.update {
            val next = expanded ?: !it.isSearchBarExpanded
            it.copy(isSearchBarExpanded = next, errorMessage = null)
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun updateCrosshairViewport(center: GeoPoint, zoom: Double, metersPerPx: Float = 0f) {
        _uiState.update { current ->
            val nextMeters = if (metersPerPx > 0f && metersPerPx.isFinite()) metersPerPx else current.currentMetersPerPx
            val sameLat = kotlin.math.abs(current.crosshairGeoPoint.latitude - center.latitude) < 1e-7
            val sameLon = kotlin.math.abs(current.crosshairGeoPoint.longitude - center.longitude) < 1e-7
            val sameZoom = kotlin.math.abs(current.currentZoomLevel - zoom) < 0.005
            val sameMeters = kotlin.math.abs(current.currentMetersPerPx - nextMeters) < 0.002f
            if (sameLat && sameLon && sameZoom && sameMeters) {
                current
            } else {
                current.copy(
                    crosshairGeoPoint = center,
                    currentZoomLevel = zoom,
                    currentMetersPerPx = nextMeters,
                )
            }
        }
    }

    fun runSearch() {
        val query = _uiState.value.searchQuery.trim()
        if (query.isEmpty()) return
        val result = PlaceSearchService.resolveOffline(query)
        if (result != null) {
            _uiState.update {
                it.copy(
                    isSearching = false,
                    isSearchBarExpanded = false,
                    step = MapNokshaStep.MAP,
                    mapCameraTarget = result.point,
                    mapCameraZoom = result.recommendedZoom,
                    mapMoveVersion = it.mapMoveVersion + 1,
                    statusMessage = "স্থানাঙ্কে যাওয়া হয়েছে: ${result.displayName}",
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    isSearching = false,
                    errorMessage = "সঠিক Lat, Lng লিখুন বা Google Maps লিংক পেস্ট করুন (যেমন: 22.3569, 91.7832)",
                )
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

    fun resetMapOrientation() {
        _uiState.update { it.copy(mapResetOrientationVersion = it.mapResetOrientationVersion + 1) }
    }

    fun fitToOverlayBounds() {
        _uiState.update { it.copy(fitToOverlayVersion = it.fitToOverlayVersion + 1) }
    }

    // ── Sheet Loading & History ────────────────────────────────────────────
    fun loadSheetFromUri(uri: Uri) {
        val context = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update {
                it.copy(isLoading = true, showSourceDialog = false, errorMessage = null, statusMessage = null)
            }
            try {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                val fileName = withContext(Dispatchers.IO) {
                    MapImageProcessor.getDisplayName(context, uri)
                }
                val cacheKey = UUID.randomUUID().toString().take(12)
                val loaded = withContext(Dispatchers.IO) {
                    MapImageProcessor.loadFromUri(context, uri, slotNumber = 99, cacheKey = cacheKey)
                }
                applyLoadedSheet(
                    fileName = fileName,
                    rawBitmap = loaded.bitmap,
                    refLum = loaded.referencePaperLum,
                    uriString = uri.toString(),
                    isSample = false,
                    cachedPdfPath = loaded.cachedPdfPath,
                    pdfPageWidthPt = loaded.pdfPageWidthPt,
                    pdfPageHeightPt = loaded.pdfPageHeightPt,
                )
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "নকশা লোড করা যায়নি: ${e.message ?: "অজানা ত্রুটি"}",
                    )
                }
            }
        }
    }

    fun loadSampleSheet() {
        val context = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update {
                it.copy(isLoading = true, showSourceDialog = false, errorMessage = null, statusMessage = null)
            }
            try {
                val loaded = withContext(Dispatchers.IO) {
                    MapImageProcessor.loadFromAssetPdf(context, MapNokshaUiState.SAMPLE_ASSET_NAME)
                }
                applyLoadedSheet(
                    fileName = "হাশিমপুর-৭ (নমুনা)",
                    rawBitmap = loaded.bitmap,
                    refLum = loaded.referencePaperLum,
                    uriString = null,
                    isSample = true,
                    cachedPdfPath = loaded.cachedPdfPath,
                    pdfPageWidthPt = loaded.pdfPageWidthPt,
                    pdfPageHeightPt = loaded.pdfPageHeightPt,
                )
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "নমুনা নকশা খোলা যায়নি: ${e.message ?: "অজানা ত্রুটি"}",
                    )
                }
            }
        }
    }

    fun restoreFromHistory(entry: MapNokshaHistoryEntry) {
        val context = getApplication<Application>()
        viewModelScope.launch {
            _uiState.update {
                it.copy(isLoading = true, showHistorySheet = false, errorMessage = null)
            }
            try {
                val activeCacheKey = entry.id.take(12)
                val loaded = withContext(Dispatchers.IO) {
                    if (entry.isSample || entry.sheetUri == null) {
                        MapImageProcessor.loadFromAssetPdf(context, MapNokshaUiState.SAMPLE_ASSET_NAME)
                    } else {
                        MapImageProcessor.loadFromUri(context, Uri.parse(entry.sheetUri), slotNumber = 99, cacheKey = activeCacheKey)
                    }
                }
                val scaledSource = withContext(Dispatchers.Default) {
                    downscaleIfNeeded(loaded.bitmap, maxDim = 2200)
                }
                cachedReferencePaperLum = loaded.referencePaperLum
                val inkStyle = NokshaInkStyle.fromId(entry.colorId)
                val display = withContext(Dispatchers.Default) {
                    buildDisplayBitmap(
                        source = scaledSource,
                        style = inkStyle,
                        refLum = loaded.referencePaperLum,
                        cleanBorder = _uiState.value.cleanOuterBorder,
                    )
                }
                // Restore stacked extra layers safely (skipping any whose URI is no longer readable)
                val restoredExtras = buildList {
                    entry.extraLayers.forEachIndexed { idx, rec ->
                        runCatching {
                            val extraLoaded = withContext(Dispatchers.IO) {
                                if (rec.isSample || rec.sheetUri == null) {
                                    MapImageProcessor.loadFromAssetPdf(context, MapNokshaUiState.SAMPLE_ASSET_NAME)
                                } else {
                                    MapImageProcessor.loadFromUri(
                                        context,
                                        Uri.parse(rec.sheetUri),
                                        slotNumber = 100 + idx,
                                        cacheKey = rec.id.take(12),
                                    )
                                }
                            }
                            val extraSrc = withContext(Dispatchers.Default) {
                                downscaleIfNeeded(extraLoaded.bitmap, maxDim = 2000)
                            }
                            val extraStyle = NokshaInkStyle.fromId(rec.colorId)
                            val extraDisp = withContext(Dispatchers.Default) {
                                buildDisplayBitmap(
                                    source = extraSrc,
                                    style = extraStyle,
                                    refLum = extraLoaded.referencePaperLum,
                                    cleanBorder = _uiState.value.cleanOuterBorder,
                                )
                            }
                            add(
                                GeoReferencedSheet(
                                    id = rec.id,
                                    fileName = rec.title,
                                    uriString = rec.sheetUri,
                                    isSample = rec.isSample,
                                    inkStyle = extraStyle,
                                    sourceBitmap = extraSrc,
                                    displayBitmap = extraDisp,
                                    refPaperLum = extraLoaded.referencePaperLum,
                                    mode = runCatching { MapNokshaMode.valueOf(rec.modeName) }.getOrDefault(MapNokshaMode.TWO_POINT),
                                    sheetPoints = rec.sheetPoints,
                                    mapPoints = rec.mapPoints,
                                    isVisible = rec.isVisible,
                                    labelTag = rec.labelTag,
                                    opacity = rec.opacity,
                                    isLocked = rec.isLocked,
                                    scaleInchesPerMile = rec.scaleInchesPerMile,
                                    adjustment = OverlayAdjustment(
                                        offsetEastMeters = rec.adjustOffsetEastM,
                                        offsetNorthMeters = rec.adjustOffsetNorthM,
                                        rotationDeg = rec.adjustRotationDeg,
                                        scaleFactor = rec.adjustScaleFactor.coerceIn(0.75f, 1.30f),
                                    ),
                                    cachedPdfPath = extraLoaded.cachedPdfPath,
                                    pdfPageWidthPt = extraLoaded.pdfPageWidthPt,
                                    pdfPageHeightPt = extraLoaded.pdfPageHeightPt,
                                )
                            )
                        }
                    }
                }
                val restoredMode = runCatching { MapNokshaMode.valueOf(entry.modeName) }
                    .getOrDefault(MapNokshaMode.TWO_POINT)
                val restoredPlots = if (entry.plots.isNotEmpty()) entry.plots else listOf(
                    MeasuredPlot(id = "plot_1", label = "দাগ ১", colorArgb = DEFAULT_PLOT_COLORS.first())
                )
                undoStack.clear()
                redoStack.clear()
                adjustUndoStack.clear()
                _uiState.update {
                    it.copy(
                        sessionId = entry.id,
                        sheetFileName = entry.title,
                        sheetUriString = entry.sheetUri,
                        isSampleSheet = entry.isSample,
                        mode = restoredMode,
                        sheetInkStyle = inkStyle,
                        sourceBitmap = scaledSource,
                        displayBitmap = display,
                        cachedPdfPath = loaded.cachedPdfPath,
                        pdfPageWidthPt = loaded.pdfPageWidthPt,
                        pdfPageHeightPt = loaded.pdfPageHeightPt,
                        referencePaperLum = loaded.referencePaperLum,
                        sheetHdTile = null,
                        mapHdTile = null,
                        mapBlendRatio = entry.mapBlendRatio,
                        sheetPoints = entry.sheetPoints,
                        mapPoints = entry.mapPoints,
                        overlayAdjustment = OverlayAdjustment(
                            offsetEastMeters = entry.adjustOffsetEastM,
                            offsetNorthMeters = entry.adjustOffsetNorthM,
                            rotationDeg = entry.adjustRotationDeg,
                            scaleFactor = entry.adjustScaleFactor.coerceIn(0.75f, 1.30f),
                        ),
                        activeLayerTag = entry.activeLayerTag,
                        isActiveLayerLocked = entry.isActiveLayerLocked,
                        activeSheetScale = entry.activeSheetScale,
                        canUndoAdjust = false,
                        showAdjustPanel = false,
                        extraSheets = restoredExtras,
                        isAddingExtraSheet = false,
                        plots = restoredPlots,
                        activePlotIndex = 0,
                        tapePoints = emptyList(),
                        canUndoMeasure = false,
                        canRedoMeasure = false,
                        step = MapNokshaStep.MAP,
                        workspaceMode = MapWorkspaceMode.OVERLAY,
                        isOverlayVisible = true,
                        isLoading = false,
                        fitToOverlayVersion = it.fitToOverlayVersion + 1,
                        statusMessage = "‘${entry.title}’ (${toBengaliDigits(restoredExtras.size + 1)} লেয়ার) হিস্ট্রি থেকে খোলা হয়েছে",
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "হিস্ট্রি খোলা যায়নি (ফাইলটি সরানো হতে পারে): ${e.message ?: ""}",
                    )
                }
            }
        }
    }

    fun deleteHistoryEntry(id: String) {
        val updated = historyRepo.delete(id)
        _uiState.update { it.copy(historyEntries = updated) }
    }

    private fun saveCurrentToHistory() {
        val s = _uiState.value
        if (!s.hasSheet || s.mapPoints.isEmpty()) return
        val extraRecords = s.extraSheets.map { layer ->
            SavedExtraLayerRecord(
                id = layer.id,
                title = layer.fileName,
                labelTag = layer.labelTag,
                modeName = layer.mode.name,
                sheetUri = layer.uriString,
                isSample = layer.isSample,
                colorId = layer.inkStyle.id,
                opacity = layer.opacity,
                isVisible = layer.isVisible,
                isLocked = layer.isLocked,
                scaleInchesPerMile = layer.scaleInchesPerMile,
                sheetPoints = layer.sheetPoints,
                mapPoints = layer.mapPoints,
                adjustOffsetEastM = layer.adjustment.offsetEastMeters,
                adjustOffsetNorthM = layer.adjustment.offsetNorthMeters,
                adjustRotationDeg = layer.adjustment.rotationDeg,
                adjustScaleFactor = layer.adjustment.scaleFactor,
            )
        }
        val entry = MapNokshaHistoryEntry(
            id = s.sessionId,
            title = s.sheetFileName.ifBlank { "মৌজা নকশা" },
            timestampMillis = System.currentTimeMillis(),
            modeName = s.mode.name,
            sheetUri = s.sheetUriString,
            isSample = s.isSampleSheet,
            colorId = s.sheetInkStyle.id,
            mapBlendRatio = s.mapBlendRatio,
            sheetPoints = s.sheetPoints,
            mapPoints = s.mapPoints,
            plots = s.plots,
            adjustOffsetEastM = s.overlayAdjustment.offsetEastMeters,
            adjustOffsetNorthM = s.overlayAdjustment.offsetNorthMeters,
            adjustRotationDeg = s.overlayAdjustment.rotationDeg,
            adjustScaleFactor = s.overlayAdjustment.scaleFactor,
            activeLayerTag = s.activeLayerTag,
            isActiveLayerLocked = s.isActiveLayerLocked,
            activeSheetScale = s.activeSheetScale,
            extraLayers = extraRecords,
        )
        val updated = historyRepo.saveOrUpdate(entry)
        _uiState.update { it.copy(historyEntries = updated) }
    }

    private suspend fun applyLoadedSheet(
        fileName: String,
        rawBitmap: Bitmap,
        refLum: Float,
        uriString: String?,
        isSample: Boolean,
        cachedPdfPath: String? = null,
        pdfPageWidthPt: Float = 0f,
        pdfPageHeightPt: Float = 0f,
    ) {
        val current = _uiState.value
        val previousRefLum = cachedReferencePaperLum
        val shouldArchive = current.isAddingExtraSheet &&
            current.isGeoReferenced &&
            current.sourceBitmap != null &&
            current.displayBitmap != null

        val updatedExtras = if (shouldArchive) {
            val archived = GeoReferencedSheet(
                id = current.sessionId,
                fileName = current.sheetFileName.ifBlank { "নকশা ${toBengaliDigits(current.extraSheets.size + 1)}" },
                uriString = current.sheetUriString,
                isSample = current.isSampleSheet,
                inkStyle = current.sheetInkStyle,
                sourceBitmap = current.sourceBitmap!!,
                displayBitmap = current.displayBitmap!!,
                refPaperLum = previousRefLum,
                mode = current.mode,
                sheetPoints = current.sheetPoints,
                mapPoints = current.mapPoints,
                isVisible = current.isOverlayVisible,
                labelTag = current.activeLayerTag,
                opacity = current.sheetOpacity,
                isLocked = current.isActiveLayerLocked,
                scaleInchesPerMile = current.activeSheetScale,
                adjustment = current.overlayAdjustment,
                cachedPdfPath = current.cachedPdfPath,
                pdfPageWidthPt = current.pdfPageWidthPt,
                pdfPageHeightPt = current.pdfPageHeightPt,
            )
            current.extraSheets + archived
        } else {
            current.extraSheets
        }

        // Automatically pick a contrasting ink color when stacking multiple Mouza sheets
        val nextInkStyle = if (shouldArchive) {
            when (current.sheetInkStyle) {
                NokshaInkStyle.RED -> NokshaInkStyle.BLUE
                NokshaInkStyle.BLUE -> NokshaInkStyle.YELLOW
                NokshaInkStyle.YELLOW -> NokshaInkStyle.BLACK
                else -> NokshaInkStyle.RED
            }
        } else {
            current.sheetInkStyle
        }

        val scaledSource = withContext(Dispatchers.Default) {
            downscaleIfNeeded(rawBitmap, maxDim = 2200)
        }
        cachedReferencePaperLum = refLum
        val display = withContext(Dispatchers.Default) {
            buildDisplayBitmap(
                source = scaledSource,
                style = nextInkStyle,
                refLum = refLum,
                cleanBorder = current.cleanOuterBorder,
            )
        }
        if (!shouldArchive) {
            undoStack.clear()
            redoStack.clear()
        }
        adjustUndoStack.clear()
        _uiState.update {
            it.copy(
                sessionId = UUID.randomUUID().toString(),
                sheetFileName = fileName,
                sheetUriString = uriString,
                isSampleSheet = isSample,
                sheetInkStyle = nextInkStyle,
                sourceBitmap = scaledSource,
                displayBitmap = display,
                cachedPdfPath = cachedPdfPath,
                pdfPageWidthPt = pdfPageWidthPt,
                pdfPageHeightPt = pdfPageHeightPt,
                referencePaperLum = refLum,
                sheetHdTile = null,
                mapHdTile = null,
                sheetPoints = emptyList(),
                mapPoints = emptyList(),
                overlayAdjustment = OverlayAdjustment(),
                activeLayerTag = "",
                isActiveLayerLocked = false,
                activeSheetScale = current.pendingSheetScale,
                canUndoAdjust = false,
                showAdjustPanel = false,
                extraSheets = updatedExtras,
                isAddingExtraSheet = false,
                sheetHasInitialCamera = false,
                sheetCamera = CameraState(),
                workspaceMode = MapWorkspaceMode.OVERLAY,
                step = MapNokshaStep.SHEET,
                isOverlayVisible = true,
                isLoading = false,
                statusMessage = if (shouldArchive) {
                    "নতুন নকশা ‘$fileName’ (${formatMouzaScaleShort(current.pendingSheetScale)}) যোগ হয়েছে — আগের নকশাটি সংরক্ষিত"
                } else {
                    "‘$fileName’ লোড হয়েছে • স্কেল: ${formatMouzaScaleShort(current.pendingSheetScale)}"
                },
            )
        }
    }

    // ── Geo-Referencing Pin Actions ────────────────────────────────────────
    fun updateSheetCamera(camera: CameraState) {
        _uiState.update { it.copy(sheetCamera = camera, sheetHasInitialCamera = true) }
    }

    fun pinSheetPoint(point: PointFData) {
        _uiState.update { current ->
            val targetCount = current.mode.pointCount
            if (current.sheetPoints.size >= targetCount) {
                return@update current.copy(step = MapNokshaStep.MAP)
            }
            val updated = current.sheetPoints + point
            val autoAdvance = updated.size >= targetCount
            current.copy(
                sheetPoints = updated,
                step = if (autoAdvance) MapNokshaStep.MAP else MapNokshaStep.SHEET,
                statusMessage = if (autoAdvance) {
                    "নকশা শিটের ${toBengaliDigits(targetCount)}টি পয়েন্ট সম্পন্ন! এবার ম্যাপে একই পয়েন্ট বসান"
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
            if (current.mapPoints.size >= targetCount) {
                return@update current
            }
            val updated = current.mapPoints + geoPoint
            val done = updated.size >= targetCount && current.sheetPoints.size >= targetCount
            if (done) {
                shouldSaveHistory = true
                scaleHintMsg = computeScaleMismatchWarning(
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
                    done && scaleHintMsg != null -> scaleHintMsg
                    done -> "নকশা ম্যাপের ওপর বসানো হয়েছে! চাইলে ‘মাপুন’ বাটনে গিয়ে দাগ মাপুন"
                    else -> "ম্যাপে পয়েন্ট ${toBengaliDigits(updated.size)} বসানো হয়েছে"
                },
            )
        }
        if (shouldSaveHistory) {
            saveCurrentToHistory()
        }
    }

    private fun computeScaleMismatchWarning(
        sheetPoints: List<PointFData>,
        mapPoints: List<GeoPoint>,
        pdfPageWidthPt: Float,
        baseWidthPx: Int,
        selectedScaleInches: Float,
    ): String? {
        if (pdfPageWidthPt <= 0f || baseWidthPx <= 0 || selectedScaleInches <= 0f) return null
        if (sheetPoints.size < 2 || mapPoints.size < 2) return null
        val s1 = sheetPoints[0]
        val s2 = sheetPoints[1]
        val pxDist = kotlin.math.hypot((s2.x - s1.x).toDouble(), (s2.y - s1.y).toDouble())
        if (pxDist < 12.0) return null
        val sheetInches = pxDist * (pdfPageWidthPt / baseWidthPx.toDouble()) / 72.0
        if (sheetInches <= 0.01) return null
        val realMeters = GeoAreaCalculator.distanceMeters(mapPoints[0], mapPoints[1])
        if (realMeters < 2.0) return null
        val realFeet = realMeters * 3.28084
        val impliedScale = (sheetInches * 5280.0 / realFeet).toFloat()
        if (impliedScale !in 4f..250f) return null
        val relDiff = kotlin.math.abs(impliedScale - selectedScaleInches) / selectedScaleInches
        if (relDiff < 0.22f) return null
        val nearestPreset = com.example.model.COMMON_MOUZA_SCALES.minByOrNull { kotlin.math.abs(it - impliedScale) }
        val hint = if (nearestPreset != null && kotlin.math.abs(nearestPreset - impliedScale) / nearestPreset < 0.18f) {
            "সম্ভবত এটি ${formatMouzaScaleShort(nearestPreset)} স্কেলের নকশা"
        } else {
            "ম্যাপ অনুযায়ী স্কেল প্রায় ${toBengaliDigits(impliedScale.roundToInt())}\""
        }
        return "নকশা বসেছে • সতর্কতা: নির্বাচিত স্কেল ${formatMouzaScaleShort(selectedScaleInches)}, কিন্তু $hint"
    }

    fun undoLastPin() {
        if (_uiState.value.isActiveLayerLocked) {
            showStatusMessage("লেয়ারটি লক করা আছে — পয়েন্ট মুছতে আগে আনলক করুন")
            return
        }
        _uiState.update { current ->
            if (current.step == MapNokshaStep.SHEET) {
                if (current.sheetPoints.isEmpty()) current
                else current.copy(sheetPoints = current.sheetPoints.dropLast(1))
            } else {
                if (current.mapPoints.isEmpty()) current
                else current.copy(mapPoints = current.mapPoints.dropLast(1))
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

    // ── Non-Destructive Overlay Fine Adjustment (Move / Rotate / Scale) ────
    private fun pushAdjustUndo() {
        val current = _uiState.value.overlayAdjustment
        if (adjustUndoStack.lastOrNull() == current) return
        adjustUndoStack.addLast(current)
        if (adjustUndoStack.size > 30) adjustUndoStack.removeFirst()
    }

    fun captureAdjustUndo() {
        if (_uiState.value.isActiveLayerLocked) return
        pushAdjustUndo()
        _uiState.update { it.copy(canUndoAdjust = adjustUndoStack.isNotEmpty()) }
    }

    fun undoOverlayAdjustment() {
        if (adjustUndoStack.isEmpty()) return
        val prev = adjustUndoStack.removeLast()
        _uiState.update {
            it.copy(
                overlayAdjustment = prev,
                canUndoAdjust = adjustUndoStack.isNotEmpty(),
            )
        }
    }

    fun toggleAdjustPanel() {
        val current = _uiState.value
        if (!current.isGeoReferenced) {
            _uiState.update {
                it.copy(statusMessage = "আগে নকশাটি ম্যাপের ওপর বসান, তারপর এডজাস্ট করুন")
            }
            return
        }
        val nextShow = !current.showAdjustPanel
        _uiState.update {
            it.copy(
                showAdjustPanel = nextShow,
                isOverlayVisible = if (nextShow) true else it.isOverlayVisible,
                step = if (nextShow) MapNokshaStep.MAP else it.step,
            )
        }
        if (!nextShow) {
            saveCurrentToHistory()
        }
    }

    fun closeAdjustPanel() {
        val wasOpen = _uiState.value.showAdjustPanel
        _uiState.update { it.copy(showAdjustPanel = false) }
        if (wasOpen) saveCurrentToHistory()
    }

    fun nudgeOverlay(screenRightMeters: Double, screenUpMeters: Double, mapOrientationDeg: Float = 0f) {
        if (_uiState.value.isActiveLayerLocked) {
            showStatusMessage("লেয়ারটি লক করা আছে — সরাতে আগে আনলক করুন")
            return
        }
        pushAdjustUndo()
        // Rotate screen-space delta by -mapOrientationDeg so arrows match what the user sees on screen
        val rad = Math.toRadians(-mapOrientationDeg.toDouble())
        val cosA = kotlin.math.cos(rad)
        val sinA = kotlin.math.sin(rad)
        val eastDelta = screenRightMeters * cosA + screenUpMeters * sinA
        val northDelta = -screenRightMeters * sinA + screenUpMeters * cosA
        _uiState.update { current ->
            val adj = current.overlayAdjustment
            current.copy(
                overlayAdjustment = adj.copy(
                    offsetEastMeters = adj.offsetEastMeters + eastDelta,
                    offsetNorthMeters = adj.offsetNorthMeters + northDelta,
                ),
                canUndoAdjust = adjustUndoStack.isNotEmpty(),
            )
        }
    }

    fun cycleNudgeStep() {
        _uiState.update { current ->
            val steps = OverlayAdjustment.NUDGE_STEPS
            val idx = steps.indexOfFirst { kotlin.math.abs(it - current.overlayAdjustment.nudgeStepMeters) < 0.05f }
            val next = steps[(idx + 1) % steps.size]
            current.copy(overlayAdjustment = current.overlayAdjustment.copy(nudgeStepMeters = next))
        }
    }

    fun adjustOverlayRotation(deltaDeg: Float) {
        if (_uiState.value.isActiveLayerLocked) return
        pushAdjustUndo()
        _uiState.update { current ->
            val adj = current.overlayAdjustment
            val next = (adj.rotationDeg + deltaDeg).coerceIn(-45f, 45f)
            current.copy(
                overlayAdjustment = adj.copy(rotationDeg = next),
                canUndoAdjust = adjustUndoStack.isNotEmpty(),
            )
        }
    }

    fun setOverlayRotation(deg: Float) {
        if (_uiState.value.isActiveLayerLocked) return
        _uiState.update { current ->
            current.copy(
                overlayAdjustment = current.overlayAdjustment.copy(rotationDeg = deg.coerceIn(-45f, 45f))
            )
        }
    }

    fun adjustOverlayScale(delta: Float) {
        if (_uiState.value.isActiveLayerLocked) return
        pushAdjustUndo()
        _uiState.update { current ->
            val adj = current.overlayAdjustment
            val next = (adj.scaleFactor + delta).coerceIn(0.75f, 1.30f)
            current.copy(
                overlayAdjustment = adj.copy(scaleFactor = next),
                canUndoAdjust = adjustUndoStack.isNotEmpty(),
            )
        }
    }

    fun setOverlayScale(scale: Float) {
        if (_uiState.value.isActiveLayerLocked) return
        _uiState.update { current ->
            current.copy(
                overlayAdjustment = current.overlayAdjustment.copy(scaleFactor = scale.coerceIn(0.75f, 1.30f))
            )
        }
    }

    fun resetOverlayAdjustment() {
        if (_uiState.value.isActiveLayerLocked) {
            showStatusMessage("লেয়ারটি লক করা আছে — রিসেট করতে আগে আনলক করুন")
            return
        }
        pushAdjustUndo()
        _uiState.update { current ->
            current.copy(
                overlayAdjustment = OverlayAdjustment(nudgeStepMeters = current.overlayAdjustment.nudgeStepMeters),
                canUndoAdjust = adjustUndoStack.isNotEmpty(),
                statusMessage = "নকশার অবস্থান ও রোটেশন মূল অবস্থায় রিসেট হয়েছে",
            )
        }
        saveCurrentToHistory()
    }

    // ── Plot Rename & Background KMZ Export ────────────────────────────────
    fun requestRenamePlot(index: Int) {
        _uiState.update { it.copy(renamePlotIndex = index.coerceIn(0, it.plots.lastIndex)) }
    }

    fun dismissRenamePlot() {
        _uiState.update { it.copy(renamePlotIndex = null) }
    }

    fun confirmRenamePlot(index: Int, newLabel: String) {
        val clean = newLabel.trim().take(28)
        if (clean.isEmpty()) {
            dismissRenamePlot()
            return
        }
        _uiState.update { current ->
            if (index !in current.plots.indices) return@update current.copy(renamePlotIndex = null)
            val updated = current.plots.toMutableList().apply {
                set(index, get(index).copy(label = clean))
            }
            current.copy(plots = updated, renamePlotIndex = null)
        }
        saveCurrentToHistory()
    }

    fun exportKmzInBackground() {
        val state = _uiState.value
        if (state.isExportingKmz) return
        val context = getApplication<Application>()
        val layers = buildList {
            state.extraSheets.forEach { extra ->
                if (extra.isVisible && extra.sheetPoints.size >= 2 && extra.effectiveMapPoints.size >= 2) {
                    add(
                        KmzLayerInput(
                            name = extra.labelTag.ifBlank { extra.fileName },
                            bitmap = extra.displayBitmap,
                            sheetPoints = extra.sheetPoints,
                            mapPoints = extra.effectiveMapPoints,
                            opacity = extra.opacity,
                        )
                    )
                }
            }
            val activeBmp = state.displayBitmap
            if (state.isOverlayVisible && activeBmp != null && state.sheetPoints.size >= 2 && state.effectiveMapPoints.size >= 2) {
                add(
                    KmzLayerInput(
                        name = state.activeLayerTag.ifBlank { state.sheetFileName.ifBlank { "মৌজা নকশা" } },
                        bitmap = activeBmp,
                        sheetPoints = state.sheetPoints,
                        mapPoints = state.effectiveMapPoints,
                        opacity = state.sheetOpacity,
                    )
                )
            }
        }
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
                it.copy(
                    showExportSheet = false,
                    isExportingKmz = true,
                    statusMessage = "সঠিক অবস্থানে KMZ তৈরি হচ্ছে...",
                )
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
                _uiState.update {
                    it.copy(errorMessage = "KMZ এক্সপোর্ট করা যায়নি: ${err.message ?: ""}")
                }
            }
            _uiState.update { it.copy(isExportingKmz = false) }
        }
    }

    // ── Measure Mode: Plot & Tape Actions ──────────────────────────────────
    private fun pushMeasureSnapshot(state: MapNokshaUiState) {
        undoStack.addLast(
            MeasureSnapshot(
                plots = state.plots.map { it.copy(points = it.points.toList()) },
                activePlotIndex = state.activePlotIndex,
                tapePoints = state.tapePoints.toList(),
            )
        )
        if (undoStack.size > 40) undoStack.removeFirst()
        redoStack.clear()
    }

    fun onMapTappedInMeasureMode(point: GeoPoint) {
        val current = _uiState.value
        when (current.measureTool) {
            MeasureTool.PAN_ZOOM -> return
            MeasureTool.PLOT_AREA -> {
                pushMeasureSnapshot(current)
                val updatedPlots = current.plots.toMutableList()
                val idx = current.activePlotIndex.coerceIn(0, updatedPlots.lastIndex)
                val target = updatedPlots[idx]
                updatedPlots[idx] = target.copy(points = target.points + point)
                _uiState.update {
                    it.copy(
                        plots = updatedPlots,
                        canUndoMeasure = undoStack.isNotEmpty(),
                        canRedoMeasure = false,
                    )
                }
                if (updatedPlots[idx].points.size >= 3) {
                    saveCurrentToHistory()
                }
            }
            MeasureTool.TAPE_DISTANCE -> {
                pushMeasureSnapshot(current)
                _uiState.update {
                    it.copy(
                        tapePoints = it.tapePoints + point,
                        canUndoMeasure = undoStack.isNotEmpty(),
                        canRedoMeasure = false,
                    )
                }
            }
        }
    }

    fun onPlotVertexDragged(plotIndex: Int, vertexIndex: Int, newPoint: GeoPoint) {
        _uiState.update { current ->
            if (plotIndex !in current.plots.indices) return@update current
            val plot = current.plots[plotIndex]
            if (vertexIndex !in plot.points.indices) return@update current
            val updatedPts = plot.points.toMutableList().apply { set(vertexIndex, newPoint) }
            val updatedPlots = current.plots.toMutableList().apply {
                set(plotIndex, plot.copy(points = updatedPts))
            }
            current.copy(plots = updatedPlots)
        }
    }

    fun onTapeVertexDragged(vertexIndex: Int, newPoint: GeoPoint) {
        _uiState.update { current ->
            if (vertexIndex !in current.tapePoints.indices) return@update current
            val updated = current.tapePoints.toMutableList().apply { set(vertexIndex, newPoint) }
            current.copy(tapePoints = updated)
        }
    }

    fun onVertexDragFinished() {
        saveCurrentToHistory()
    }

    fun undoMeasure() {
        if (undoStack.isEmpty()) return
        val current = _uiState.value
        redoStack.addLast(
            MeasureSnapshot(
                plots = current.plots.map { it.copy(points = it.points.toList()) },
                activePlotIndex = current.activePlotIndex,
                tapePoints = current.tapePoints.toList(),
            )
        )
        val prev = undoStack.removeLast()
        _uiState.update {
            it.copy(
                plots = prev.plots,
                activePlotIndex = prev.activePlotIndex.coerceIn(0, prev.plots.lastIndex),
                tapePoints = prev.tapePoints,
                canUndoMeasure = undoStack.isNotEmpty(),
                canRedoMeasure = redoStack.isNotEmpty(),
            )
        }
    }

    fun redoMeasure() {
        if (redoStack.isEmpty()) return
        val current = _uiState.value
        undoStack.addLast(
            MeasureSnapshot(
                plots = current.plots.map { it.copy(points = it.points.toList()) },
                activePlotIndex = current.activePlotIndex,
                tapePoints = current.tapePoints.toList(),
            )
        )
        val next = redoStack.removeLast()
        _uiState.update {
            it.copy(
                plots = next.plots,
                activePlotIndex = next.activePlotIndex.coerceIn(0, next.plots.lastIndex),
                tapePoints = next.tapePoints,
                canUndoMeasure = undoStack.isNotEmpty(),
                canRedoMeasure = redoStack.isNotEmpty(),
            )
        }
    }

    fun addNewPlot() {
        val current = _uiState.value
        pushMeasureSnapshot(current)
        val nextNumber = current.plots.size + 1
        val color = DEFAULT_PLOT_COLORS[(nextNumber - 1) % DEFAULT_PLOT_COLORS.size]
        val newPlot = MeasuredPlot(
            id = "plot_${UUID.randomUUID().toString().take(6)}",
            label = "দাগ ${toBengaliDigits(nextNumber)}",
            colorArgb = color,
        )
        _uiState.update {
            it.copy(
                plots = it.plots + newPlot,
                activePlotIndex = it.plots.size,
                measureTool = MeasureTool.PLOT_AREA,
                canUndoMeasure = undoStack.isNotEmpty(),
                canRedoMeasure = false,
            )
        }
    }

    fun selectPlot(index: Int) {
        _uiState.update {
            it.copy(
                activePlotIndex = index.coerceIn(0, it.plots.lastIndex),
                measureTool = MeasureTool.PLOT_AREA,
            )
        }
    }

    fun clearActivePlot() {
        val current = _uiState.value
        pushMeasureSnapshot(current)
        if (current.measureTool == MeasureTool.TAPE_DISTANCE) {
            _uiState.update {
                it.copy(
                    tapePoints = emptyList(),
                    canUndoMeasure = undoStack.isNotEmpty(),
                    canRedoMeasure = false,
                )
            }
            saveCurrentToHistory()
            return
        }
        val updatedPlots = current.plots.toMutableList()
        val idx = current.activePlotIndex.coerceIn(0, updatedPlots.lastIndex)
        updatedPlots[idx] = updatedPlots[idx].copy(points = emptyList())
        _uiState.update {
            it.copy(
                plots = updatedPlots,
                canUndoMeasure = undoStack.isNotEmpty(),
                canRedoMeasure = false,
            )
        }
        saveCurrentToHistory()
    }

    // ── Styling & Opacity ──────────────────────────────────────────────────
    fun persistHistoryNow() {
        saveCurrentToHistory()
    }

    fun selectInkStyle(style: NokshaInkStyle) {
        val current = _uiState.value
        _uiState.update { it.copy(sheetInkStyle = style, showInkStyleMenu = false) }
        if (current.sheetInkStyle == style) return
        saveCurrentToHistory()
        sheetTileJob?.cancel()
        mapTileJob?.cancel()
        val source = current.sourceBitmap ?: return
        viewModelScope.launch {
            val recolored = withContext(Dispatchers.Default) {
                buildDisplayBitmap(
                    source = source,
                    style = style,
                    refLum = cachedReferencePaperLum,
                    cleanBorder = _uiState.value.cleanOuterBorder,
                )
            }
            _uiState.update {
                it.copy(
                    displayBitmap = recolored,
                    sheetHdTile = null,
                    mapHdTile = null,
                )
            }
        }
    }

    fun toggleCleanOuterBorder() {
        val current = _uiState.value
        val next = !current.cleanOuterBorder
        sheetTileJob?.cancel()
        mapTileJob?.cancel()
        _uiState.update {
            it.copy(
                cleanOuterBorder = next,
                sheetHdTile = null,
                mapHdTile = null,
                statusMessage = if (next) {
                    "চারপাশের বর্ডার অটো ক্লিন চালু হয়েছে"
                } else {
                    "মূল বর্ডার আবার দেখানো হচ্ছে"
                },
            )
        }
        val source = current.sourceBitmap ?: return
        viewModelScope.launch {
            val rebuilt = withContext(Dispatchers.Default) {
                buildDisplayBitmap(
                    source = source,
                    style = current.sheetInkStyle,
                    refLum = cachedReferencePaperLum,
                    cleanBorder = next,
                )
            }
            _uiState.update { it.copy(displayBitmap = rebuilt) }
        }
    }

    /**
     * Pantograph-style anti-hang dynamic HD sub-region PDF renderer for the Sheet tab.
     * Renders ONLY the zoomed visible crop (with overscan) into a memory-safe tile (~4-6MB).
     */
    fun requestSheetHdTile(
        baseLeft: Float,
        baseTop: Float,
        baseRight: Float,
        baseBottom: Float,
        desiredWidthPx: Float,
        desiredHeightPx: Float,
    ) {
        val state = _uiState.value
        val pdfPath = state.cachedPdfPath ?: return
        val baseBmp = state.sourceBitmap ?: return
        val pageW = state.pdfPageWidthPt
        val pageH = state.pdfPageHeightPt
        if (pageW <= 0f || pageH <= 0f) return

        val clampedLeft = baseLeft.coerceIn(0f, baseBmp.width.toFloat())
        val clampedTop = baseTop.coerceIn(0f, baseBmp.height.toFloat())
        val clampedRight = baseRight.coerceIn(clampedLeft, baseBmp.width.toFloat())
        val clampedBottom = baseBottom.coerceIn(clampedTop, baseBmp.height.toFloat())
        val regW = clampedRight - clampedLeft
        val regH = clampedBottom - clampedTop

        // Skip HD tile when zoomed out (full sheet already fits cleanly inside base bitmap)
        if (regW < 12f || regH < 12f || (regW >= baseBmp.width * 0.88f && regH >= baseBmp.height * 0.88f)) {
            sheetTileJob?.cancel()
            if (state.sheetHdTile != null) _uiState.update { it.copy(sheetHdTile = null) }
            return
        }

        // Fast-path: if current HD tile already covers this view at sharp resolution, skip re-render!
        val existing = state.sheetHdTile
        if (existing != null && existing.inkStyle == state.sheetInkStyle) {
            val covers = clampedLeft >= existing.baseLeft &&
                clampedTop >= existing.baseTop &&
                clampedRight <= existing.baseRight &&
                clampedBottom <= existing.baseBottom
            val existingW = (existing.baseRight - existing.baseLeft).coerceAtLeast(1f)
            val sharpEnough = existingW <= regW * 1.45f
            if (covers && sharpEnough) {
                sheetTileJob?.cancel()
                return
            }
        }

        val targetStyle = state.sheetInkStyle
        val refLum = state.referencePaperLum
        val context = getApplication<Application>()
        sheetTileJob?.cancel()
        sheetTileJob = viewModelScope.launch {
            delay(110L) // Snappy debounce so pinch/pan stays 60fps without perceptible wait
            val tile = renderAndTintPdfTile(
                context = context,
                pdfPath = pdfPath,
                pageW = pageW,
                pageH = pageH,
                baseW = baseBmp.width,
                baseH = baseBmp.height,
                left = clampedLeft,
                top = clampedTop,
                right = clampedRight,
                bottom = clampedBottom,
                desiredW = desiredWidthPx,
                desiredH = desiredHeightPx,
                inkStyle = targetStyle,
                refLum = refLum,
                dualLayer = false,
            ) ?: return@launch
            val latest = _uiState.value
            if (latest.cachedPdfPath == pdfPath && latest.sheetInkStyle == targetStyle) {
                _uiState.update { it.copy(sheetHdTile = tile) }
            }
        }
    }

    /**
     * Pantograph-style anti-hang dynamic HD sub-region PDF renderer for the live Satellite Map overlay.
     * Locked to the exact active homography so plot numbers stay razor-sharp without freezing the phone.
     */
    fun requestMapHdTile(
        baseLeft: Float,
        baseTop: Float,
        baseRight: Float,
        baseBottom: Float,
        desiredWidthPx: Float,
        desiredHeightPx: Float,
    ) {
        val state = _uiState.value
        val pdfPath = state.cachedPdfPath ?: return
        val baseBmp = state.sourceBitmap ?: return
        val pageW = state.pdfPageWidthPt
        val pageH = state.pdfPageHeightPt
        if (pageW <= 0f || pageH <= 0f || !state.isOverlayVisible || !state.isGeoReferenced) return

        // Add 25% overscan so tiny pans stay inside the crisp HD tile with zero re-render!
        val rawW = (baseRight - baseLeft).coerceAtLeast(1f)
        val rawH = (baseBottom - baseTop).coerceAtLeast(1f)
        val padX = rawW * 0.25f
        val padY = rawH * 0.25f
        val clampedLeft = (baseLeft - padX).coerceIn(0f, baseBmp.width.toFloat())
        val clampedTop = (baseTop - padY).coerceIn(0f, baseBmp.height.toFloat())
        val clampedRight = (baseRight + padX).coerceIn(clampedLeft, baseBmp.width.toFloat())
        val clampedBottom = (baseBottom + padY).coerceIn(clampedTop, baseBmp.height.toFloat())
        val regW = clampedRight - clampedLeft
        val regH = clampedBottom - clampedTop

        if (regW < 10f || regH < 10f || (rawW >= baseBmp.width * 0.86f && rawH >= baseBmp.height * 0.86f)) {
            mapTileJob?.cancel()
            if (state.mapHdTile != null) _uiState.update { it.copy(mapHdTile = null) }
            return
        }

        // Fast-path coverage skip: don't rebuild if existing tile already wraps the visible screen sharply
        val existing = state.mapHdTile
        if (existing != null && existing.inkStyle == state.sheetInkStyle) {
            val coversVisible = baseLeft >= existing.baseLeft &&
                baseTop >= existing.baseTop &&
                baseRight <= existing.baseRight &&
                baseBottom <= existing.baseBottom
            val existingW = (existing.baseRight - existing.baseLeft).coerceAtLeast(1f)
            val sharpEnough = existingW <= rawW * 1.95f
            if (coversVisible && sharpEnough) {
                mapTileJob?.cancel()
                return
            }
        }

        val targetStyle = state.sheetInkStyle
        val refLum = state.referencePaperLum
        val context = getApplication<Application>()
        mapTileJob?.cancel()
        mapTileJob = viewModelScope.launch {
            delay(130L) // Ultra-snappy debounce while keeping drag completely smooth
            val tile = renderAndTintPdfTile(
                context = context,
                pdfPath = pdfPath,
                pageW = pageW,
                pageH = pageH,
                baseW = baseBmp.width,
                baseH = baseBmp.height,
                left = clampedLeft,
                top = clampedTop,
                right = clampedRight,
                bottom = clampedBottom,
                desiredW = desiredWidthPx * 1.4f,
                desiredH = desiredHeightPx * 1.4f,
                inkStyle = targetStyle,
                refLum = refLum,
                dualLayer = true,
            ) ?: return@launch
            val latest = _uiState.value
            if (latest.cachedPdfPath == pdfPath && latest.sheetInkStyle == targetStyle) {
                _uiState.update { it.copy(mapHdTile = tile) }
            }
        }
    }

    private suspend fun renderAndTintPdfTile(
        context: Application,
        pdfPath: String,
        pageW: Float,
        pageH: Float,
        baseW: Int,
        baseH: Int,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        desiredW: Float,
        desiredH: Float,
        inkStyle: NokshaInkStyle,
        refLum: Float,
        dualLayer: Boolean,
    ): PdfHdTile? = withContext(Dispatchers.IO) {
        val safeMaxTileDim = MapImageProcessor.computeSafeTileMaxDim(context, dualLayer = dualLayer)
        val sub = runCatching {
            MapImageProcessor.renderPdfSubRegion(
                cachedPdfPath = pdfPath,
                pdfPageWidthPt = pageW,
                pdfPageHeightPt = pageH,
                baseWidthPx = baseW,
                baseHeightPx = baseH,
                baseLeft = left,
                baseTop = top,
                baseRight = right,
                baseBottom = bottom,
                desiredScreenWidthPx = desiredW,
                desiredScreenHeightPx = desiredH,
                maxTileDim = safeMaxTileDim,
            )
        }.getOrNull() ?: return@withContext null

        val cleanBorder = _uiState.value.cleanOuterBorder
        val finalBitmap = if (!inkStyle.isTransparentInk) {
            if (cleanBorder) {
                withContext(Dispatchers.Default) {
                    MapImageProcessor.cleanOuterTileEdges(
                        bitmap = sub.bitmap,
                        touchesLeft = left <= baseW * 0.04f,
                        touchesTop = top <= baseH * 0.04f,
                        touchesRight = right >= baseW * 0.96f,
                        touchesBottom = bottom >= baseH * 0.96f,
                        isTransparentInk = false,
                    )
                }
            } else sub.bitmap
        } else {
            // Keep boldStroke = false on zoomed vector tiles so tiny Bengali plot digits stay razor-sharp
            withContext(Dispatchers.Default) {
                val tinted = MapImageProcessor.extractTintedInkArgb(
                    source = sub.bitmap,
                    targetArgb = inkStyle.argb,
                    settings = InkSettings(cleanliness = 0.34f, boldStroke = false),
                    isTile = true,
                    referencePaperLum = refLum,
                )
                if (cleanBorder) {
                    MapImageProcessor.cleanOuterTileEdges(
                        bitmap = tinted,
                        touchesLeft = left <= baseW * 0.04f,
                        touchesTop = top <= baseH * 0.04f,
                        touchesRight = right >= baseW * 0.96f,
                        touchesBottom = bottom >= baseH * 0.96f,
                        isTransparentInk = true,
                    )
                } else tinted
            }
        }
        PdfHdTile(
            bitmap = finalBitmap,
            baseLeft = left,
            baseTop = top,
            baseRight = right,
            baseBottom = bottom,
            effectiveDpi = sub.effectiveDpi,
            inkStyle = inkStyle,
            loadedAtUptimeMs = android.os.SystemClock.uptimeMillis(),
        )
    }

    override fun onCleared() {
        sheetTileJob?.cancel()
        mapTileJob?.cancel()
        super.onCleared()
    }

    fun updateMapBlendRatio(ratio: Float) {
        _uiState.update { it.copy(mapBlendRatio = ratio.coerceIn(0f, 1f)) }
    }

    fun toggleCrosshair() {
        _uiState.update { it.copy(showCrosshair = !it.showCrosshair) }
    }

    fun toggleOverlayVisibility() {
        _uiState.update { it.copy(isOverlayVisible = !it.isOverlayVisible) }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
    }

    private fun downscaleIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxDim) return bitmap
        val scale = maxDim.toFloat() / longest.toFloat()
        val targetW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun buildDisplayBitmap(
        source: Bitmap,
        style: NokshaInkStyle,
        refLum: Float,
        cleanBorder: Boolean = true,
    ): Bitmap {
        val base = if (!style.isTransparentInk) {
            source
        } else {
            MapImageProcessor.extractTintedInkArgb(
                source = source,
                targetArgb = style.argb,
                settings = InkSettings(cleanliness = 0.34f, boldStroke = true),
                isTile = false,
                referencePaperLum = refLum,
            )
        }
        return if (cleanBorder) {
            MapImageProcessor.cleanOuterSheetBorders(
                bitmap = base,
                isTransparentInk = style.isTransparentInk,
            )
        } else {
            base
        }
    }
}
