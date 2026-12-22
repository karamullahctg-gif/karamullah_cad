package com.example.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import com.example.model.AlignRelationHint
import com.example.model.AppStep
import com.example.model.CameraState
import com.example.model.FineTuneAdjust
import com.example.model.MapLayer
import com.example.model.formatMouzaScaleShort
import com.example.model.toBengaliDigits
import com.example.processing.AutoPantographMatcher
import com.example.processing.LensDistortionCorrector
import com.example.processing.MapImageProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

internal class PantographLayerProcessor(
    private val app: Application,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<PantographUiState>,
    private val scheduleTileUpdate: (Long) -> Unit,
) {
    fun loadUriIntoSlot(slotNumber: Int, uri: Uri) {
        val chosenScale = uiState.value.pendingPickerScale
        scope.launch {
            uiState.update {
                it.copy(isLoading = true, loadingMessage = "উচ্চ রেজোলিউশনে নকশা লোড হচ্ছে...", errorMessage = null)
            }
            try {
                try {
                    app.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                } catch (_: SecurityException) {
                    // Non-persistable URI from photo picker is still readable in current session
                }
                val fileName = withContext(Dispatchers.IO) { MapImageProcessor.getDisplayName(app, uri) }
                val layerColor = uiState.value.layers.firstOrNull { it.slotNumber == slotNumber }?.colorOption
                    ?: PantographFocusHelper.defaultColorForSlot(slotNumber)
                val settings = uiState.value.inkSettings
                val (loaded, tinted) = withContext(Dispatchers.Default) {
                    val src = MapImageProcessor.loadFromUri(app, uri, slotNumber = slotNumber, pageIndex = 0)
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
                )
            } catch (e: Exception) {
                uiState.update {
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
    ) {
        uiState.update { state ->
            val vw = state.viewportWidth
            val vh = state.viewportHeight
            val cam = if (vw > 1f && vh > 1f) {
                PantographFocusHelper.computeFitCamera(tintedBitmap.width, tintedBitmap.height, vw, vh)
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
                    colorOption = PantographFocusHelper.defaultColorForSlot(slotNumber),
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
            )
            val willAutoMatch = slotNumber == 2 && state.autoMatchAfterLoad
            val smartCam = if (slotNumber == 2 && !willAutoMatch && draftState.map1.points.isNotEmpty()) {
                PantographFocusHelper.computeSmartFocusCameraForMap2(draftState, 0)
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
        val shouldAutoMatch = slotNumber == 2 && uiState.value.autoMatchAfterLoad
        if (shouldAutoMatch) {
            uiState.update { it.copy(autoMatchAfterLoad = false) }
            runAutoPantograph()
        } else {
            scheduleTileUpdate(35L)
        }
    }

    fun runAutoPantograph() {
        val state = uiState.value
        if (!state.map1.isLoaded) {
            uiState.update { it.copy(pendingPickerSlot = 1, showAddMapDialog = true) }
            return
        }
        if (!state.map2.isLoaded) {
            uiState.update {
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

        scope.launch {
            uiState.update {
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
                    uiState.update {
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
                uiState.update { st ->
                    val fitCam = if (st.viewportWidth > 1f && st.viewportHeight > 1f) {
                        val baseCam = PantographFocusHelper.computeFitCamera(st.map1.width, st.map1.height, st.viewportWidth, st.viewportHeight)
                        if (result.relation == AutoPantographMatcher.MatchRelation.OVERLAP) {
                            baseCam
                        } else {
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
                scheduleTileUpdate(40L)
            } catch (e: Exception) {
                uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "অটো মিল করতে সমস্যা হয়েছে: ${e.localizedMessage ?: "আবার চেষ্টা করুন"}",
                    )
                }
            }
        }
    }

    fun reprocessLayerColor(slotNumber: Int) {
        val layer = uiState.value.layers.firstOrNull { it.slotNumber == slotNumber } ?: return
        val source = layer.sourceBitmap ?: return
        val color = layer.colorOption
        val k1 = layer.lensK1
        val k2 = layer.lensK2
        val settings = uiState.value.inkSettings
        scope.launch {
            val tinted = withContext(Dispatchers.Default) {
                val geometrySrc = LensDistortionCorrector.undistort(source, k1, k2)
                try {
                    MapImageProcessor.extractTintedInkBitmap(geometrySrc, color, settings)
                } finally {
                    if (geometrySrc !== source) geometrySrc.recycle()
                }
            }
            uiState.update { st ->
                st.copy(
                    layers = st.layers.map {
                        if (it.slotNumber == slotNumber) it.copy(tintedBitmap = tinted) else it
                    },
                    highResTile = st.highResTile?.takeIf { it.slotNumber != slotNumber },
                    secondaryHighResTile = st.secondaryHighResTile?.takeIf { it.slotNumber != slotNumber },
                )
            }
            scheduleTileUpdate(80L)
        }
    }

    suspend fun reprocessAllLoadedLayers() {
        val state = uiState.value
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
        uiState.update { st ->
            st.copy(
                layers = st.layers.map { layer ->
                    updates[layer.slotNumber]?.let { layer.copy(tintedBitmap = it) } ?: layer
                },
                highResTile = null,
                secondaryHighResTile = null,
            )
        }
        scheduleTileUpdate(80L)
    }
}
