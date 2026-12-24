package com.example.ui.pantograph

import android.app.Application
import com.example.data.HybridPdfExporter
import com.example.data.MapExportHelper
import com.example.data.OriginalResolutionExporter
import com.example.data.ReportViewScope
import com.example.data.SurveyReportGenerator
import com.example.data.SurveyReportMetadata
import com.example.model.MapLayer
import com.example.model.toBengaliDigits
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class PantographExportController(
    private val app: Application,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<PantographUiState>,
) {
    fun exportPng() {
        val st = uiState.value
        if (!st.map1.isLoaded) return
        scope.launch {
            uiState.update { it.copy(isLoading = true, loadingMessage = "সুপারইম্পোজ ছবি তৈরি হচ্ছে...") }
            try {
                val filename = withContext(Dispatchers.IO) {
                    MapExportHelper.exportSuperimposedPng(
                        context = app,
                        map1 = st.map1,
                        map2 = st.map2.takeIf { it.isLoaded },
                        extraLayers = st.extraLayers,
                        mode = st.mode,
                        fineTune = st.fineTune,
                        rubberSheetEnabled = st.rubberSheetEnabled,
                        ransacProtectionEnabled = st.ransacProtectionEnabled,
                    )
                }
                uiState.update {
                    it.copy(
                        isLoading = false,
                        statusMessage = "সংরক্ষিত হয়েছে: Pictures/Pantograph/$filename",
                    )
                }
            } catch (_: OutOfMemoryError) {
                uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "মেমোরি কম! অন্য অ্যাপ বন্ধ করে আবার চেষ্টা করুন।",
                    )
                }
            } catch (e: Exception) {
                uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "এক্সপোর্ট ব্যর্থ: ${e.localizedMessage ?: "সমস্যা হয়েছে"}",
                    )
                }
            }
        }
    }

    fun exportHybridPdf() {
        val st = uiState.value
        if (!st.map1.isLoaded) return
        scope.launch {
            uiState.update {
                it.copy(isLoading = true, loadingMessage = "হাইব্রিড PDF তৈরি হচ্ছে...", errorMessage = null)
            }
            try {
                val result = withContext(Dispatchers.Default) {
                    HybridPdfExporter.exportHybridPdf(
                        context = app,
                        map1 = st.map1,
                        map2 = st.map2.takeIf { it.isLoaded },
                        extraLayers = st.extraLayers,
                        mode = st.mode,
                        fineTune = st.fineTune,
                        inkSettings = st.inkSettings,
                        rubberSheetEnabled = st.rubberSheetEnabled,
                        ransacProtectionEnabled = st.ransacProtectionEnabled,
                        onProgress = { msg ->
                            uiState.update { cur -> cur.copy(loadingMessage = msg) }
                        },
                    )
                }
                uiState.update {
                    it.copy(
                        isLoading = false,
                        lastPdfExport = result,
                        statusMessage = "PDF প্রস্তুত হয়েছে: ${result.fileName}",
                    )
                }
            } catch (_: OutOfMemoryError) {
                uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "মেমোরি কম! একটি একটি নকশা আলাদাভাবে এক্সপোর্ট করে দেখুন।",
                    )
                }
            } catch (e: Exception) {
                uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "PDF তৈরি ব্যর্থ: ${e.localizedMessage ?: "আবার চেষ্টা করুন"}",
                    )
                }
            }
        }
    }

    fun downloadCurrentReport() {
        val rep = uiState.value.reportResult ?: return
        scope.launch {
            try {
                val savedPath = withContext(Dispatchers.IO) {
                    SurveyReportGenerator.saveReportToDownloads(app, rep.file, rep.fileName)
                }
                uiState.update { it.copy(statusMessage = "প্রতিবেদন সেভ হয়েছে: $savedPath") }
            } catch (e: Exception) {
                uiState.update { it.copy(errorMessage = "সেভ করতে সমস্যা: ${e.localizedMessage ?: "আবার চেষ্টা করুন"}") }
            }
        }
    }

    fun regenerateReport(reportScope: ReportViewScope, metadata: SurveyReportMetadata) {
        scope.launch {
            val st = uiState.value
            try {
                val result = withContext(Dispatchers.Default) {
                    SurveyReportGenerator.generateA4Report(
                        context = app,
                        map1 = st.map1,
                        map2 = if (st.map2.isLoaded) st.map2 else null,
                        extraLayers = st.extraLayers,
                        mode = st.mode,
                        fineTune = st.fineTune,
                        inkSettings = st.inkSettings,
                        rubberSheetEnabled = st.rubberSheetEnabled,
                        ransacProtectionEnabled = st.ransacProtectionEnabled,
                        outlierIndices = st.qualityReport?.outlierIndices ?: emptySet(),
                        scope = reportScope,
                        cropRegionBase = st.cropRegionBase,
                        camera = st.pantographCamera,
                        viewportW = st.viewportWidth,
                        viewportH = st.viewportHeight,
                        metadata = metadata,
                    )
                }
                uiState.update {
                    it.copy(reportResult = result, isGeneratingReport = false)
                }
            } catch (e: Exception) {
                uiState.update {
                    it.copy(
                        isGeneratingReport = false,
                        errorMessage = "প্রতিবেদন তৈরি করতে সমস্যা: ${e.localizedMessage ?: "আবার চেষ্টা করুন"}",
                    )
                }
            }
        }
    }

    fun exportSingleLayerOriginal(layer: MapLayer, shareToWhatsApp: Boolean) {
        scope.launch {
            uiState.update { it.copy(isLoading = true, loadingMessage = "নকশা ${toBengaliDigits(layer.slotNumber)} প্রস্তুত হচ্ছে...") }
            try {
                val res = withContext(Dispatchers.IO) {
                    OriginalResolutionExporter.exportSingleLayerOriginal(
                        context = app,
                        layer = layer,
                        saveToDownloads = !shareToWhatsApp,
                    )
                }
                uiState.update {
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
                    runCatching { HybridPdfExporter.sharePdfToWhatsApp(app, res.shareUri) }
                        .onFailure { e ->
                            uiState.update {
                                it.copy(errorMessage = "শেয়ার করা যায়নি: ${e.localizedMessage ?: "আবার চেষ্টা করুন"}")
                            }
                        }
                }
            } catch (_: OutOfMemoryError) {
                uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "ফাইলটি অনেক বড় — মেমোরি কম! অন্য অ্যাপ বন্ধ করে আবার চেষ্টা করুন।",
                    )
                }
            } catch (e: Exception) {
                uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "এক্সপোর্ট করতে সমস্যা: ${e.localizedMessage ?: "আবার চেষ্টা করুন"}",
                    )
                }
            }
        }
    }

    fun exportFullBundle(shareToWhatsApp: Boolean) {
        val st = uiState.value
        if (!st.map1.isLoaded) return
        scope.launch {
            uiState.update { it.copy(isLoading = true, loadingMessage = "বান্ডেল PDF তৈরি হচ্ছে...") }
            try {
                val res = withContext(Dispatchers.Default) {
                    OriginalResolutionExporter.exportFullBundlePdf(
                        context = app,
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
                            uiState.update { it.copy(loadingMessage = msg) }
                        },
                    )
                }
                uiState.update {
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
                    runCatching { HybridPdfExporter.sharePdfToWhatsApp(app, res.shareUri) }
                        .onFailure { e ->
                            uiState.update {
                                it.copy(errorMessage = "শেয়ার করা যায়নি: ${e.localizedMessage ?: "আবার চেষ্টা করুন"}")
                            }
                        }
                }
            } catch (_: OutOfMemoryError) {
                uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "বান্ডেল PDF অনেক বড় — মেমোরি কম! নকশাগুলো আলাদাভাবে ডাউনলোড বা শেয়ার করুন।",
                    )
                }
            } catch (e: Exception) {
                uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "বান্ডেল PDF তৈরি করতে সমস্যা: ${e.localizedMessage ?: "আবার চেষ্টা করুন"}",
                    )
                }
            }
        }
    }

    fun exportHybridPdfDirectWhatsApp() {
        val st = uiState.value
        if (!st.map1.isLoaded) return
        scope.launch {
            uiState.update { it.copy(isLoading = true, loadingMessage = "পূর্ণ রেজুলেশন PDF তৈরি হচ্ছে...") }
            try {
                val res = withContext(Dispatchers.Default) {
                    HybridPdfExporter.exportHybridPdf(
                        context = app,
                        map1 = st.map1,
                        map2 = if (st.map2.isLoaded) st.map2 else null,
                        extraLayers = st.extraLayers,
                        mode = st.mode,
                        fineTune = st.fineTune,
                        inkSettings = st.inkSettings,
                        rubberSheetEnabled = st.rubberSheetEnabled,
                        ransacProtectionEnabled = st.ransacProtectionEnabled,
                        onProgress = { msg -> uiState.update { it.copy(loadingMessage = msg) } },
                    )
                }
                uiState.update {
                    it.copy(
                        isLoading = false,
                        showExportSheet = false,
                        statusMessage = "হোয়াটসঅ্যাপে PDF পাঠানো হচ্ছে...",
                    )
                }
                runCatching { HybridPdfExporter.sharePdfToWhatsApp(app, res.shareUri) }
                    .onFailure { e ->
                        uiState.update {
                            it.copy(errorMessage = "শেয়ার করা যায়নি: ${e.localizedMessage ?: "আবার চেষ্টা করুন"}")
                        }
                    }
            } catch (_: OutOfMemoryError) {
                uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "মেমোরি কম! অন্য অ্যাপ বন্ধ করে আবার চেষ্টা করুন।",
                    )
                }
            } catch (e: Exception) {
                uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "PDF তৈরি করতে সমস্যা: ${e.localizedMessage ?: "আবার চেষ্টা করুন"}",
                    )
                }
            }
        }
    }
}
