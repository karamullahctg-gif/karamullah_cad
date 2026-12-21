package com.example.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.GeneratedReportResult
import com.example.data.HybridPdfExportResult
import com.example.data.HybridPdfExporter
import com.example.data.MapExportHelper
import com.example.data.OriginalResolutionExporter
import com.example.data.ReportViewScope
import com.example.data.SessionHistoryRepository
import com.example.data.SurveyReportGenerator
import com.example.data.SurveyReportMetadata
import com.example.model.AlignRelationHint
import com.example.model.AppStep
import com.example.model.CameraState
import com.example.model.CropRegionData
import com.example.model.DEFAULT_MOUZA_SCALE_INCHES
import com.example.model.FineTuneAdjust
import com.example.model.FineTunePrecision
import com.example.model.HighResTile
import com.example.model.InkSettings
import com.example.model.MapColorOption
import com.example.model.MapLayer
import com.example.model.PointFData
import com.example.model.SavedSession
import com.example.model.TransformMode
import com.example.model.formatMouzaScaleShort
import com.example.model.toBengaliDigits
import com.example.processing.AutoPantographMatcher
import com.example.processing.LensDistortionCorrector
import com.example.processing.MapImageProcessor
import com.example.processing.MeasureMode
import com.example.processing.MeasurementResult
import com.example.processing.PantographTransform
import com.example.processing.SubPixelCornerSnapper
import com.example.processing.SurveyMeasurementCalculator
import com.example.ui.components.LiveCameraBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

const val BUNDLED_HASIMPUR_ASSET = "21-Hasimpur-7_result_result.pdf"
const val BUNDLED_HASIMPUR_LABEL = "21-Hasimpur-7_result_result.pdf"

data class PantographUiState(
    val mode: TransformMode = TransformMode.TWO_POINT,
    val step: AppStep = AppStep.MAP_1,
    val layers: List<MapLayer> = listOf(
        MapLayer(
            id = "map_1",
            slotNumber = 1,
            fileName = BUNDLED_HASIMPUR_LABEL,
            bundledAssetName = BUNDLED_HASIMPUR_ASSET,
            colorOption = MapColorOption.RED,
        ),
        MapLayer(
            id = "map_2",
            slotNumber = 2,
            fileName = "",
            colorOption = MapColorOption.BLUE,
        ),
    ),
    val inkSettings: InkSettings = InkSettings(),
    val pantographCamera: CameraState = CameraState(),
    val hasPantographCamera: Boolean = false,
    val highResTile: HighResTile? = null,
    val secondaryHighResTile: HighResTile? = null,
    val isRenderingHdTile: Boolean = false,
    val autoMatchSummary: String? = null,
    val autoMatchConfidence: Int? = null,
    val autoMatchAfterLoad: Boolean = false,
    val alignHint: AlignRelationHint = AlignRelationHint.OVERLAP,
    val cornerSnapEnabled: Boolean = true,
    val rubberSheetEnabled: Boolean = false,
    val ransacProtectionEnabled: Boolean = true,
    val measureModeEnabled: Boolean = false,
    val measureMode: MeasureMode = MeasureMode.DISTANCE,
    val measureVertices: List<PointFData> = emptyList(),
    val map1PinZooms: List<Float> = emptyList(),
    val fineTune: FineTuneAdjust = FineTuneAdjust(),
    val fineTunePrecision: FineTunePrecision = FineTunePrecision.FINE,
    val splitFineTuneScale: Boolean = false,
    val isLoading: Boolean = false,
    val loadingMessage: String = "নকশা প্রস্তুত হচ্ছে...",
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val history: List<SavedSession> = emptyList(),
    val viewportWidth: Float = 0f,
    val viewportHeight: Float = 0f,
    val pendingPickerSlot: Int? = null,
    val pendingPickerScale: Float = DEFAULT_MOUZA_SCALE_INCHES,
    val activeColorSheetSlot: Int? = null,
    val showAddMapDialog: Boolean = false,
    val showHistoryDialog: Boolean = false,
    val showHelpDialog: Boolean = false,
    val showInkSheet: Boolean = false,
    val showFineTuneSheet: Boolean = false,
    val isFullScreenCanvas: Boolean = false,
    val crossfadeBalance: Float = 0.5f,
    val cropModeEnabled: Boolean = false,
    val cropHideOutside: Boolean = false,
    val cropRegionBase: CropRegionData? = null,
    val showReportDialog: Boolean = false,
    val showExportSheet: Boolean = false,
    val reportScope: ReportViewScope = ReportViewScope.FULL_MAP,
    val reportMetadata: SurveyReportMetadata = SurveyReportMetadata(),
    val reportResult: GeneratedReportResult? = null,
    val isGeneratingReport: Boolean = false,
    val showScaleDialog: Boolean = false,
    val showQualityReportDialog: Boolean = false,
    val lastPdfExport: HybridPdfExportResult? = null,
    val autoFocusHasimpurPlot: Boolean = true,
) {
    val map1: MapLayer get() = layers.first()
    val map2: MapLayer get() = layers.getOrElse(1) {
        MapLayer(id = "map_2", slotNumber = 2, fileName = "", colorOption = MapColorOption.BLUE)
    }
    val extraLayers: List<MapLayer> get() = if (layers.size > 2) layers.drop(2) else emptyList()

    val activeLayerForSingleView: MapLayer
        get() = if (step == AppStep.MAP_2) map2 else map1

    val alignmentReady: Boolean
        get() = map1.isLoaded &&
            map2.isLoaded &&
            map1.points.size >= mode.pointCount &&
            map2.points.size >= mode.pointCount

    val alignmentMetrics: PantographTransform.AlignmentMetrics?
        get() = PantographTransform.computeMetrics(map2.points, map1.points, mode)

    val qualityReport: PantographTransform.AlignmentQualityReport?
        get() = PantographTransform.computeQualityReport(
            srcPoints = map2.points,
            dstPoints = map1.points,
            mode = mode,
            fineTune = fineTune,
            map1ScaleInchesPerMile = map1.scaleInchesPerMile,
            map1PdfWidthPt = map1.pdfPageWidthPt,
            map1WidthPx = map1.width,
            map1HeightPx = map1.height,
            rubberSheetEnabled = rubberSheetEnabled,
            ransacProtectionEnabled = ransacProtectionEnabled,
        )

    val activeMeasureLayer: MapLayer
        get() = if (step == AppStep.MAP_2) map2 else map1

    val activeMeasureFeetPerBasePx: Float?
        get() = SurveyMeasurementCalculator.computeFeetPerBasePx(
            scaleInchesPerMile = activeMeasureLayer.scaleInchesPerMile,
            pdfPageWidthPt = activeMeasureLayer.pdfPageWidthPt,
            baseWidthPx = activeMeasureLayer.width,
        )

    val measurementResult: MeasurementResult
        get() = SurveyMeasurementCalculator.calculate(
            vertices = measureVertices,
            mode = measureMode,
            feetPerBasePx = activeMeasureFeetPerBasePx,
        )

    val liveMeasurePreviewText: String?
        get() {
            if (!measureModeEnabled || measureVertices.isEmpty() || !activeMeasureLayer.isLoaded) return null
            val cam = if (step == AppStep.PANTOGRAPH) pantographCamera else activeMeasureLayer.camera
            val curPt = PantographTransform.screenCenterToImagePoint(
                imgW = activeMeasureLayer.width,
                imgH = activeMeasureLayer.height,
                scale = cam.scale,
                offsetX = cam.offsetX,
                offsetY = cam.offsetY,
            )
            val last = measureVertices.last()
            val dPx = hypot(curPt.x - last.x, curPt.y - last.y)
            return SurveyMeasurementCalculator.formatEdgeLabel(dPx, activeMeasureFeetPerBasePx)
        }
}

class PantographViewModel(application: Application) : AndroidViewModel(application) {

    private val historyRepo = SessionHistoryRepository(application)
    private val _uiState = MutableStateFlow(
        PantographUiState(history = historyRepo.loadAll())
    )
    val uiState: StateFlow<PantographUiState> = _uiState.asStateFlow()

    private var reprocessJob: Job? = null
    private var tileJob: Job? = null
    private var lensJob: Job? = null
    private var pinJob: Job? = null
    val liveCameraBridge = LiveCameraBridge()

    init {
        loadBundledSampleIntoSlot(slotNumber = 1, focusPlotArea = true)
    }

    fun onViewportChanged(width: Float, height: Float) {
        if (width <= 1f || height <= 1f) return
        val prev = _uiState.value
        if (prev.viewportWidth == width && prev.viewportHeight == height) return
        _uiState.update { state ->
            var updated = state.copy(viewportWidth = width, viewportHeight = height)
            // Apply initial crisp zoom onto Hasimpur Sheet 7 plot grid once bitmap & viewport are ready
            val m1 = updated.map1
            if (updated.autoFocusHasimpurPlot && m1.isLoaded && !m1.hasInitialCamera) {
                updated = updated.copy(
                    layers = updated.layers.map {
                        if (it.slotNumber == 1) {
                            it.copy(
                                camera = computeHasimpurPlotCamera(it.width, it.height, width, height),
                                hasInitialCamera = true,
                            )
                        } else it
                    },
                    autoFocusHasimpurPlot = false,
                )
            }
            updated
        }
        scheduleHighResTileUpdate(delayMs = 80)
    }

    private fun computeHasimpurPlotCamera(
        imgW: Int,
        imgH: Int,
        viewW: Float,
        viewH: Float,
    ): CameraState {
        if (imgW <= 0 || imgH <= 0 || viewW <= 1f || viewH <= 1f) return CameraState()
        val fitScale = minOf(viewW / imgW, viewH / imgH)
        // Frame the crisp plot grid (upper-right plot cluster of Hasimpur Sheet 7) clearly
        val targetScale = fitScale * 4.4f
        val targetImgX = imgW * 0.655f
        val targetImgY = imgH * 0.258f
        val offsetX = (imgW / 2f - targetImgX) * targetScale
        val offsetY = (imgH / 2f - targetImgY) * targetScale
        return CameraState(scale = targetScale, offsetX = offsetX, offsetY = offsetY)
    }

    private fun computeFitCamera(imgW: Int, imgH: Int, viewW: Float, viewH: Float): CameraState {
        if (imgW <= 0 || imgH <= 0 || viewW <= 1f || viewH <= 1f) return CameraState()
        val fitScale = minOf(viewW / imgW, viewH / imgH) * 0.96f
        return CameraState(scale = fitScale, offsetX = 0f, offsetY = 0f)
    }

    private fun computeCameraToTargetImagePoint(
        targetX: Float,
        targetY: Float,
        scale: Float,
        imgW: Int,
        imgH: Int,
    ): CameraState {
        val offsetX = (imgW / 2f - targetX) * scale
        val offsetY = (imgH / 2f - targetY) * scale
        return CameraState(scale = scale, offsetX = offsetX, offsetY = offsetY)
    }

    private fun computeSmartFocusCameraForMap2(
        state: PantographUiState,
        nextPointIndex: Int,
    ): CameraState? {
        val m1 = state.map1
        val m2 = state.map2
        val vw = state.viewportWidth
        val vh = state.viewportHeight
        if (!m1.isLoaded || !m2.isLoaded || vw <= 1f || vh <= 1f) return null
        val m1W = m1.width.toFloat()
        val m1H = m1.height.toFloat()
        val m2W = m2.width.toFloat()
        val m2H = m2.height.toFloat()
        if (m1W <= 0f || m1H <= 0f || m2W <= 0f || m2H <= 0f) return null
        if (nextPointIndex < 0 || nextPointIndex >= m1.points.size) return null

        val fit1 = minOf(vw / m1W, vh / m1H)
        val fit2 = minOf(vw / m2W, vh / m2H)
        val recordedZoom = state.map1PinZooms.getOrNull(nextPointIndex)
        val desiredScale = if (recordedZoom != null && fit1 > 0.0001f) {
            fit2 * (recordedZoom / fit1).coerceIn(2.0f, 18.0f)
        } else {
            fit2 * 4.2f
        }
        val minScale = (fit2 * 0.45f).coerceAtLeast(0.08f)
        val maxScale = (fit2 * 60f).coerceAtLeast(24f)
        val targetScale = desiredScale.coerceIn(minScale, maxScale)

        val targetXY: Pair<Float, Float> = if (nextPointIndex == 0) {
            val p1 = m1.points[0]
            val u = (p1.x / m1W).coerceIn(0f, 1f)
            val v = (p1.y / m1H).coerceIn(0f, 1f)
            if (state.alignHint == AlignRelationHint.OVERLAP) {
                (u * m2W) to (v * m2H)
            } else {
                // Mirror across the nearest sheet boundary for adjacent mouza sheets
                val minHoriz = minOf(u, 1f - u)
                val minVert = minOf(v, 1f - v)
                if (minHoriz <= minVert) {
                    ((1f - u) * m2W) to (v * m2H)
                } else {
                    (u * m2W) to ((1f - v) * m2H)
                }
            }
        } else {
            val predictedBySimilarity = if (nextPointIndex >= 2 && m1.points.size >= 2 && m2.points.size >= 2) {
                val matrix = PantographTransform.buildAlignmentMatrix(
                    srcPoints = m1.points.take(2),
                    dstPoints = m2.points.take(2),
                    mode = TransformMode.TWO_POINT,
                )
                if (matrix != null) {
                    val srcPt = m1.points[nextPointIndex]
                    val pts = floatArrayOf(srcPt.x, srcPt.y)
                    matrix.mapPoints(pts)
                    pts[0] to pts[1]
                } else null
            } else null

            predictedBySimilarity ?: run {
                val m1p0 = m1.points[0]
                val m1pN = m1.points[nextPointIndex]
                val m2p0 = m2.points.firstOrNull() ?: return null
                val avgRatio = ((m2W / m1W) + (m2H / m1H)) * 0.5f
                val physicalScaleFactor = if (
                    m1.scaleInchesPerMile != null && m1.scaleInchesPerMile > 0f &&
                    m2.scaleInchesPerMile != null && m2.scaleInchesPerMile > 0f
                ) {
                    (m2.scaleInchesPerMile / m1.scaleInchesPerMile).coerceIn(0.25f, 4.0f)
                } else 1f
                val tx = m2p0.x + (m1pN.x - m1p0.x) * avgRatio * physicalScaleFactor
                val ty = m2p0.y + (m1pN.y - m1p0.y) * avgRatio * physicalScaleFactor
                tx to ty
            }
        }

        val clampedX = targetXY.first.coerceIn(0f, m2W)
        val clampedY = targetXY.second.coerceIn(0f, m2H)
        return computeCameraToTargetImagePoint(clampedX, clampedY, targetScale, m2.width, m2.height)
    }

    fun toggleAlignHint() {
        var shouldRefreshTile = false
        _uiState.update { state ->
            val nextHint = if (state.alignHint == AlignRelationHint.OVERLAP) {
                AlignRelationHint.ADJACENT
            } else {
                AlignRelationHint.OVERLAP
            }
            var updated = state.copy(alignHint = nextHint)
            val shouldRefocus = updated.step == AppStep.MAP_2 &&
                updated.map2.isLoaded &&
                updated.map2.points.isEmpty() &&
                updated.map1.points.isNotEmpty()
            val statusMsg = if (shouldRefocus) {
                val cam = computeSmartFocusCameraForMap2(updated, 0)
                if (cam != null) {
                    updated = updated.copy(
                        layers = updated.layers.map {
                            if (it.slotNumber == 2) it.copy(camera = cam, hasInitialCamera = true) else it
                        },
                        highResTile = null,
                    )
                    shouldRefreshTile = true
                }
                if (nextHint == AlignRelationHint.OVERLAP) {
                    "ওভারল্যাপ মোড: একই জায়গায় নেওয়া হয়েছে"
                } else {
                    "পাশের সিট মোড: বিপরীত সীমানায় নেওয়া হয়েছে"
                }
            } else {
                if (nextHint == AlignRelationHint.OVERLAP) {
                    "স্মার্ট ফোকাস: ওভারল্যাপ (একই এলাকা)"
                } else {
                    "স্মার্ট ফোকাস: পাশের সিট (সীমানা জোড়া)"
                }
            }
            updated.copy(statusMessage = statusMsg)
        }
        if (shouldRefreshTile) {
            scheduleHighResTileUpdate(delayMs = 35)
        }
    }

    fun toggleCornerSnap() {
        _uiState.update { state ->
            val next = !state.cornerSnapEnabled
            state.copy(
                cornerSnapEnabled = next,
                statusMessage = if (next) {
                    "সেন্টার/কর্নার স্ন্যাপ চালু (ক্রসিং, পিলার ও লাইনের মাঝখান)"
                } else {
                    "সেন্টার স্ন্যাপ বন্ধ (হুবহু ক্রসহেয়ারে বসবে)"
                },
            )
        }
    }

    fun loadBundledSampleIntoSlot(slotNumber: Int, focusPlotArea: Boolean = false) {
        val chosenScale = _uiState.value.pendingPickerScale
        viewModelScope.launch {
            _uiState.update {
                it.copy(isLoading = true, loadingMessage = "হাশিমপুর-৭ নকশা পরিষ্কার করা হচ্ছে...", errorMessage = null)
            }
            try {
                val context = getApplication<Application>()
                val layerColor = _uiState.value.layers.firstOrNull { it.slotNumber == slotNumber }?.colorOption
                    ?: if (slotNumber == 2) MapColorOption.BLUE else MapColorOption.RED
                val settings = _uiState.value.inkSettings
                val (loaded, tinted) = withContext(Dispatchers.Default) {
                    val src = MapImageProcessor.loadFromAssetPdf(context, BUNDLED_HASIMPUR_ASSET, pageIndex = 0)
                    val tint = MapImageProcessor.extractTintedInkBitmap(src.bitmap, layerColor, settings)
                    src to tint
                }
                applyLoadedBitmapToSlot(
                    slotNumber = slotNumber,
                    fileName = BUNDLED_HASIMPUR_LABEL,
                    sourceUri = null,
                    bundledAssetName = BUNDLED_HASIMPUR_ASSET,
                    loaded = loaded,
                    tintedBitmap = tinted,
                    selectedScale = chosenScale,
                    focusHasimpurPlot = focusPlotArea && slotNumber == 1,
                )
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "নকশা লোড করতে সমস্যা হয়েছে: ${e.localizedMessage ?: "অজানা ত্রুটি"}",
                    )
                }
            }
        }
    }

    fun loadUriIntoSlot(slotNumber: Int, uri: Uri) {
        val chosenScale = _uiState.value.pendingPickerScale
        viewModelScope.launch {
            _uiState.update {
                it.copy(isLoading = true, loadingMessage = "উচ্চ রেজোলিউশনে নকশা লোড হচ্ছে...", errorMessage = null)
            }
            try {
                val context = getApplication<Application>()
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                } catch (_: SecurityException) {
                    // Non-persistable URI from photo picker is still readable in current session
                }
                val fileName = withContext(Dispatchers.IO) { MapImageProcessor.getDisplayName(context, uri) }
                val layerColor = _uiState.value.layers.firstOrNull { it.slotNumber == slotNumber }?.colorOption
                    ?: defaultColorForSlot(slotNumber)
                val settings = _uiState.value.inkSettings
                val (loaded, tinted) = withContext(Dispatchers.Default) {
                    val src = MapImageProcessor.loadFromUri(context, uri, slotNumber = slotNumber, pageIndex = 0)
                    val tint = MapImageProcessor.extractTintedInkBitmap(src.bitmap, layerColor, settings)
                    src to tint
                }
                applyLoadedBitmapToSlot(
                    slotNumber = slotNumber,
                    fileName = fileName,
                    sourceUri = uri,
                    bundledAssetName = null,
                    loaded = loaded,
                    tintedBitmap = tinted,
                    selectedScale = chosenScale,
                    focusHasimpurPlot = false,
                )
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "ফাইল খোলা যায়নি: ${e.localizedMessage ?: "PDF বা ছবি চেক করুন"}",
                    )
                }
            }
        }
    }

    private fun applyLoadedBitmapToSlot(
        slotNumber: Int,
        fileName: String,
        sourceUri: Uri?,
        bundledAssetName: String?,
        loaded: MapImageProcessor.LoadedMapSource,
        tintedBitmap: Bitmap,
        selectedScale: Float,
        focusHasimpurPlot: Boolean,
    ) {
        _uiState.update { state ->
            val vw = state.viewportWidth
            val vh = state.viewportHeight
            val cam = if (vw > 1f && vh > 1f) {
                if (focusHasimpurPlot) {
                    computeHasimpurPlotCamera(tintedBitmap.width, tintedBitmap.height, vw, vh)
                } else {
                    computeFitCamera(tintedBitmap.width, tintedBitmap.height, vw, vh)
                }
            } else CameraState()

            val existing = state.layers.any { it.slotNumber == slotNumber }
            val newLayers = if (existing) {
                state.layers.map { layer ->
                    if (layer.slotNumber == slotNumber) {
                        layer.copy(
                            fileName = fileName,
                            sourceUri = sourceUri,
                            bundledAssetName = bundledAssetName,
                            cachedPdfPath = loaded.cachedPdfPath,
                            pdfPageWidthPt = loaded.pdfPageWidthPt,
                            pdfPageHeightPt = loaded.pdfPageHeightPt,
                            referencePaperLum = loaded.referencePaperLum,
                            sourceBitmap = loaded.bitmap,
                            tintedBitmap = tintedBitmap,
                            points = emptyList(),
                            camera = cam,
                            hasInitialCamera = vw > 1f && vh > 1f,
                            scaleInchesPerMile = selectedScale,
                            scaleAutoDetected = false,
                        )
                    } else layer
                }
            } else {
                state.layers + MapLayer(
                    id = "map_${slotNumber}_${UUID.randomUUID().toString().take(4)}",
                    slotNumber = slotNumber,
                    fileName = fileName,
                    sourceUri = sourceUri,
                    bundledAssetName = bundledAssetName,
                    cachedPdfPath = loaded.cachedPdfPath,
                    pdfPageWidthPt = loaded.pdfPageWidthPt,
                    pdfPageHeightPt = loaded.pdfPageHeightPt,
                    referencePaperLum = loaded.referencePaperLum,
                    sourceBitmap = loaded.bitmap,
                    tintedBitmap = tintedBitmap,
                    colorOption = defaultColorForSlot(slotNumber),
                    camera = cam,
                    hasInitialCamera = vw > 1f && vh > 1f,
                    scaleInchesPerMile = selectedScale,
                    scaleAutoDetected = false,
                )
            }
            val nextStep = when {
                slotNumber == 1 -> AppStep.MAP_1
                slotNumber == 2 -> AppStep.MAP_2
                else -> state.step
            }
            val draftState = state.copy(
                layers = newLayers,
                step = nextStep,
                map1PinZooms = if (slotNumber == 1) emptyList() else state.map1PinZooms,
                highResTile = null,
                secondaryHighResTile = null,
                autoMatchSummary = null,
                autoMatchConfidence = null,
                isLoading = false,
                errorMessage = null,
                autoFocusHasimpurPlot = focusHasimpurPlot && !(vw > 1f && vh > 1f),
            )
            val willAutoMatch = slotNumber == 2 && state.autoMatchAfterLoad
            val smartCam = if (slotNumber == 2 && !willAutoMatch && draftState.map1.points.isNotEmpty()) {
                computeSmartFocusCameraForMap2(draftState, 0)
            } else null
            val finalLayers = if (smartCam != null) {
                draftState.layers.map {
                    if (it.slotNumber == 2) it.copy(camera = smartCam, hasInitialCamera = true) else it
                }
            } else draftState.layers
            val scaleSuffix = " • স্কেল: ${formatMouzaScaleShort(selectedScale)}"
            val loadMsg = if (smartCam != null) {
                val hintLabel = if (draftState.alignHint == AlignRelationHint.OVERLAP) {
                    "পয়েন্ট ১-এর একই জায়গায়"
                } else {
                    "পাশের সিটের বিপরীত সীমানায়"
                }
                "নকশা ২ লোড হয়েছে$scaleSuffix — $hintLabel নেওয়া হয়েছে"
            } else {
                "নকশা ${toBengaliDigits(slotNumber)} লোড হয়েছে$scaleSuffix"
            }
            draftState.copy(
                layers = finalLayers,
                statusMessage = loadMsg,
            )
        }
        val shouldAutoMatch = slotNumber == 2 && _uiState.value.autoMatchAfterLoad
        if (shouldAutoMatch) {
            _uiState.update { it.copy(autoMatchAfterLoad = false) }
            runAutoPantograph()
        } else {
            scheduleHighResTileUpdate(delayMs = 35)
        }
    }

    private fun defaultColorForSlot(slot: Int): MapColorOption = when ((slot - 1) % MapColorOption.entries.size) {
        0 -> MapColorOption.RED
        1 -> MapColorOption.BLUE
        2 -> MapColorOption.GREEN
        3 -> MapColorOption.PURPLE
        else -> MapColorOption.ORANGE
    }

    fun selectMode(mode: TransformMode) {
        _uiState.update { state ->
            val trimmedLayers = state.layers.map {
                it.copy(points = it.points.take(mode.maxPoints))
            }
            state.copy(
                mode = mode,
                layers = trimmedLayers,
                map1PinZooms = state.map1PinZooms.take(mode.maxPoints),
                fineTune = FineTuneAdjust(),
                autoMatchSummary = null,
                autoMatchConfidence = null,
            )
        }
    }

    fun selectStep(step: AppStep) {
        pinJob?.cancel()
        _uiState.update { state ->
            val clearMeasure = (state.step == AppStep.MAP_2) != (step == AppStep.MAP_2)
            val clearedVertices = if (clearMeasure) emptyList() else state.measureVertices
            when (step) {
                AppStep.PANTOGRAPH -> {
                    if (!state.hasPantographCamera && state.map1.isLoaded) {
                        state.copy(
                            step = step,
                            pantographCamera = state.map1.camera,
                            hasPantographCamera = true,
                            measureVertices = clearedVertices,
                            highResTile = null,
                            secondaryHighResTile = null,
                        )
                    } else {
                        state.copy(
                            step = step,
                            measureVertices = clearedVertices,
                            highResTile = null,
                            secondaryHighResTile = null,
                        )
                    }
                }
                AppStep.MAP_2 -> {
                    val base = state.copy(
                        step = step,
                        measureVertices = clearedVertices,
                        highResTile = null,
                        secondaryHighResTile = null,
                    )
                    val nextIdx = base.map2.points.size
                    val smartCam = if (
                        base.map2.isLoaded &&
                        nextIdx < base.mode.maxPoints &&
                        base.map1.points.size > nextIdx
                    ) {
                        computeSmartFocusCameraForMap2(base, nextIdx)
                    } else null
                    if (smartCam != null) {
                        base.copy(
                            layers = base.layers.map {
                                if (it.slotNumber == 2) it.copy(camera = smartCam, hasInitialCamera = true) else it
                            },
                            statusMessage = "পয়েন্ট ${toBengaliDigits(nextIdx + 1)}-এর আনুমানিক জায়গায় নেওয়া হয়েছে",
                        )
                    } else base
                }
                AppStep.MAP_1 -> state.copy(step = step, highResTile = null, secondaryHighResTile = null)
            }
        }
        scheduleHighResTileUpdate(delayMs = 35)
    }

    fun swapMaps() {
        pinJob?.cancel()
        _uiState.update { state ->
            if (state.layers.size < 2) return@update state
            val m1 = state.layers[0]
            val m2 = state.layers[1]
            val swapped1 = m2.copy(
                id = "map_1",
                slotNumber = 1,
                colorOption = m1.colorOption,
            )
            val swapped2 = m1.copy(
                id = "map_2",
                slotNumber = 2,
                colorOption = m2.colorOption,
            )
            val updated = state.layers.toMutableList().apply {
                this[0] = swapped1
                this[1] = swapped2
            }
            state.copy(
                layers = updated,
                map1PinZooms = emptyList(),
                highResTile = null,
                secondaryHighResTile = null,
                autoMatchSummary = null,
                autoMatchConfidence = null,
                fineTune = FineTuneAdjust(),
                statusMessage = "নকশা ১ ও নকশা ২ অদলবদল হয়েছে",
            )
        }
        // Re-tint swapped bitmaps to match their slot's display color cleanly
        reprocessLayerColor(1)
        reprocessLayerColor(2)
    }

    fun runAutoPantograph() {
        val state = _uiState.value
        if (!state.map1.isLoaded) {
            _uiState.update { it.copy(pendingPickerSlot = 1, showAddMapDialog = true) }
            return
        }
        if (!state.map2.isLoaded) {
            _uiState.update {
                it.copy(
                    pendingPickerSlot = 2,
                    autoMatchAfterLoad = true,
                    showAddMapDialog = true,
                    statusMessage = "অটো প্যান্টাগ্রাফের জন্য নকশা ২ নির্বাচন করুন",
                )
            }
            return
        }
        val b1 = state.map1.tintedBitmap ?: return
        val b2 = state.map2.tintedBitmap ?: return
        val mode = state.mode

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    loadingMessage = "সীমানা রেখা মিলিয়ে অটো প্যান্টাগ্রাফ চলছে...",
                    errorMessage = null,
                )
            }
            try {
                val s1 = state.map1.scaleInchesPerMile
                val s2 = state.map2.scaleInchesPerMile
                val scaleHint = if (s1 != null && s1 > 0f && s2 != null && s2 > 0f) s1 / s2 else null
                val result = withContext(Dispatchers.Default) {
                    AutoPantographMatcher.matchMaps(b1, b2, mode, expectedScaleRatio = scaleHint)
                }
                if (result == null) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = "সীমানা রেখা যথেষ্ট স্পষ্ট নয় — ম্যানুয়াল ২ বা ৪ পয়েন্ট দিয়ে মিলান",
                        )
                    }
                    return@launch
                }
                val summary = "${result.relation.labelBn} • ${toBengaliDigits(result.confidencePercent)}%"
                val statusMsg = if (result.confidencePercent < 45) {
                    "$summary (দরকার হলে 'সূক্ষ্ম মেলানো' দিয়ে ঠিক করুন)"
                } else {
                    "অটো প্যান্টাগ্রাফ সম্পন্ন: $summary"
                }
                _uiState.update { st ->
                    val fitCam = if (st.viewportWidth > 1f && st.viewportHeight > 1f) {
                        val baseCam = computeFitCamera(st.map1.width, st.map1.height, st.viewportWidth, st.viewportHeight)
                        if (result.relation == AutoPantographMatcher.MatchRelation.OVERLAP) {
                            baseCam
                        } else {
                            // Slightly zoom out so adjacent stitched sheet fits comfortably alongside Map 1
                            baseCam.copy(scale = baseCam.scale * 0.58f)
                        }
                    } else st.map1.camera

                    st.copy(
                        layers = st.layers.map { layer ->
                            when (layer.slotNumber) {
                                1 -> layer.copy(points = result.map1Points)
                                2 -> layer.copy(points = result.map2Points)
                                else -> layer
                            }
                        },
                        step = AppStep.PANTOGRAPH,
                        pantographCamera = fitCam,
                        hasPantographCamera = true,
                        highResTile = null,
                        secondaryHighResTile = null,
                        fineTune = FineTuneAdjust(),
                        autoMatchSummary = summary,
                        autoMatchConfidence = result.confidencePercent,
                        isLoading = false,
                        statusMessage = statusMsg,
                    )
                }
                scheduleHighResTileUpdate(delayMs = 40)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "অটো মিল করতে সমস্যা হয়েছে: ${e.localizedMessage ?: "আবার চেষ্টা করুন"}",
                    )
                }
            }
        }
    }

    fun updateCamera(newCamera: CameraState) {
        _uiState.update { state ->
            when (state.step) {
                AppStep.PANTOGRAPH -> state.copy(
                    pantographCamera = newCamera,
                    hasPantographCamera = true,
                )
                AppStep.MAP_1 -> state.copy(
                    layers = state.layers.map {
                        if (it.slotNumber == 1) it.copy(camera = newCamera, hasInitialCamera = true) else it
                    }
                )
                AppStep.MAP_2 -> state.copy(
                    layers = state.layers.map {
                        if (it.slotNumber == 2) it.copy(camera = newCamera, hasInitialCamera = true) else it
                    }
                )
            }
        }
        scheduleHighResTileUpdate(delayMs = 25)
    }

    private fun scheduleHighResTileUpdate(delayMs: Long = 25L) {
        tileJob?.cancel()
        tileJob = viewModelScope.launch {
            delay(delayMs)
            val state = _uiState.value
            val viewW = state.viewportWidth
            val viewH = state.viewportHeight
            if (viewW <= 1f || viewH <= 1f) return@launch

            val context = getApplication<Application>()
            val settingsSnapshot = state.inkSettings
            val cx = viewW / 2f
            val cy = viewH / 2f
            // Generous 18% over-scan buffer keeps small pans & nudges razor-sharp immediately
            val padX = viewW * 0.18f
            val padY = viewH * 0.18f

            if (state.step == AppStep.PANTOGRAPH) {
                val cam = state.pantographCamera
                if (cam.scale < 1.06f) {
                    if (state.highResTile != null || state.secondaryHighResTile != null) {
                        _uiState.update {
                            it.copy(highResTile = null, secondaryHighResTile = null, isRenderingHdTile = false)
                        }
                    }
                    return@launch
                }

                val m1 = state.map1
                val m2 = state.map2
                val dualMode = m1.isPdf && !m1.hasLensCorrection && m1.isVisible &&
                    m2.isPdf && !m2.hasLensCorrection && m2.isVisible
                val safeTileMax = MapImageProcessor.computeSafeTileMaxDim(context, dualLayer = dualMode)

                _uiState.update { it.copy(isRenderingHdTile = true) }
                try {
                    val (tile1, tile2) = withContext(Dispatchers.Default) {
                        val b1W = m1.width.toFloat()
                        val b1H = m1.height.toFloat()

                        // Tile for Map 1 (base reference layer)
                        val t1 = if (m1.isPdf && !m1.hasLensCorrection && m1.isVisible && m1.cachedPdfPath != null && b1W > 0f && b1H > 0f) {
                            val l1 = ((-padX - cx - cam.offsetX) / cam.scale + b1W / 2f).coerceIn(0f, b1W)
                            val tp1 = ((-padY - cy - cam.offsetY) / cam.scale + b1H / 2f).coerceIn(0f, b1H)
                            val r1 = ((viewW + padX - cx - cam.offsetX) / cam.scale + b1W / 2f).coerceIn(0f, b1W)
                            val bt1 = ((viewH + padY - cy - cam.offsetY) / cam.scale + b1H / 2f).coerceIn(0f, b1H)
                            if (r1 - l1 >= 8f && bt1 - tp1 >= 8f) {
                                renderTintedTile(
                                    layer = m1,
                                    baseLeft = l1, baseTop = tp1, baseRight = r1, baseBottom = bt1,
                                    desiredW = (r1 - l1) * cam.scale,
                                    desiredH = (bt1 - tp1) * cam.scale,
                                    maxTileDim = safeTileMax,
                                    settings = settingsSnapshot,
                                )
                            } else null
                        } else null

                        // Tile for Map 2 (inverted back through exact alignment + homography matrix)
                        val t2 = if (m2.isPdf && !m2.hasLensCorrection && m2.isVisible && m2.cachedPdfPath != null && m2.width > 0 && m2.height > 0) {
                            val worldToScreen = Matrix().apply {
                                if (b1W > 0f && b1H > 0f) postTranslate(-b1W / 2f, -b1H / 2f)
                                postScale(cam.scale, cam.scale)
                                postTranslate(cx + cam.offsetX, cy + cam.offsetY)
                            }
                            val align = PantographTransform.buildAlignmentMatrix(
                                srcPoints = m2.points,
                                dstPoints = m1.points,
                                mode = state.mode,
                                fineTune = state.fineTune,
                                ransacProtectionEnabled = state.ransacProtectionEnabled,
                                refWidthPx = m1.width,
                                refHeightPx = m1.height,
                            )
                            val m2ToScreen = Matrix()
                            if (align != null) {
                                m2ToScreen.set(align)
                                m2ToScreen.postConcat(worldToScreen)
                            } else {
                                m2ToScreen.postTranslate(-m2.width / 2f, -m2.height / 2f)
                                m2ToScreen.postScale(cam.scale, cam.scale)
                                m2ToScreen.postTranslate(cx + cam.offsetX, cy + cam.offsetY)
                            }
                            val screenToM2 = Matrix()
                            if (m2ToScreen.invert(screenToM2)) {
                                val corners = floatArrayOf(
                                    -padX, -padY,
                                    viewW + padX, -padY,
                                    viewW + padX, viewH + padY,
                                    -padX, viewH + padY,
                                )
                                screenToM2.mapPoints(corners)
                                val b2W = m2.width.toFloat()
                                val b2H = m2.height.toFloat()
                                val l2 = minOf(corners[0], corners[2], corners[4], corners[6]).coerceIn(0f, b2W)
                                val tp2 = minOf(corners[1], corners[3], corners[5], corners[7]).coerceIn(0f, b2H)
                                val r2 = maxOf(corners[0], corners[2], corners[4], corners[6]).coerceIn(0f, b2W)
                                val bt2 = maxOf(corners[1], corners[3], corners[5], corners[7]).coerceIn(0f, b2H)
                                if (r2 - l2 >= 8f && bt2 - tp2 >= 8f) {
                                    // Measure exact on-screen span of sub-region edges (handles rotation & homography)
                                    val edgePts = floatArrayOf(l2, tp2, r2, tp2, l2, bt2)
                                    m2ToScreen.mapPoints(edgePts)
                                    val desiredW = hypot(edgePts[2] - edgePts[0], edgePts[3] - edgePts[1]).coerceAtLeast(64f)
                                    val desiredH = hypot(edgePts[4] - edgePts[0], edgePts[5] - edgePts[1]).coerceAtLeast(64f)
                                    renderTintedTile(
                                        layer = m2,
                                        baseLeft = l2, baseTop = tp2, baseRight = r2, baseBottom = bt2,
                                        desiredW = desiredW,
                                        desiredH = desiredH,
                                        maxTileDim = safeTileMax,
                                        settings = settingsSnapshot,
                                    )
                                } else null
                            } else null
                        } else null

                        t1 to t2
                    }

                    _uiState.update { st ->
                        if (st.step == AppStep.PANTOGRAPH) {
                            st.copy(
                                highResTile = tile1,
                                secondaryHighResTile = tile2,
                                isRenderingHdTile = false,
                            )
                        } else {
                            st.copy(isRenderingHdTile = false)
                        }
                    }
                } catch (_: Exception) {
                    _uiState.update { it.copy(isRenderingHdTile = false) }
                }
                return@launch
            }

            // Single-map view (MAP_1 or MAP_2)
            val active = state.activeLayerForSingleView
            if (!active.isPdf || active.hasLensCorrection || active.cachedPdfPath == null) {
                if (state.highResTile != null || state.secondaryHighResTile != null) {
                    _uiState.update {
                        it.copy(highResTile = null, secondaryHighResTile = null, isRenderingHdTile = false)
                    }
                }
                return@launch
            }
            val cam = active.camera
            if (cam.scale < 1.06f) {
                if (state.highResTile != null || state.secondaryHighResTile != null) {
                    _uiState.update {
                        it.copy(highResTile = null, secondaryHighResTile = null, isRenderingHdTile = false)
                    }
                }
                return@launch
            }

            val baseW = active.width.toFloat()
            val baseH = active.height.toFloat()
            val baseLeft = ((-padX - cx - cam.offsetX) / cam.scale + baseW / 2f).coerceIn(0f, baseW)
            val baseTop = ((-padY - cy - cam.offsetY) / cam.scale + baseH / 2f).coerceIn(0f, baseH)
            val baseRight = ((viewW + padX - cx - cam.offsetX) / cam.scale + baseW / 2f).coerceIn(0f, baseW)
            val baseBottom = ((viewH + padY - cy - cam.offsetY) / cam.scale + baseH / 2f).coerceIn(0f, baseH)
            if (baseRight - baseLeft < 8f || baseBottom - baseTop < 8f) return@launch

            val safeTileMax = MapImageProcessor.computeSafeTileMaxDim(context, dualLayer = false)
            val slotSnapshot = active.slotNumber

            _uiState.update { it.copy(isRenderingHdTile = true) }
            try {
                val rendered = withContext(Dispatchers.Default) {
                    renderTintedTile(
                        layer = active,
                        baseLeft = baseLeft,
                        baseTop = baseTop,
                        baseRight = baseRight,
                        baseBottom = baseBottom,
                        desiredW = (baseRight - baseLeft) * cam.scale,
                        desiredH = (baseBottom - baseTop) * cam.scale,
                        maxTileDim = safeTileMax,
                        settings = settingsSnapshot,
                    )
                }
                _uiState.update { st ->
                    if (st.step != AppStep.PANTOGRAPH && st.activeLayerForSingleView.slotNumber == slotSnapshot) {
                        st.copy(highResTile = rendered, secondaryHighResTile = null, isRenderingHdTile = false)
                    } else {
                        st.copy(isRenderingHdTile = false)
                    }
                }
            } catch (_: Exception) {
                _uiState.update { it.copy(isRenderingHdTile = false) }
            }
        }
    }

    private fun renderTintedTile(
        layer: MapLayer,
        baseLeft: Float,
        baseTop: Float,
        baseRight: Float,
        baseBottom: Float,
        desiredW: Float,
        desiredH: Float,
        maxTileDim: Int,
        settings: InkSettings,
    ): HighResTile? {
        val pdfPath = layer.cachedPdfPath ?: return null
        val raw = MapImageProcessor.renderPdfSubRegion(
            cachedPdfPath = pdfPath,
            pdfPageWidthPt = layer.pdfPageWidthPt,
            pdfPageHeightPt = layer.pdfPageHeightPt,
            baseWidthPx = layer.width,
            baseHeightPx = layer.height,
            baseLeft = baseLeft,
            baseTop = baseTop,
            baseRight = baseRight,
            baseBottom = baseBottom,
            desiredScreenWidthPx = desiredW,
            desiredScreenHeightPx = desiredH,
            maxTileDim = maxTileDim,
        ) ?: return null
        val tinted = MapImageProcessor.extractTintedInkBitmap(
            source = raw.bitmap,
            colorOption = layer.colorOption,
            settings = settings,
            isTile = true,
            referencePaperLum = layer.referencePaperLum,
        )
        if (tinted !== raw.bitmap) raw.bitmap.recycle()
        return HighResTile(
            slotNumber = layer.slotNumber,
            bitmap = tinted,
            baseLeft = baseLeft,
            baseTop = baseTop,
            baseRight = baseRight,
            baseBottom = baseBottom,
            effectiveDpi = raw.effectiveDpi,
            colorOption = layer.colorOption,
            cleanliness = settings.cleanliness,
            boldStroke = settings.boldStroke,
        )
    }

    fun zoomBy(factor: Float) {
        // Compound rapid +/- taps directly on the live GPU-fast canvas camera (zero roundtrip lag)
        if (liveCameraBridge.zoomBy(factor)) return
        val state = _uiState.value
        val activeLayer = state.activeLayerForSingleView
        val current = if (state.step == AppStep.PANTOGRAPH) state.pantographCamera else activeLayer.camera
        val baseFit = if (activeLayer.width > 0 && state.viewportWidth > 1f) {
            minOf(state.viewportWidth / activeLayer.width, state.viewportHeight / activeLayer.height)
        } else 0.5f
        val minScale = (baseFit * 0.45f).coerceAtLeast(0.08f)
        val maxScale = (baseFit * 60f).coerceAtLeast(24f)
        val newScale = (current.scale * factor).coerceIn(minScale, maxScale)
        val ratio = newScale / current.scale.coerceAtLeast(0.001f)
        updateCamera(
            CameraState(
                scale = newScale,
                offsetX = current.offsetX * ratio,
                offsetY = current.offsetY * ratio,
            )
        )
    }

    fun fitCurrentView() {
        val state = _uiState.value
        val target = if (state.step == AppStep.PANTOGRAPH) state.map1 else state.activeLayerForSingleView
        if (!target.isLoaded) return
        val cam = computeFitCamera(target.width, target.height, state.viewportWidth, state.viewportHeight)
        if (!liveCameraBridge.animateTo(cam, 200)) {
            updateCamera(cam)
        }
    }

    fun pinCurrentCrosshairPoint() {
        val initial = _uiState.value
        if (initial.step == AppStep.PANTOGRAPH) return
        val targetSlot = if (initial.step == AppStep.MAP_1) 1 else 2
        val layer = initial.layers.firstOrNull { it.slotNumber == targetSlot } ?: return
        if (!layer.isLoaded) {
            _uiState.update { it.copy(pendingPickerSlot = targetSlot, showAddMapDialog = true) }
            return
        }
        val minPoints = initial.mode.pointCount
        val maxPoints = initial.mode.maxPoints
        if (layer.points.size >= maxPoints) {
            // Advance gracefully to the next step
            if (targetSlot == 1) selectStep(AppStep.MAP_2) else selectStep(AppStep.PANTOGRAPH)
            return
        }
        // Prevent double-tap race while a snap job is finalizing
        if (pinJob?.isActive == true) return

        // Stop any active fling/glide cleanly & capture the EXACT on-screen camera position
        val exactCam = liveCameraBridge.settleAndGetCamera()
        val imagePt = PantographTransform.screenCenterToImagePoint(
            imgW = layer.width,
            imgH = layer.height,
            scale = exactCam.scale,
            offsetX = exactCam.offsetX,
            offsetY = exactCam.offsetY,
        )
        val rawClampedPt = PointFData(
            x = imagePt.x.coerceIn(0f, layer.width.toFloat()),
            y = imagePt.y.coerceIn(0f, layer.height.toFloat()),
        )

        val cachedFreshSnap = if (initial.cornerSnapEnabled) {
            liveCameraBridge.getFreshSnapIfMatching(targetSlot, exactCam)
        } else null

        if (!initial.cornerSnapEnabled || layer.tintedBitmap == null || cachedFreshSnap != null) {
            commitPinnedPoint(targetSlot, exactCam, rawClampedPt, cachedFreshSnap, minPoints, maxPoints)
        } else {
            // Compute sub-pixel center snap off the main UI thread so tapping never micro-freezes
            val bmp = layer.tintedBitmap
            val tile = initial.highResTile
            pinJob = viewModelScope.launch {
                val computed = withContext(Dispatchers.Default) {
                    SubPixelCornerSnapper.snapToNearestCorner(
                        basePoint = rawClampedPt,
                        baseBitmap = bmp,
                        highResTile = tile,
                        slotNumber = targetSlot,
                        screenScale = exactCam.scale,
                    )
                }
                commitPinnedPoint(targetSlot, exactCam, rawClampedPt, computed, minPoints, maxPoints)
            }
        }
    }

    private fun commitPinnedPoint(
        targetSlot: Int,
        exactCam: CameraState,
        rawClampedPt: PointFData,
        snapResult: SubPixelCornerSnapper.SnapResult?,
        minPoints: Int,
        maxPoints: Int,
    ) {
        val clampedPt = snapResult?.point ?: rawClampedPt
        var cameraMovedOrStepChanged = false

        _uiState.update { st ->
            val expectedStep = if (targetSlot == 1) AppStep.MAP_1 else AppStep.MAP_2
            if (st.step != expectedStep) return@update st
            val currentLayer = st.layers.firstOrNull { it.slotNumber == targetSlot } ?: return@update st
            if (currentLayer.points.size >= maxPoints) return@update st
            val newPoints = currentLayer.points + clampedPt
            var updatedLayers = st.layers.map {
                if (it.slotNumber == targetSlot) it.copy(points = newPoints, camera = exactCam) else it
            }
            val updatedPinZooms = if (targetSlot == 1) {
                st.map1PinZooms + exactCam.scale
            } else st.map1PinZooms

            val snapSuffix = if (snapResult != null && snapResult.snapped) {
                val kindLabel = when (snapResult.kind) {
                    SubPixelCornerSnapper.SnapKind.JUNCTION_CENTER -> "ক্রসিং/কোণার কেন্দ্র"
                    SubPixelCornerSnapper.SnapKind.PILLAR_CENTER -> "পিলার/বৃত্তের কেন্দ্র"
                    SubPixelCornerSnapper.SnapKind.LINE_CENTER -> "লাইনের মাঝখান"
                    SubPixelCornerSnapper.SnapKind.NONE -> "কেন্দ্র"
                }
                if (snapResult.shiftBasePx >= 0.05f) {
                    " ($kindLabel: ${toBengaliDigits("%.1f".format(snapResult.shiftBasePx))} px)"
                } else {
                    " ($kindLabel)"
                }
            } else ""
            val multiReadySuffix = if (st.mode == TransformMode.MULTI_POINT && newPoints.size in minPoints until maxPoints) {
                if (targetSlot == 1) " • নকশা ২-এ যেতে পারেন বা আরও পয়েন্ট দিন"
                else " • প্যান্টাগ্রাফে যেতে পারেন বা আরও পয়েন্ট দিন"
            } else ""
            var msg = "নকশা ${toBengaliDigits(targetSlot)}-এ পয়েন্ট ${toBengaliDigits(newPoints.size)} বসানো হয়েছে$snapSuffix$multiReadySuffix"
            // Auto-advance smoothly when max points for this mode are placed
            val shouldAdvanceToMap2 = targetSlot == 1 && newPoints.size == maxPoints && st.map2.isLoaded
            val shouldAdvanceToOverlay = targetSlot == 2 && newPoints.size == maxPoints && st.map1.points.size >= minPoints
            val nextStep = when {
                shouldAdvanceToOverlay -> AppStep.PANTOGRAPH
                shouldAdvanceToMap2 -> AppStep.MAP_2
                else -> st.step
            }

            var nextState = st.copy(
                layers = updatedLayers,
                map1PinZooms = updatedPinZooms,
                step = nextStep,
                pantographCamera = if (shouldAdvanceToOverlay) st.map1.camera else st.pantographCamera,
                hasPantographCamera = if (shouldAdvanceToOverlay) true else st.hasPantographCamera,
                // Clear HD tile only when changing map slot/mode; keep existing HD tile visible on same-map glides
                highResTile = if (shouldAdvanceToMap2 || shouldAdvanceToOverlay) null else st.highResTile,
                secondaryHighResTile = if (shouldAdvanceToMap2 || shouldAdvanceToOverlay) null else st.secondaryHighResTile,
                fineTune = FineTuneAdjust(),
                autoMatchSummary = null,
                autoMatchConfidence = null,
            )

            // Smart Auto-Focus on Map 2 when advancing from Map 1 or pinning the next point on Map 2
            if (shouldAdvanceToMap2) {
                cameraMovedOrStepChanged = true
                val focusIdx = nextState.map2.points.size
                if (focusIdx < maxPoints && nextState.map1.points.size > focusIdx) {
                    val smartCam = computeSmartFocusCameraForMap2(nextState, focusIdx)
                    if (smartCam != null) {
                        updatedLayers = nextState.layers.map {
                            if (it.slotNumber == 2) it.copy(camera = smartCam, hasInitialCamera = true) else it
                        }
                        nextState = nextState.copy(layers = updatedLayers)
                        msg = "নকশা ২: পয়েন্ট ${toBengaliDigits(focusIdx + 1)}-এর আনুমানিক জায়গায় নেওয়া হয়েছে"
                    }
                }
            } else if (targetSlot == 2 && !shouldAdvanceToOverlay && newPoints.size < maxPoints && nextState.map1.points.size > newPoints.size) {
                val smartCam = computeSmartFocusCameraForMap2(nextState, newPoints.size)
                if (smartCam != null) {
                    cameraMovedOrStepChanged = true
                    updatedLayers = nextState.layers.map {
                        if (it.slotNumber == 2) it.copy(camera = smartCam, hasInitialCamera = true) else it
                    }
                    // Keep current Map 2 HD tile visible until the next tile arrives — zero blurry flicker!
                    nextState = nextState.copy(layers = updatedLayers)
                    msg = "পয়েন্ট ${toBengaliDigits(newPoints.size + 1)}-এর আনুমানিক জায়গায় নেওয়া হয়েছে$multiReadySuffix"
                }
            } else if (shouldAdvanceToOverlay) {
                cameraMovedOrStepChanged = true
            }

            nextState.copy(statusMessage = msg)
        }
        if (cameraMovedOrStepChanged) {
            scheduleHighResTileUpdate(delayMs = 20)
        }
    }

    fun undoLastPoint() {
        val state = _uiState.value
        val targetSlot = when (state.step) {
            AppStep.MAP_1 -> 1
            AppStep.MAP_2 -> 2
            AppStep.PANTOGRAPH -> return
        }
        _uiState.update { st ->
            st.copy(
                layers = st.layers.map {
                    if (it.slotNumber == targetSlot && it.points.isNotEmpty()) {
                        it.copy(points = it.points.dropLast(1))
                    } else it
                },
                map1PinZooms = if (targetSlot == 1 && st.map1PinZooms.isNotEmpty()) {
                    st.map1PinZooms.dropLast(1)
                } else st.map1PinZooms,
                autoMatchSummary = null,
                autoMatchConfidence = null,
            )
        }
    }

    fun resetCurrentPins() {
        _uiState.update { st ->
            val updated = when (st.step) {
                AppStep.MAP_1 -> st.layers.map { if (it.slotNumber == 1) it.copy(points = emptyList()) else it }
                AppStep.MAP_2 -> st.layers.map { if (it.slotNumber == 2) it.copy(points = emptyList()) else it }
                AppStep.PANTOGRAPH -> st.layers.map { it.copy(points = emptyList()) }
            }
            st.copy(
                layers = updated,
                map1PinZooms = if (st.step == AppStep.MAP_1 || st.step == AppStep.PANTOGRAPH) emptyList() else st.map1PinZooms,
                fineTune = FineTuneAdjust(),
                autoMatchSummary = null,
                autoMatchConfidence = null,
                step = if (st.step == AppStep.PANTOGRAPH) AppStep.MAP_1 else st.step,
                statusMessage = "পয়েন্ট রিসেট করা হয়েছে",
            )
        }
    }

    fun changeLayerColor(slotNumber: Int, color: MapColorOption) {
        _uiState.update { st ->
            st.copy(
                layers = st.layers.map {
                    if (it.slotNumber == slotNumber) it.copy(colorOption = color) else it
                },
                activeColorSheetSlot = null,
            )
        }
        reprocessLayerColor(slotNumber)
    }

    fun toggleLayerVisibility(slotNumber: Int) {
        _uiState.update { st ->
            st.copy(
                layers = st.layers.map {
                    if (it.slotNumber == slotNumber) it.copy(isVisible = !it.isVisible) else it
                }
            )
        }
    }

    fun updateLayerOpacity(slotNumber: Int, opacity: Float) {
        _uiState.update { st ->
            st.copy(
                layers = st.layers.map {
                    if (it.slotNumber == slotNumber) it.copy(opacity = opacity.coerceIn(0.1f, 1f)) else it
                }
            )
        }
    }

    /**
     * Smooth overlap-preserving crossfade between Map 1 (0f) and Map 2 (1f):
     * at 0.5f BOTH maps stay at full 100% ink clarity for sharp comparison.
     */
    fun setCrossfadeBalance(balance: Float) {
        val clamped = balance.coerceIn(0f, 1f)
        val opacity1 = if (clamped <= 0.5f) 1f else ((1f - clamped) * 2f).coerceIn(0f, 1f)
        val opacity2 = if (clamped >= 0.5f) 1f else (clamped * 2f).coerceIn(0f, 1f)
        _uiState.update { st ->
            st.copy(
                crossfadeBalance = clamped,
                layers = st.layers.map { layer ->
                    when (layer.slotNumber) {
                        1 -> layer.copy(opacity = opacity1, isVisible = true)
                        2 -> layer.copy(opacity = opacity2, isVisible = true)
                        else -> layer
                    }
                },
            )
        }
    }

    fun updateInkSettings(newSettings: InkSettings, reprocess: Boolean) {
        _uiState.update { it.copy(inkSettings = newSettings) }
        if (!reprocess) return
        reprocessJob?.cancel()
        reprocessJob = viewModelScope.launch {
            delay(180)
            reprocessAllLoadedLayers()
        }
    }

    fun updateLayerLensDistortion(slotNumber: Int, k1: Float, k2: Float) {
        val clampedK1 = k1.coerceIn(-0.45f, 0.45f)
        val clampedK2 = k2.coerceIn(-0.25f, 0.25f)
        _uiState.update { st ->
            st.copy(
                layers = st.layers.map {
                    if (it.slotNumber == slotNumber) it.copy(lensK1 = clampedK1, lensK2 = clampedK2) else it
                }
            )
        }
        lensJob?.cancel()
        lensJob = viewModelScope.launch {
            delay(140)
            reprocessLayerColor(slotNumber)
        }
    }

    private fun reprocessLayerColor(slotNumber: Int) {
        val layer = _uiState.value.layers.firstOrNull { it.slotNumber == slotNumber } ?: return
        val source = layer.sourceBitmap ?: return
        val color = layer.colorOption
        val k1 = layer.lensK1
        val k2 = layer.lensK2
        val settings = _uiState.value.inkSettings
        viewModelScope.launch {
            val tinted = withContext(Dispatchers.Default) {
                val geometrySrc = LensDistortionCorrector.undistort(source, k1, k2)
                try {
                    MapImageProcessor.extractTintedInkBitmap(geometrySrc, color, settings)
                } finally {
                    if (geometrySrc !== source) geometrySrc.recycle()
                }
            }
            _uiState.update { st ->
                st.copy(
                    layers = st.layers.map {
                        if (it.slotNumber == slotNumber) it.copy(tintedBitmap = tinted) else it
                    },
                    highResTile = st.highResTile?.takeIf { it.slotNumber != slotNumber },
                    secondaryHighResTile = st.secondaryHighResTile?.takeIf { it.slotNumber != slotNumber },
                )
            }
            scheduleHighResTileUpdate(delayMs = 80)
        }
    }

    private suspend fun reprocessAllLoadedLayers() {
        val state = _uiState.value
        val settings = state.inkSettings
        val updates = withContext(Dispatchers.Default) {
            state.layers.mapNotNull { layer ->
                val src = layer.sourceBitmap ?: return@mapNotNull null
                val geometrySrc = LensDistortionCorrector.undistort(src, layer.lensK1, layer.lensK2)
                val out = try {
                    MapImageProcessor.extractTintedInkBitmap(geometrySrc, layer.colorOption, settings)
                } finally {
                    if (geometrySrc !== src) geometrySrc.recycle()
                }
                layer.slotNumber to out
            }.toMap()
        }
        if (updates.isEmpty()) return
        _uiState.update { st ->
            st.copy(
                layers = st.layers.map { layer ->
                    updates[layer.slotNumber]?.let { layer.copy(tintedBitmap = it) } ?: layer
                },
                highResTile = null,
                secondaryHighResTile = null,
            )
        }
        scheduleHighResTileUpdate(delayMs = 80)
    }

    fun setFineTunePrecision(precision: FineTunePrecision) {
        _uiState.update { it.copy(fineTunePrecision = precision) }
    }

    fun toggleSplitFineTuneScale() {
        _uiState.update { it.copy(splitFineTuneScale = !it.splitFineTuneScale) }
    }

    fun nudgeFineTune(
        dx: Float = 0f,
        dy: Float = 0f,
        dScaleX: Float = 0f,
        dScaleY: Float = 0f,
        dRot: Float = 0f,
    ) {
        _uiState.update { st ->
            val f = st.fineTune
            var newShiftX = f.shiftX + dx
            var newShiftY = f.shiftY + dy
            val newScaleX = (f.scaleXMul + dScaleX).coerceIn(0.85f, 1.15f)
            val newScaleY = (f.scaleYMul + dScaleY).coerceIn(0.85f, 1.15f)
            val newRot = (f.rotationDeg + dRot).coerceIn(-15f, 15f)

            val actualDRot = newRot - f.rotationDeg
            val fx = if (f.scaleXMul > 0.001f) newScaleX / f.scaleXMul else 1f
            val fy = if (f.scaleYMul > 0.001f) newScaleY / f.scaleYMul else 1f
            val needsPivot = (actualDRot != 0f || fx != 1f || fy != 1f)

            // Keep the current screen crosshair point stationary when rotating or scaling
            val m1 = st.map1
            val needed = if (st.mode == TransformMode.MULTI_POINT) {
                minOf(m1.points.size, st.map2.points.size)
            } else {
                st.mode.pointCount
            }
            if (needsPivot && m1.isLoaded && needed >= st.mode.pointCount && m1.points.size >= needed) {
                var cx = 0f
                var cy = 0f
                for (i in 0 until needed) {
                    cx += m1.points[i].x
                    cy += m1.points[i].y
                }
                cx /= needed
                cy /= needed

                val cam = st.pantographCamera
                val pivot = PantographTransform.screenCenterToImagePoint(
                    imgW = m1.width,
                    imgH = m1.height,
                    scale = cam.scale,
                    offsetX = cam.offsetX,
                    offsetY = cam.offsetY,
                )

                var mcx = cx + newShiftX
                var mcy = cy + newShiftY
                if (actualDRot != 0f) {
                    val rad = Math.toRadians(actualDRot.toDouble())
                    val cosA = cos(rad).toFloat()
                    val sinA = sin(rad).toFloat()
                    val rx = mcx - pivot.x
                    val ry = mcy - pivot.y
                    mcx = pivot.x + (rx * cosA - ry * sinA)
                    mcy = pivot.y + (rx * sinA + ry * cosA)
                }
                if (fx != 1f || fy != 1f) {
                    mcx = pivot.x + (mcx - pivot.x) * fx
                    mcy = pivot.y + (mcy - pivot.y) * fy
                }
                newShiftX = mcx - cx
                newShiftY = mcy - cy
            }

            st.copy(
                fineTune = FineTuneAdjust(
                    shiftX = newShiftX,
                    shiftY = newShiftY,
                    scaleXMul = newScaleX,
                    scaleYMul = newScaleY,
                    rotationDeg = newRot,
                ),
                autoMatchSummary = null,
                autoMatchConfidence = null,
            )
        }
        scheduleHighResTileUpdate(delayMs = 95)
    }

    fun resetFineTune() {
        _uiState.update { it.copy(fineTune = FineTuneAdjust(), secondaryHighResTile = null) }
        scheduleHighResTileUpdate(delayMs = 80)
    }

    fun saveCurrentSession() {
        val st = _uiState.value
        if (!st.map1.isLoaded) return
        val session = SavedSession(
            id = UUID.randomUUID().toString(),
            timestampMillis = System.currentTimeMillis(),
            map1Name = st.map1.fileName.ifBlank { "নকশা ১" },
            map2Name = st.map2.fileName.ifBlank { "নকশা ২" },
            mode = st.mode,
            map1ColorId = st.map1.colorOption.id,
            map2ColorId = st.map2.colorOption.id,
            map1Points = st.map1.points,
            map2Points = st.map2.points,
            map1Uri = st.map1.sourceUri?.toString(),
            map2Uri = st.map2.sourceUri?.toString(),
            map1Asset = st.map1.bundledAssetName,
            map2Asset = st.map2.bundledAssetName,
        )
        viewModelScope.launch(Dispatchers.IO) {
            historyRepo.save(session)
            val all = historyRepo.loadAll()
            _uiState.update { it.copy(history = all, statusMessage = "সেশন ইতিহাসে সংরক্ষণ হয়েছে") }
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            historyRepo.delete(sessionId)
            _uiState.update { it.copy(history = historyRepo.loadAll()) }
        }
    }

    fun exportPng() {
        val st = _uiState.value
        if (!st.map1.isLoaded) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadingMessage = "সুপারইম্পোজ ছবি তৈরি হচ্ছে...") }
            try {
                val filename = withContext(Dispatchers.IO) {
                    MapExportHelper.exportSuperimposedPng(
                        context = getApplication(),
                        map1 = st.map1,
                        map2 = st.map2.takeIf { it.isLoaded },
                        extraLayers = st.extraLayers,
                        mode = st.mode,
                        fineTune = st.fineTune,
                        rubberSheetEnabled = st.rubberSheetEnabled,
                        ransacProtectionEnabled = st.ransacProtectionEnabled,
                    )
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        statusMessage = "সংরক্ষিত হয়েছে: Pictures/Pantograph/$filename",
                    )
                }
            } catch (_: OutOfMemoryError) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "মেমোরি কম! অন্য অ্যাপ বন্ধ করে আবার চেষ্টা করুন।",
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "এক্সপোর্ট ব্যর্থ: ${e.localizedMessage ?: "সমস্যা হয়েছে"}",
                    )
                }
            }
        }
    }

    fun exportHybridPdf() {
        val st = _uiState.value
        if (!st.map1.isLoaded) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(isLoading = true, loadingMessage = "হাইব্রিড PDF তৈরি হচ্ছে...", errorMessage = null)
            }
            try {
                val result = withContext(Dispatchers.Default) {
                    HybridPdfExporter.exportHybridPdf(
                        context = getApplication(),
                        map1 = st.map1,
                        map2 = st.map2.takeIf { it.isLoaded },
                        extraLayers = st.extraLayers,
                        mode = st.mode,
                        fineTune = st.fineTune,
                        inkSettings = st.inkSettings,
                        rubberSheetEnabled = st.rubberSheetEnabled,
                        ransacProtectionEnabled = st.ransacProtectionEnabled,
                        onProgress = { msg ->
                            _uiState.update { cur -> cur.copy(loadingMessage = msg) }
                        },
                    )
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        lastPdfExport = result,
                        statusMessage = "PDF প্রস্তুত হয়েছে: ${result.fileName}",
                    )
                }
            } catch (_: OutOfMemoryError) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "মেমোরি কম! একটি একটি নকশা আলাদাভাবে এক্সপোর্ট করে দেখুন।",
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "PDF তৈরি ব্যর্থ: ${e.localizedMessage ?: "আবার চেষ্টা করুন"}",
                    )
                }
            }
        }
    }

    fun dismissPdfExportDialog() = _uiState.update { it.copy(lastPdfExport = null) }

    fun setShowScaleDialog(show: Boolean) = _uiState.update { it.copy(showScaleDialog = show) }
    fun setShowQualityReportDialog(show: Boolean) = _uiState.update { it.copy(showQualityReportDialog = show) }

    fun toggleRubberSheet() {
        _uiState.update { st ->
            val next = !st.rubberSheetEnabled
            val count = minOf(st.map1.points.size, st.map2.points.size)
            val msg = when {
                !next -> "রাবার-শিটিং (TPS) বন্ধ করা হয়েছে"
                st.mode != TransformMode.MULTI_POINT || count < 5 ->
                    "রাবার-শিটিং চালু — কার্যকর করতে '৫+ পয়েন্ট' মোডে অন্তত ৫টি পয়েন্ট দিন"
                else -> "রাবার-শিটিং (TPS) চালু — কাগজের ভাঁজ অনুযায়ী দাগ সোজা করা হয়েছে"
            }
            st.copy(rubberSheetEnabled = next, statusMessage = msg)
        }
    }

    fun toggleRansacProtection() {
        _uiState.update { st ->
            val next = !st.ransacProtectionEnabled
            val msg = if (next) {
                "RANSAC অটো-সুরক্ষা চালু — ভুল পয়েন্ট স্বয়ংক্রিয়ভাবে বাদ রাখা হবে"
            } else {
                "RANSAC অটো-সুরক্ষা বন্ধ — সব পয়েন্ট ধরে মেলানো হবে"
            }
            st.copy(
                ransacProtectionEnabled = next,
                secondaryHighResTile = null,
                statusMessage = msg,
            )
        }
        scheduleHighResTileUpdate(delayMs = 50)
    }

    fun removeOutlierPoints(indicesToRemove: Set<Int>) {
        if (indicesToRemove.isEmpty()) return
        _uiState.update { st ->
            val updatedLayers = st.layers.map { layer ->
                if (layer.slotNumber == 1 || layer.slotNumber == 2) {
                    layer.copy(
                        points = layer.points.filterIndexed { idx, _ -> idx !in indicesToRemove }
                    )
                } else layer
            }
            val updatedZooms = st.map1PinZooms.filterIndexed { idx, _ -> idx !in indicesToRemove }
            val m1Count = updatedLayers.firstOrNull { it.slotNumber == 1 }?.points?.size ?: 0
            val m2Count = updatedLayers.firstOrNull { it.slotNumber == 2 }?.points?.size ?: 0
            val remaining = minOf(m1Count, m2Count)
            val nextMode = when {
                st.mode == TransformMode.MULTI_POINT && remaining == 4 -> TransformMode.FOUR_POINT
                st.mode == TransformMode.MULTI_POINT && remaining < 4 -> TransformMode.TWO_POINT
                else -> st.mode
            }
            val modeMsg = if (nextMode != st.mode) " (${nextMode.labelBn}-এ নামানো হয়েছে)" else ""
            st.copy(
                mode = nextMode,
                layers = updatedLayers,
                map1PinZooms = updatedZooms,
                fineTune = FineTuneAdjust(),
                secondaryHighResTile = null,
                statusMessage = "${toBengaliDigits(indicesToRemove.size)}টি ভুল পয়েন্ট বাদ দেওয়া হয়েছে$modeMsg",
            )
        }
        scheduleHighResTileUpdate(delayMs = 50)
    }

    fun toggleMeasureMode() {
        _uiState.update { st ->
            val next = !st.measureModeEnabled
            st.copy(
                measureModeEnabled = next,
                showFineTuneSheet = if (next) false else st.showFineTuneSheet,
                statusMessage = if (next) "মাপ মোড চালু — ক্রসহেয়ার কোণায় রেখে পয়েন্ট বসান" else null,
            )
        }
    }

    fun setMeasureMode(mode: MeasureMode) {
        _uiState.update { it.copy(measureMode = mode) }
    }

    fun addMeasureVertexAtCrosshair() {
        val st = _uiState.value
        val layer = st.activeMeasureLayer
        if (!layer.isLoaded) return
        val cam = if (st.step == AppStep.PANTOGRAPH) st.pantographCamera else layer.camera
        val rawPt = PantographTransform.screenCenterToImagePoint(
            imgW = layer.width,
            imgH = layer.height,
            scale = cam.scale,
            offsetX = cam.offsetX,
            offsetY = cam.offsetY,
        )
        val clamped = PointFData(
            x = rawPt.x.coerceIn(0f, layer.width.toFloat()),
            y = rawPt.y.coerceIn(0f, layer.height.toFloat()),
        )
        val snapTile = if (st.step == AppStep.PANTOGRAPH) {
            st.highResTile?.takeIf { it.slotNumber == 1 }
        } else {
            st.highResTile
        }
        val snapResult = if (st.cornerSnapEnabled && layer.tintedBitmap != null) {
            SubPixelCornerSnapper.snapToNearestCorner(
                basePoint = clamped,
                baseBitmap = layer.tintedBitmap,
                highResTile = snapTile,
                slotNumber = layer.slotNumber,
                screenScale = cam.scale,
            )
        } else null
        val finalPt = snapResult?.point ?: clamped
        _uiState.update {
            it.copy(measureVertices = it.measureVertices + finalPt)
        }
    }

    fun undoMeasureVertex() {
        _uiState.update { st ->
            if (st.measureVertices.isEmpty()) st
            else st.copy(measureVertices = st.measureVertices.dropLast(1))
        }
    }

    fun clearMeasureVertices() {
        _uiState.update { it.copy(measureVertices = emptyList()) }
    }

    fun saveMapScales(scale1: Float?, scale2: Float?) {
        _uiState.update { st ->
            val updatedLayers = st.layers.map { layer ->
                when (layer.slotNumber) {
                    1 -> layer.copy(scaleInchesPerMile = scale1, scaleAutoDetected = false)
                    2 -> layer.copy(scaleInchesPerMile = scale2, scaleAutoDetected = false)
                    else -> layer
                }
            }
            val msg = buildString {
                append("স্কেল সংরক্ষিত: ")
                append("নকশা ১ = ${formatMouzaScaleShort(scale1)}")
                append(", নকশা ২ = ${formatMouzaScaleShort(scale2)}")
            }
            st.copy(layers = updatedLayers, statusMessage = msg)
        }
    }

    fun openAddMapDialog(slotNumber: Int? = null) {
        val target = slotNumber ?: when {
            !_uiState.value.map2.isLoaded -> 2
            else -> (_uiState.value.layers.maxOfOrNull { it.slotNumber } ?: 2) + 1
        }
        val currentScale = _uiState.value.layers
            .firstOrNull { it.slotNumber == target }
            ?.scaleInchesPerMile
            ?: DEFAULT_MOUZA_SCALE_INCHES
        _uiState.update {
            it.copy(
                pendingPickerSlot = target,
                pendingPickerScale = currentScale,
                showAddMapDialog = true,
            )
        }
    }

    fun setPendingPickerScale(scale: Float) {
        _uiState.update { it.copy(pendingPickerScale = scale) }
    }

    fun dismissAddMapDialog() = _uiState.update { it.copy(showAddMapDialog = false) }
    fun openColorSheet(slotNumber: Int) = _uiState.update { it.copy(activeColorSheetSlot = slotNumber) }
    fun dismissColorSheet() = _uiState.update { it.copy(activeColorSheetSlot = null) }
    fun setShowHistory(show: Boolean) = _uiState.update { it.copy(showHistoryDialog = show) }
    fun setShowHelp(show: Boolean) = _uiState.update { it.copy(showHelpDialog = show) }
    fun setShowInkSheet(show: Boolean) = _uiState.update { it.copy(showInkSheet = show) }
    fun setShowFineTuneSheet(show: Boolean) = _uiState.update { it.copy(showFineTuneSheet = show) }
    fun toggleFullScreenCanvas() = _uiState.update { it.copy(isFullScreenCanvas = !it.isFullScreenCanvas) }

    private fun computeCenteredCropRegion(st: PantographUiState): CropRegionData? {
        val m1 = st.map1
        if (!m1.isLoaded || m1.width <= 0 || m1.height <= 0 || st.viewportWidth <= 1f || st.viewportHeight <= 1f) {
            return null
        }
        val cam = st.pantographCamera
        val halfBoxScreenW = st.viewportWidth * 0.34f
        val halfBoxScreenH = st.viewportHeight * 0.23f
        val cx = st.viewportWidth / 2f
        val cy = st.viewportHeight / 2f
        val baseW = m1.width.toFloat()
        val baseH = m1.height.toFloat()
        val s = cam.scale.coerceAtLeast(0.01f)
        val rawLeft = ((cx - halfBoxScreenW) - cx - cam.offsetX) / s + baseW / 2f
        val rawRight = ((cx + halfBoxScreenW) - cx - cam.offsetX) / s + baseW / 2f
        val rawTop = ((cy - halfBoxScreenH) - cy - cam.offsetY) / s + baseH / 2f
        val rawBottom = ((cy + halfBoxScreenH) - cy - cam.offsetY) / s + baseH / 2f
        val left = rawLeft.coerceIn(0f, baseW - 20f)
        val right = rawRight.coerceIn(left + 20f, baseW)
        val top = rawTop.coerceIn(0f, baseH - 20f)
        val bottom = rawBottom.coerceIn(top + 20f, baseH)
        return CropRegionData(left, top, right, bottom)
    }

    fun toggleCropMode() {
        _uiState.update { st ->
            if (!st.cropModeEnabled) {
                val region = st.cropRegionBase ?: computeCenteredCropRegion(st)
                st.copy(
                    cropModeEnabled = true,
                    cropRegionBase = region,
                    measureModeEnabled = false,
                    statusMessage = "হলুদ বক্সটি টেনে নির্দিষ্ট দাগের ওপর রাখুন ও সাইজ ঠিক করুন",
                )
            } else {
                st.copy(
                    cropModeEnabled = false,
                    cropHideOutside = false,
                )
            }
        }
    }

    fun bringCropBoxHere() {
        _uiState.update { st ->
            val centered = computeCenteredCropRegion(st) ?: return@update st
            st.copy(
                cropModeEnabled = true,
                cropRegionBase = centered,
                statusMessage = "ক্রপ বক্স বর্তমান জুম অংশে আনা হয়েছে",
            )
        }
    }

    fun toggleCropHideOutside() {
        _uiState.update { st ->
            val next = !st.cropHideOutside
            st.copy(
                cropHideOutside = next,
                statusMessage = if (next) "বক্সের বাইরের অংশ লুকানো হয়েছে" else "বক্সের বাইরের অংশ হালকা দেখানো হচ্ছে",
            )
        }
    }

    fun updateCropRegionBase(region: CropRegionData) {
        _uiState.update { it.copy(cropRegionBase = region) }
    }

    fun clearCropRegion() {
        _uiState.update {
            it.copy(
                cropModeEnabled = false,
                cropHideOutside = false,
                cropRegionBase = null,
            )
        }
    }

    fun openReportDialog(preferredScope: ReportViewScope? = null) {
        val st = _uiState.value
        if (!st.map1.isLoaded) return
        val chosen = preferredScope ?: when {
            st.cropModeEnabled && st.cropRegionBase != null -> ReportViewScope.CROPPED
            st.pantographCamera.scale > 1.15f -> ReportViewScope.VISIBLE_ZOOM
            else -> ReportViewScope.FULL_MAP
        }
        _uiState.update {
            it.copy(
                showReportDialog = true,
                reportScope = chosen,
                reportResult = null,
                isGeneratingReport = true,
            )
        }
        regenerateReport(chosen, st.reportMetadata)
    }

    fun setReportScope(scope: ReportViewScope) {
        val st = _uiState.value
        _uiState.update { it.copy(reportScope = scope, isGeneratingReport = true) }
        regenerateReport(scope, st.reportMetadata)
    }

    fun updateReportMetadata(metadata: SurveyReportMetadata) {
        val st = _uiState.value
        _uiState.update { it.copy(reportMetadata = metadata, isGeneratingReport = true) }
        regenerateReport(st.reportScope, metadata)
    }

    fun dismissReportDialog() {
        _uiState.update { it.copy(showReportDialog = false) }
    }

    fun downloadCurrentReport() {
        val rep = _uiState.value.reportResult ?: return
        viewModelScope.launch {
            try {
                val savedPath = withContext(Dispatchers.IO) {
                    SurveyReportGenerator.saveReportToDownloads(getApplication(), rep.file, rep.fileName)
                }
                _uiState.update { it.copy(statusMessage = "প্রতিবেদন সেভ হয়েছে: $savedPath") }
            } catch (e: Exception) {
                _uiState.update { it.copy(errorMessage = "সেভ করতে সমস্যা: ${e.localizedMessage ?: "আবার চেষ্টা করুন"}") }
            }
        }
    }

    private fun regenerateReport(scope: ReportViewScope, metadata: SurveyReportMetadata) {
        viewModelScope.launch {
            val st = _uiState.value
            try {
                val result = withContext(Dispatchers.Default) {
                    SurveyReportGenerator.generateA4Report(
                        context = getApplication(),
                        map1 = st.map1,
                        map2 = if (st.map2.isLoaded) st.map2 else null,
                        extraLayers = st.extraLayers,
                        mode = st.mode,
                        fineTune = st.fineTune,
                        inkSettings = st.inkSettings,
                        rubberSheetEnabled = st.rubberSheetEnabled,
                        ransacProtectionEnabled = st.ransacProtectionEnabled,
                        outlierIndices = st.qualityReport?.outlierIndices ?: emptySet(),
                        scope = scope,
                        cropRegionBase = st.cropRegionBase,
                        camera = st.pantographCamera,
                        viewportW = st.viewportWidth,
                        viewportH = st.viewportHeight,
                        metadata = metadata,
                    )
                }
                _uiState.update {
                    it.copy(reportResult = result, isGeneratingReport = false)
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isGeneratingReport = false,
                        errorMessage = "প্রতিবেদন তৈরি করতে সমস্যা: ${e.localizedMessage ?: "আবার চেষ্টা করুন"}",
                    )
                }
            }
        }
    }

    fun setShowExportSheet(show: Boolean) = _uiState.update { it.copy(showExportSheet = show) }

    fun exportSingleLayerOriginal(layer: MapLayer, shareToWhatsApp: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadingMessage = "নকশা ${toBengaliDigits(layer.slotNumber)} প্রস্তুত হচ্ছে...") }
            try {
                val res = withContext(Dispatchers.IO) {
                    OriginalResolutionExporter.exportSingleLayerOriginal(
                        context = getApplication(),
                        layer = layer,
                        saveToDownloads = !shareToWhatsApp,
                    )
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        showExportSheet = if (shareToWhatsApp) false else it.showExportSheet,
                        statusMessage = if (shareToWhatsApp) {
                            "হোয়াটসঅ্যাপে PDF ডকুমেন্ট হিসেবে পাঠানো হচ্ছে..."
                        } else {
                            "অরিজিনাল রেজুলেশনে সেভ হয়েছে: ${res.savedLocationLabel}"
                        },
                    )
                }
                if (shareToWhatsApp) {
                    HybridPdfExporter.sharePdfToWhatsApp(getApplication(), res.shareUri)
                }
            } catch (_: OutOfMemoryError) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "ফাইলটি অনেক বড় — মেমোরি কম! অন্য অ্যাপ বন্ধ করে আবার চেষ্টা করুন।",
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "এক্সপোর্ট করতে সমস্যা: ${e.localizedMessage ?: "আবার চেষ্টা করুন"}",
                    )
                }
            }
        }
    }

    fun exportFullBundle(shareToWhatsApp: Boolean) {
        val st = _uiState.value
        if (!st.map1.isLoaded) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadingMessage = "বান্ডেল PDF তৈরি হচ্ছে...") }
            try {
                val res = withContext(Dispatchers.Default) {
                    OriginalResolutionExporter.exportFullBundlePdf(
                        context = getApplication(),
                        map1 = st.map1,
                        map2 = if (st.map2.isLoaded) st.map2 else null,
                        extraLayers = st.extraLayers,
                        mode = st.mode,
                        fineTune = st.fineTune,
                        inkSettings = st.inkSettings,
                        rubberSheetEnabled = st.rubberSheetEnabled,
                        ransacProtectionEnabled = st.ransacProtectionEnabled,
                        saveToDownloads = !shareToWhatsApp,
                        onProgress = { msg ->
                            _uiState.update { it.copy(loadingMessage = msg) }
                        },
                    )
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        showExportSheet = false,
                        statusMessage = if (shareToWhatsApp) {
                            "বান্ডেল PDF হোয়াটসঅ্যাপে পাঠানো হচ্ছে..."
                        } else {
                            "বান্ডেল PDF সেভ হয়েছে: ${res.savedLocationLabel}"
                        },
                    )
                }
                if (shareToWhatsApp) {
                    HybridPdfExporter.sharePdfToWhatsApp(getApplication(), res.shareUri)
                }
            } catch (_: OutOfMemoryError) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "বান্ডেল PDF অনেক বড় — মেমোরি কম! নকশাগুলো আলাদাভাবে ডাউনলোড বা শেয়ার করুন।",
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "বান্ডেল PDF তৈরি করতে সমস্যা: ${e.localizedMessage ?: "আবার চেষ্টা করুন"}",
                    )
                }
            }
        }
    }

    fun exportHybridPdfDirectWhatsApp() {
        val st = _uiState.value
        if (!st.map1.isLoaded) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadingMessage = "পূর্ণ রেজুলেশন PDF তৈরি হচ্ছে...") }
            try {
                val res = withContext(Dispatchers.Default) {
                    HybridPdfExporter.exportHybridPdf(
                        context = getApplication(),
                        map1 = st.map1,
                        map2 = if (st.map2.isLoaded) st.map2 else null,
                        extraLayers = st.extraLayers,
                        mode = st.mode,
                        fineTune = st.fineTune,
                        inkSettings = st.inkSettings,
                        rubberSheetEnabled = st.rubberSheetEnabled,
                        ransacProtectionEnabled = st.ransacProtectionEnabled,
                        onProgress = { msg -> _uiState.update { it.copy(loadingMessage = msg) } },
                    )
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        showExportSheet = false,
                        statusMessage = "হোয়াটসঅ্যাপে PDF পাঠানো হচ্ছে...",
                    )
                }
                HybridPdfExporter.sharePdfToWhatsApp(getApplication(), res.shareUri)
            } catch (_: OutOfMemoryError) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "মেমোরি কম! অন্য অ্যাপ বন্ধ করে আবার চেষ্টা করুন।",
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "PDF তৈরি করতে সমস্যা: ${e.localizedMessage ?: "আবার চেষ্টা করুন"}",
                    )
                }
            }
        }
    }

    fun clearMessages() = _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
}
