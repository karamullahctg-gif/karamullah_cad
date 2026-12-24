package com.example.ui.pantograph

import com.example.data.GeneratedReportResult
import com.example.data.HybridPdfExportResult
import com.example.data.ReportViewScope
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
import com.example.processing.MeasureMode
import com.example.processing.MeasurementResult
import com.example.processing.PantographTransform
import com.example.processing.SurveyMeasurementCalculator
import kotlin.math.hypot

data class PantographUiState(
    val mode: TransformMode = TransformMode.TWO_POINT,
    val step: AppStep = AppStep.MAP_1,
    val layers: List<MapLayer> = listOf(
        MapLayer(
            id = "map_1",
            slotNumber = 1,
            fileName = "",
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
    val extraHighResTiles: Map<Int, HighResTile> = emptyMap(),
    val isRenderingHdTile: Boolean = false,
    val autoMatchSummary: String? = null,
    val autoMatchConfidence: Int? = null,
    val autoMatchAfterLoad: Boolean = false,
    val alignHint: AlignRelationHint = AlignRelationHint.OVERLAP,
    val cornerSnapEnabled: Boolean = false,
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
    val setupDialogSlot: Int? = null,
    val activeEditTargetSlot: Int = 2,
    val lastPdfExport: HybridPdfExportResult? = null,
) {
    val map1: MapLayer get() = layers.first()
    val map2: MapLayer get() = layers.getOrElse(1) {
        MapLayer(id = "map_2", slotNumber = 2, fileName = "", colorOption = MapColorOption.BLUE)
    }
    val extraLayers: List<MapLayer> get() = if (layers.size > 2) layers.drop(2) else emptyList()

    val activeTargetLayer: MapLayer
        get() = layers.firstOrNull { it.slotNumber == activeEditTargetSlot && it.slotNumber >= 2 } ?: map2

    val activeAnchorLayer: MapLayer
        get() = layers.firstOrNull {
            it.slotNumber == activeTargetLayer.anchorSlot && it.slotNumber != activeTargetLayer.slotNumber
        } ?: map1

    val activeAnchorDisplayPoints: List<PointFData>
        get() = if (activeTargetLayer.slotNumber == 2) map1.points else activeTargetLayer.anchorPoints

    val activeEditMode: TransformMode
        get() = if (activeTargetLayer.slotNumber == 2) mode else activeTargetLayer.alignMode

    val activeLayerForSingleView: MapLayer
        get() = if (step == AppStep.MAP_2) activeTargetLayer else activeAnchorLayer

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
        get() = when (step) {
            AppStep.MAP_2 -> activeTargetLayer
            AppStep.MAP_1 -> activeAnchorLayer
            AppStep.PANTOGRAPH -> map1
        }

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
