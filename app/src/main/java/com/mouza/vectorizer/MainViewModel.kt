package com.mouza.vectorizer

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mouza.vectorizer.core.DagNumber
import com.mouza.vectorizer.core.DagStatus
import com.mouza.vectorizer.core.MapResult
import com.mouza.vectorizer.core.MapScale
import com.mouza.vectorizer.core.Plot
import com.mouza.vectorizer.core.PlotMeasure
import com.mouza.vectorizer.core.Polyline
import com.mouza.vectorizer.core.CornerEditor
import com.mouza.vectorizer.export.PlotExporter
import com.mouza.vectorizer.core.MouzaPipeline
import com.mouza.vectorizer.core.PipelineConfig
import com.mouza.vectorizer.export.CsvExporter
import com.mouza.vectorizer.export.DxfExporter
import com.mouza.vectorizer.export.PdfExporter
import com.mouza.vectorizer.export.SvgExporter
import com.mouza.vectorizer.export.TrainingDataExporter
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.ui.PreviewRenderer
import com.mouza.vectorizer.core.DagIssue
import com.mouza.vectorizer.ocr.DagValidator
import com.mouza.vectorizer.ocr.DigitRecognizer
import com.mouza.vectorizer.ocr.DigitSegmenter
import com.mouza.vectorizer.ocr.ModelMeta
import com.mouza.vectorizer.training.DatasetImporter
import com.mouza.vectorizer.training.HardNegativeMiner
import com.mouza.vectorizer.training.ModelEvaluator
import com.mouza.vectorizer.training.SyntheticGenerator
import com.mouza.vectorizer.training.TrainingStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Rect
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

sealed interface UiState {
    data object Idle : UiState
    data class Working(val msg: String, val p: Float) : UiState
    data class Done(val result: MapResult, val preview: Bitmap) : UiState
    data class Error(val msg: String) : UiState
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow<UiState>(UiState.Idle)
    val state: StateFlow<UiState> = _state

    /** সংশোধনযোগ্য দাগ তালিকা */
    private val _dags = MutableStateFlow<List<DagNumber>>(emptyList())
    val dags: StateFlow<List<DagNumber>> = _dags

    /** প্লট (সম্পাদনযোগ্য) */
    private val _plots = MutableStateFlow<List<Plot>>(emptyList())
    val plots: StateFlow<List<Plot>> = _plots

    /** নকশার স্কেল ও ক্যালিব্রেশন */
    private val _scale = MutableStateFlow(MapScale())
    val scale: StateFlow<MapScale> = _scale

    /** নতুন নকশা খোলার পর স্কেল নিশ্চিত করা বাকি আছে কিনা */
    private val _needsScaleConfirmation = MutableStateFlow(false)
    val needsScaleConfirmation: StateFlow<Boolean> = _needsScaleConfirmation

    /** এডিটরে খোলা প্লট */
    private val _selected = MutableStateFlow<Int?>(null)
    val selected: StateFlow<Int?> = _selected

    /** মূল রেখা (মুছে ফেলা যায়) এবং ব্যবহারকারীর আঁকা মুক্ত রেখা (ভেতরে/বাইরে) */
    private val _lines = MutableStateFlow<List<Polyline>>(emptyList())
    val lines: StateFlow<List<Polyline>> = _lines
    private val _customLines = MutableStateFlow<List<Polyline>>(emptyList())
    val customLines: StateFlow<List<Polyline>> = _customLines

    // ---------- মডেল ও প্রশিক্ষণ ডেটা ----------
    private val prefs = app.getSharedPreferences("model", android.content.Context.MODE_PRIVATE)
    val store = TrainingStore(app)
    val meta = ModelMeta.load(app)

    /** ব্যবহারকারীর ক্যালিব্রেট করা থ্রেশহোল্ড (না থাকলে মডেলের meta-র মান) */
    private val _threshold = MutableStateFlow(prefs.getFloat("threshold", meta.confirmThreshold))
    val threshold: StateFlow<Float> = _threshold
    /** সর্বোচ্চ দাগ নম্বর (০ = অনুমান) */
    private val _maxDag = MutableStateFlow(prefs.getInt("max_dag", 0))
    val maxDag: StateFlow<Int> = _maxDag

    private val _deleted = MutableStateFlow<List<DagNumber>>(emptyList())
    val deleted: StateFlow<List<DagNumber>> = _deleted
    private var negatives: HardNegativeMiner.Result? = null

    private val _storeCounts = MutableStateFlow(store.counts())
    val storeCounts: StateFlow<Map<String, Int>> = _storeCounts
    val plotStore = com.mouza.vectorizer.training.PlotTrainingStore(app)
    val hasPlotKindModel: Boolean = MainViewModelPlotTrainHelper.hasPlotKindModel(app)
    private val _plotStoreCounts = MutableStateFlow(plotStore.counts())
    val plotStoreCounts: StateFlow<Map<String, Int>> = _plotStoreCounts
    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy
    private val _report = MutableStateFlow<ModelEvaluator.Report?>(null)
    val report: StateFlow<ModelEvaluator.Report?> = _report
    private val _validation = MutableStateFlow<DagValidator.Report?>(null)
    val validation: StateFlow<DagValidator.Report?> = _validation

    var preset: PipelineConfig = PipelineConfig.HASIMPUR
    private var textMask: Mat? = null
    private var gray: Mat? = null
    private var baseResult: MapResult? = null
    private var processJob: kotlinx.coroutines.Job? = null
    private var saveJob: kotlinx.coroutines.Job? = null
    private var currentProjectId: String? = null

    private val projectStore = com.mouza.vectorizer.data.ProjectStore(app)
    private val _savedProjects = MutableStateFlow(projectStore.list())
    val savedProjects: StateFlow<List<com.mouza.vectorizer.data.SavedProjectSummary>> = _savedProjects

    // এডিট ও ট্যাব বদলের পরেও ম্যাপের জুম, প্যান ও মোড অক্ষত রাখতে ViewModel-এ সংরক্ষণ
    var mapZoom: Float = 1f
    var mapPanX: Float = 0f
    var mapPanY: Float = 0f
    var mapModeName: String = "OPEN"

    fun resetMapViewport() {
        mapZoom = 1f
        mapPanX = 0f
        mapPanY = 0f
    }

    private val hrDecoderLock = Any()
    private var hrDecoder: android.graphics.BitmapRegionDecoder? = null
    private var hrDecoderW: Int = 0
    private var hrDecoderH: Int = 0

    private fun closeHrDecoder() {
        synchronized(hrDecoderLock) {
            runCatching { hrDecoder?.recycle() }
            hrDecoder = null
            hrDecoderW = 0
            hrDecoderH = 0
        }
    }

    private fun openHrDecoder(path: String?) {
        closeHrDecoder()
        if (path == null) return
        runCatching {
            val dec = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                android.graphics.BitmapRegionDecoder.newInstance(path)
            } else {
                @Suppress("DEPRECATION")
                android.graphics.BitmapRegionDecoder.newInstance(path, false)
            }
            if (dec != null) {
                synchronized(hrDecoderLock) {
                    hrDecoder = dec
                    hrDecoderW = dec.width
                    hrDecoderH = dec.height
                }
            }
        }
    }

    private fun scheduleProjectSave(immediate: Boolean = false) {
        val r = current() ?: return
        val name = _docName.value
        val existing = currentProjectId
        val scan = _scanPreview.value
        val grayRef = gray
        val baseOnly = bForSave()
        val customSnapshot = _customLines.value
        saveJob?.cancel()
        saveJob = viewModelScope.launch(Dispatchers.IO) {
            if (!immediate) kotlinx.coroutines.delay(450)
            val hrWriter: ((File) -> Unit)? = if (grayRef != null && !grayRef.empty()) {
                { outFile ->
                    runCatching {
                        val params = org.opencv.core.MatOfInt(org.opencv.imgcodecs.Imgcodecs.IMWRITE_JPEG_QUALITY, 90)
                        org.opencv.imgcodecs.Imgcodecs.imwrite(outFile.absolutePath, grayRef, params)
                        params.release()
                    }
                }
            } else null
            val id = projectStore.save(existing, name, baseOnly ?: r, scan, hrWriter, customSnapshot)
            currentProjectId = id
            _savedProjects.value = projectStore.list()
        }
    }

    fun loadProject(id: String) {
        viewModelScope.launch {
            _state.value = UiState.Working("সংরক্ষিত নকশা খোলা হচ্ছে…", 0.4f)
            val loaded = withContext(Dispatchers.IO) { projectStore.load(id) }
            if (loaded == null) {
                _state.value = UiState.Error("সংরক্ষিত নকশাটি পড়া যায়নি")
                return@launch
            }
            textMask?.release(); gray?.release()
            textMask = null; gray = null
            openHrDecoder(loaded.scanHrPath)
            currentProjectId = loaded.id
            _docName.value = loaded.name
            baseResult = loaded.result
            _dags.value = loaded.result.dags
            _plots.value = loaded.result.plots
            _lines.value = loaded.result.lines
            _customLines.value = loaded.customLines
            _scale.value = loaded.result.scale
            _needsScaleConfirmation.value = false
            _deleted.value = emptyList(); negatives = null; _report.value = null
            _scanPreview.value = loaded.scanPreview
            resetMapViewport()
            mapModeName = "OPEN"
            snapIndex = null; _preview.value = null
            plotUndo.clear(); plotRedo.clear(); _canUndoPlots.value = false; _canRedoPlots.value = false
            val preview = withContext(Dispatchers.Default) { PreviewRenderer.render(loaded.result, 2400) }
            _state.value = UiState.Done(loaded.result, preview)
        }
    }

    fun deleteProject(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            projectStore.delete(id)
            if (currentProjectId == id) currentProjectId = null
            _savedProjects.value = projectStore.list()
        }
    }

    private val _scanPreview = MutableStateFlow<Bitmap?>(null)
    /** মূল নকশার রঙিন ছোট ছবি (প্রসেসিং অ্যানিমেশন, ওভারলে ও আগে-পরে তুলনার জন্য) */
    val scanPreview: StateFlow<Bitmap?> = _scanPreview

    private val _docName = MutableStateFlow("মৌজা নকশা")
    val docName: StateFlow<String> = _docName

    private fun resolveDisplayName(uri: Uri): String {
        return runCatching {
            val cr = getApplication<Application>().contentResolver
            cr.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: "মৌজা নকশা"
    }

    fun cancelProcess() {
        processJob?.cancel()
        processJob = null
        _state.value = if (baseResult != null && _preview.value != null) {
            UiState.Done(current() ?: baseResult!!, _preview.value!!)
        } else {
            UiState.Idle
        }
    }

    fun process(uri: Uri) {
        processJob?.cancel()
        _docName.value = resolveDisplayName(uri)
        _scanPreview.value = null
        processJob = viewModelScope.launch {
            _state.value = UiState.Working("নকশা খোলা হচ্ছে…", 0.01f)
            try {
                val out = withContext(Dispatchers.Default) {
                    MouzaPipeline(getApplication()).run(
                        uri, preset,
                        confirmThreshold = _threshold.value,
                        maxDag = _maxDag.value.takeIf { it > 0 },
                        onPreview = { bmp -> _scanPreview.value = bmp },
                        isCancelled = { processJob?.isActive == false },
                    ) { m, p -> _state.value = UiState.Working(m, p) }
                }
                textMask?.release(); gray?.release(); closeHrDecoder()
                textMask = out.textMask; gray = out.gray; baseResult = out.result
                _dags.value = out.result.dags
                _deleted.value = emptyList(); negatives = out.negatives; _report.value = null
                _plots.value = out.result.plots
                _lines.value = out.result.lines
                _customLines.value = emptyList()
                snapIndex = null; _preview.value = null
                plotUndo.clear(); plotRedo.clear(); _canUndoPlots.value = false; _canRedoPlots.value = false
                currentProjectId = null
                resetMapViewport()
                mapModeName = "OPEN"
                _needsScaleConfirmation.value = true
                val preview = withContext(Dispatchers.Default) { PreviewRenderer.render(out.result, 2400) }
                _state.value = UiState.Done(out.result, preview)
                scheduleProjectSave()
            } catch (_: kotlinx.coroutines.CancellationException) {
                _needsScaleConfirmation.value = false
                _state.value = UiState.Idle
            } catch (e: Throwable) {
                _needsScaleConfirmation.value = false
                _state.value = UiState.Error(e.message ?: e.toString())
            }
        }
    }

    fun updateDag(id: Int, input: String) {
        val v = BanglaDigits.toEn(input)
        val updatedDags = _dags.value.map {
            if (it.id == id) it.copy(value = v, status = DagStatus.EDITED, confidence = 1f, issues = emptySet()) else it
        }
        _dags.value = updatedDags
        val editedDag = updatedDags.firstOrNull { it.id == id }
        if (editedDag != null) {
            val container = _plots.value.filter { PlotMeasure.contains(it.pts, editedDag.box.cx, editedDag.box.cy) }
                .minByOrNull { PlotMeasure.shoelacePx(it.pts) }
            if (container != null) {
                val combined = updatedDags
                    .filter { it.value.isNotEmpty() && PlotMeasure.contains(container.pts, it.box.cx, it.box.cy) }
                    .map { it.value }
                    .distinct()
                    .joinToString("/")
                if (combined != container.dag) {
                    setPlots(_plots.value.map { if (it.id == container.id) it.copy(dag = combined, edited = true) else it })
                }
            }
        }
        scheduleProjectSave(immediate = true)
    }

    fun confirmDag(id: Int) {
        _dags.value = _dags.value.map { if (it.id == id) it.copy(status = DagStatus.EDITED, confidence = 1f) else it }
        scheduleProjectSave(immediate = true)
    }

    // ---------- প্লট ----------
    val mmPerPx get() = baseResult?.mmPerPx ?: 0.127
    fun ftPerPx() = _scale.value.ftPerPx(mmPerPx)

    fun openPlot(id: Int?) { _selected.value = id }

    /** নকশায় ট্যাপ করা বিন্দু (কাজের পিক্সেলে) কোন প্লটে পড়েছে */
    fun openPlotAt(x: Float, y: Float) {
        val hit = _plots.value.filter { PlotMeasure.contains(it.pts, x, y) }
            .minByOrNull { PlotMeasure.shoelacePx(it.pts) }
        if (hit != null) _selected.value = hit.id
    }

    fun savePlot(p: Plot) {
        setPlots(_plots.value.map { if (it.id == p.id) p.copy(edited = true) else it })
    }

    fun updatePlotDag(plotId: Int, input: String) {
        val parts = input.split("/").map { BanglaDigits.toEn(it) }.filter { it.isNotEmpty() }
        val clean = parts.joinToString("/")
        val targetPlot = _plots.value.firstOrNull { it.id == plotId }
        if (targetPlot != null && parts.isNotEmpty()) {
            val insideIds = _dags.value.filter { PlotMeasure.contains(targetPlot.pts, it.box.cx, it.box.cy) }.map { it.id }
            if (insideIds.size == 1 && parts.size == 1) {
                val id = insideIds[0]
                _dags.value = _dags.value.map { d ->
                    if (d.id == id) d.copy(value = parts[0], status = DagStatus.EDITED, confidence = 1f, issues = emptySet()) else d
                }
            } else if (insideIds.size == parts.size && insideIds.isNotEmpty()) {
                val map = insideIds.zip(parts).toMap()
                _dags.value = _dags.value.map { d ->
                    val nv = map[d.id]
                    if (nv != null) d.copy(value = nv, status = DagStatus.EDITED, confidence = 1f, issues = emptySet()) else d
                }
            }
        }
        setPlots(_plots.value.map { if (it.id == plotId) it.copy(dag = clean, edited = true) else it })
        scheduleProjectSave(immediate = true)
    }

    // ---------- দাগ ফিল / ভাগ / জোড়া ----------
    private val _toast = MutableStateFlow<String?>(null)
    /** নকশা ট্যাবে দেখানোর ছোট বার্তা */
    val toast: StateFlow<String?> = _toast
    fun clearToast() { _toast.value = null }
    fun showToast(m: String) { _toast.value = m }

    private val _preview = MutableStateFlow<Bitmap?>(null)
    /** প্লট বদলালে নতুন করে আঁকা নকশা (null হলে প্রথমবারের ছবি) */
    val preview: StateFlow<Bitmap?> = _preview
    private var previewJob: kotlinx.coroutines.Job? = null
    private fun refreshPreview() {
        val r = current() ?: return
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            _preview.value = withContext(Dispatchers.Default) { PreviewRenderer.render(r, 2400) }
        }
    }

    private data class MapSnapshot(val plots: List<Plot>, val lines: List<Polyline>, val customLines: List<Polyline>)

    /** নকশা-স্তরের আনডু/রিডু (দাগ ফিল, ভাগ, জোড়া, মুক্ত রেখা, রেখা মোছা, কোণা এডিট, সংরক্ষণ) */
    private val plotUndo = ArrayDeque<MapSnapshot>()
    private val plotRedo = ArrayDeque<MapSnapshot>()
    private val _canUndoPlots = MutableStateFlow(false)
    val canUndoPlots: StateFlow<Boolean> = _canUndoPlots
    private val _canRedoPlots = MutableStateFlow(false)
    val canRedoPlots: StateFlow<Boolean> = _canRedoPlots

    private fun pushSnapshot() {
        plotUndo.addLast(MapSnapshot(_plots.value, _lines.value, _customLines.value))
        while (plotUndo.size > 30) plotUndo.removeFirst()
        plotRedo.clear()
        _canUndoPlots.value = true
        _canRedoPlots.value = false
    }

    private fun setPlots(list: List<Plot>) {
        pushSnapshot()
        _plots.value = list; snapIndex = null
        refreshPreview()
        scheduleProjectSave()
    }
    fun undoPlots() {
        val prev = plotUndo.removeLastOrNull() ?: return
        plotRedo.addLast(MapSnapshot(_plots.value, _lines.value, _customLines.value))
        _plots.value = prev.plots
        _lines.value = prev.lines
        _customLines.value = prev.customLines
        snapIndex = null
        _canUndoPlots.value = plotUndo.isNotEmpty(); _canRedoPlots.value = plotRedo.isNotEmpty()
        _toast.value = "আগের অবস্থায় ফেরানো হলো"; refreshPreview()
        scheduleProjectSave()
    }
    fun redoPlots() {
        val next = plotRedo.removeLastOrNull() ?: return
        plotUndo.addLast(MapSnapshot(_plots.value, _lines.value, _customLines.value))
        _plots.value = next.plots
        _lines.value = next.lines
        _customLines.value = next.customLines
        snapIndex = null
        _canUndoPlots.value = plotUndo.isNotEmpty(); _canRedoPlots.value = plotRedo.isNotEmpty()
        _toast.value = "পরের অবস্থায় নেওয়া হলো"; refreshPreview()
        scheduleProjectSave()
    }

    /** প্লটের ভেতরে বা বাইরে যেকোনো জায়গায় মুক্ত ভেক্টর রেখা যোগ করা (আনডু-যোগ্য) */
    fun addFreeLine(ax: Float, ay: Float, bx: Float, by: Float): Boolean {
        if (kotlin.math.hypot(bx - ax, by - ay) < 1.5f) {
            _toast.value = "দুটি বিন্দু খুব কাছাকাছি; আরেকটু দূরে ট্যাপ করুন"
            return false
        }
        pushSnapshot()
        val seg = Polyline(floatArrayOf(ax, ay, bx, by), closed = false)
        _customLines.value = _customLines.value + seg
        snapIndex = null
        refreshPreview()
        scheduleProjectSave()
        _toast.value = "নতুন মুক্ত রেখা যোগ হয়েছে (মোট ${BanglaDigits.toBn(_customLines.value.size.toString())}টি)"
        return true
    }

    /** যেকোনো মুক্ত রেখা, মূল রেখা বা দুই প্লটের মাঝের সাধারণ বাহু এক ট্যাপে মুছে ফেলা (আনডু-যোগ্য) */
    fun deleteLineAt(x: Float, y: Float, hitTolPx: Float): Boolean {
        val tol = hitTolPx.coerceAtLeast(4f)
        fun distToPolyline(pl: Polyline): Float {
            val xy = pl.xy
            val n = xy.size / 2
            if (n < 2) return Float.MAX_VALUE
            var best = Float.MAX_VALUE
            val segs = if (pl.closed) n else n - 1
            for (i in 0 until segs) {
                val j = (i + 1) % n
                val d = CornerEditor.segDist(x, y, xy[2 * i], xy[2 * i + 1], xy[2 * j], xy[2 * j + 1]).first
                if (d < best) best = d
            }
            return best
        }

        // ১) আগে ব্যবহারকারীর আঁকা মুক্ত রেখা পরীক্ষা
        val cList = _customLines.value
        var bestC = -1
        var bestCD = tol
        for (i in cList.indices) {
            val d = distToPolyline(cList[i])
            if (d <= bestCD) { bestCD = d; bestC = i }
        }
        if (bestC >= 0) {
            pushSnapshot()
            _customLines.value = cList.filterIndexed { idx, _ -> idx != bestC }
            snapIndex = null
            refreshPreview()
            scheduleProjectSave()
            _toast.value = "মুক্ত রেখা মুছে ফেলা হয়েছে"
            return true
        }

        // ২) এরপর মূল শনাক্তকৃত রেখা পরীক্ষা
        val rList = _lines.value
        var bestR = -1
        var bestRD = tol
        for (i in rList.indices) {
            val d = distToPolyline(rList[i])
            if (d <= bestRD) { bestRD = d; bestR = i }
        }
        if (bestR >= 0) {
            pushSnapshot()
            _lines.value = rList.filterIndexed { idx, _ -> idx != bestR }
            snapIndex = null
            refreshPreview()
            scheduleProjectSave()
            _toast.value = "রেখা মুছে ফেলা হয়েছে"
            return true
        }

        // ৩) না পেলে দুই প্লটের মাঝের সাধারণ বাহু মুছে জোড়া দেওয়ার চেষ্টা
        return deleteEdgeAt(x, y, tol)
    }

    /** মূল ক্যানভাস থেকে লাইভ কোণা এডিট এক আনডু ধাপে সংরক্ষণ */
    fun commitLivePlots(updated: List<Plot>, toastMsg: String? = null) {
        setPlots(updated)
        if (toastMsg != null) _toast.value = toastMsg
    }

    /** পাশাপাশি প্লটের ডাবল বাহু মিলিয়ে একক সীমানা ও স্বয়ংক্রিয় T-জংশন তৈরি (আনডু-যোগ্য) */
    fun weldSharedBorders() {
        val current = _plots.value
        if (current.size < 2) {
            _toast.value = "মেলানোর মতো পর্যাপ্ত প্লট নেই"
            return
        }
        val res = com.mouza.vectorizer.core.PlotTopology.weld(
            current,
            vertexTol = 4.5f,
            edgeTol = 4.5f,
            markEdited = true,
        )
        if (res.changedPlots == 0) {
            _toast.value = "সব প্লটের সীমানা আগেই একক বিন্দুতে মেলানো আছে"
            return
        }
        setPlots(res.plots)
        val mergedBn = BanglaDigits.toBn(res.mergedVertices.toString())
        val juncBn = BanglaDigits.toBn(res.insertedJunctions.toString())
        val plotBn = BanglaDigits.toBn(res.changedPlots.toString())
        _toast.value = "$plotBn টি প্লটের সীমানা মেলানো হয়েছে ($mergedBn কোণা, $juncBn T-জংশন)"
    }

    /** একাধিক প্লট একসাথে মুছে ফেলা (এক আনডু ধাপে) */
    fun deletePlots(ids: Set<Int>) {
        if (ids.isEmpty()) return
        val remaining = _plots.value.filterNot { it.id in ids }
        val removed = _plots.value.size - remaining.size
        if (removed == 0) return
        setPlots(remaining)
        _selected.value?.let { if (it in ids) _selected.value = null }
        _toast.value = "${BanglaDigits.toBn(removed.toString())}টি প্লট বাদ দেওয়া হয়েছে"
    }

    /** একাধিক প্লটের সোজা রেখার বাড়তি কোণা একসাথে বাদ দেওয়া (এক আনডু ধাপে) */
    fun straightenPlots(ids: Set<Int>): Pair<Int, Int> {
        if (ids.isEmpty()) return 0 to 0
        val maxOffPx = (0.5 / ftPerPx()).toFloat().coerceIn(0.8f, 3f)
        var changedPlots = 0
        var removedCorners = 0
        val updated = _plots.value.map { p ->
            if (p.id !in ids || p.n <= 3) p
            else {
                val (np, _) = CornerEditor.removeCollinear(p.pts, maxOffPx = maxOffPx)
                val diff = p.n - np.size / 2
                if (diff > 0) {
                    changedPlots++
                    removedCorners += diff
                    p.copy(pts = np, sideOverrideFt = emptyMap(), diagOverrideFt = emptyMap(), edited = true)
                } else p
            }
        }
        if (changedPlots > 0) {
            setPlots(updated)
            _toast.value = "${BanglaDigits.toBn(changedPlots.toString())}টি প্লট থেকে ${BanglaDigits.toBn(removedCorners.toString())}টি বাড়তি কোণা বাদ"
        } else {
            _toast.value = "নির্বাচিত প্লটগুলোতে বাড়তি কোণা পাওয়া যায়নি"
        }
        return changedPlots to removedCorners
    }

    /** একাধিক প্লটের ধরন একসাথে বদলানো (সাধারণ, পুকুর, পুকুর পাড়, বাড়ি/ভিটা, রাস্তা/খাল) + ট্রেনিং ডেটায় সংরক্ষণ */
    fun setPlotsKind(ids: Set<Int>, kind: com.mouza.vectorizer.core.PlotKind) {
        if (ids.isEmpty()) return
        val before = _plots.value
        var count = 0
        val updated = before.map { p ->
            if (p.id in ids && p.kind != kind) {
                count++
                p.copy(kind = kind, edited = true)
            } else p
        }
        if (count > 0) {
            setPlots(updated)
            val saved = MainViewModelPlotTrainHelper.saveManualLabel(plotStore, before, ids, kind, gray, textMask)
            if (saved > 0) _plotStoreCounts.value = plotStore.counts()
            val extra = if (saved > 0) " (ডেটায় $saved টি যোগ)" else ""
            _toast.value = "${BanglaDigits.toBn(count.toString())}টি প্লট \"${kind.bn}\" করা হয়েছে$extra"
        } else {
            _toast.value = "সবগুলো আগেই \"${kind.bn}\""
        }
    }

    /** একাধিক নির্বাচিত পাশাপাশি প্লট একসাথে জোড়া লাগানো (এক আনডু ধাপে) */
    fun mergeSelectedPlots(ids: Set<Int>): Pair<String, Int?> {
        if (ids.size < 2) return "কমপক্ষে ২টি প্লট বাছাই করুন" to null
        val selectedList = _plots.value.filter { it.id in ids }.toMutableList()
        if (selectedList.size < 2) return "প্লটগুলো পাওয়া যায়নি" to null
        val originalIds = selectedList.map { it.id }.toSet()
        var acc = selectedList.removeAt(0)
        var mergedCount = 1
        var progressed = true
        while (progressed && selectedList.isNotEmpty()) {
            progressed = false
            val idx = selectedList.indexOfFirst { com.mouza.vectorizer.core.PlotOps.touches(acc.pts, it.pts) }
            if (idx >= 0) {
                val other = selectedList[idx]
                val res = com.mouza.vectorizer.core.PlotFill.merge(acc.pts, other.pts)
                if (res is com.mouza.vectorizer.core.PlotFill.Result.Ok) {
                    val dag = (acc.dag.split("/") + other.dag.split("/")).filter { it.isNotEmpty() }.distinct().joinToString("/")
                    acc = acc.copy(pts = res.pts, dag = dag, kind = kindOf(res.pts, dag), sideOverrideFt = emptyMap(), diagOverrideFt = emptyMap(), edited = true)
                    selectedList.removeAt(idx)
                    mergedCount++
                    progressed = true
                }
            }
        }
        if (mergedCount < 2) {
            val msg = "নির্বাচিত প্লটগুলো পাশাপাশি ছোঁয়া নয়"
            _toast.value = msg
            return msg to null
        }
        val leftover = selectedList.associateBy { it.id }
        val resultList = ArrayList<Plot>(_plots.value.size - mergedCount + 1)
        for (p in _plots.value) {
            when {
                p.id == acc.id -> resultList.add(acc)
                p.id in leftover -> resultList.add(p)
                p.id in originalIds -> continue
                else -> resultList.add(p)
            }
        }
        setPlots(resultList)
        val dec = BanglaDigits.toBn(String.format(java.util.Locale.US, "%.2f", PlotMeasure.measure(acc, ftPerPx()).decimal))
        val msg = if (selectedList.isEmpty()) {
            "${BanglaDigits.toBn(mergedCount.toString())}টি প্লট জোড়া: ${label(acc)} · $dec শতাংশ"
        } else {
            "${BanglaDigits.toBn(mergedCount.toString())}টি জোড়া হলো (${BanglaDigits.toBn(selectedList.size.toString())}টি আলাদা ছিল)"
        }
        _toast.value = msg
        return msg to acc.id
    }

    private fun nextPlotId() = maxOf(_plots.value.maxOfOrNull { it.id } ?: -1, baseResult?.plots?.maxOfOrNull { it.id } ?: -1) + 1

    private fun kindOf(poly: FloatArray, dag: String): com.mouza.vectorizer.core.PlotKind {
        val area = PlotMeasure.shoelacePx(poly); var per = 0.0
        for (k in 0 until poly.size / 2) { val j = (k + 1) % (poly.size / 2)
            per += kotlin.math.hypot((poly[2 * k] - poly[2 * j]).toDouble(), (poly[2 * k + 1] - poly[2 * j + 1]).toDouble()) }
        return if (dag.isEmpty() && 2 * area / per < 8) com.mouza.vectorizer.core.PlotKind.STRIP else com.mouza.vectorizer.core.PlotKind.PLOT
    }

    /** নকশার কোনো প্লটের ভেতরে (x,y) থাকলে সেই প্লট (সবচেয়ে ছোটটি) */
    fun plotAt(x: Float, y: Float): Plot? = _plots.value.filter { PlotMeasure.contains(it.pts, x, y) }
        .minByOrNull { PlotMeasure.shoelacePx(it.pts) }

    /** দাগ ফিল: ট্যাপের জায়গায় বাদ পড়া প্লট তৈরি করে এডিটরে খোলা */
    fun fillAt(x: Float, y: Float) {
        val b = baseResult ?: return
        plotAt(x, y)?.let { _toast.value = "এখানে আগেই প্লট আছে: " + label(it); _selected.value = it.id; return }
        viewModelScope.launch {
            _toast.value = "প্লট খোঁজা হচ্ছে…"
            val r = withContext(Dispatchers.Default) {
                com.mouza.vectorizer.core.PlotFill.fill(b.lines, _plots.value, b.width, b.height, x, y)
            }
            when (r) {
                is com.mouza.vectorizer.core.PlotFill.Result.Fail -> _toast.value = r.reasonBn
                is com.mouza.vectorizer.core.PlotFill.Result.Ok -> {
                    val dag = com.mouza.vectorizer.core.PlotOps.dagsInside(r.pts, _dags.value)
                    val p = Plot(nextPlotId(), r.pts, dag, kindOf(r.pts, dag), edited = true)
                    setPlots(_plots.value + p)
                    val m = PlotMeasure.measure(p, ftPerPx())
                    _toast.value = "নতুন প্লট: ${label(p)} · ${BanglaDigits.toBn(String.format(java.util.Locale.US, "%.2f", m.decimal))} শতাংশ" +
                        if (r.gap > 0) " (ভাঙা রেখা জোড়া লাগিয়ে)" else ""
                    _selected.value = p.id
                }
            }
        }
    }

    private fun label(p: Plot) = if (p.dag.isNotEmpty()) "দাগ ${BanglaDigits.toBn(p.dag)}" else "প্লট ${BanglaDigits.toBn(p.id.toString())}"

    /**
     * ২-বিন্দু ভাগ। plot = এডিটরের বর্তমান অবস্থা; a, b = সীমানার দুই বিন্দু।
     * প্রথম অংশ আগের id পায়; দাগ নম্বর যে অংশের ভেতরে পড়ে সেখানে যায় (কোনোটায় না পড়লে প্রথম অংশে)।
     * ফেরত: (বার্তা, প্রথম অংশের id বা null)
     */
    fun splitPlot(plot: Plot, a: com.mouza.vectorizer.core.PlotOps.EdgePoint, b: com.mouza.vectorizer.core.PlotOps.EdgePoint): Pair<String, Int?> {
        return when (val r = com.mouza.vectorizer.core.PlotOps.split(plot.pts, a, b)) {
            is com.mouza.vectorizer.core.PlotOps.SplitResult.Fail -> r.reasonBn to null
            is com.mouza.vectorizer.core.PlotOps.SplitResult.Ok -> {
                var d1 = com.mouza.vectorizer.core.PlotOps.dagsInside(r.a, _dags.value)
                val d2 = com.mouza.vectorizer.core.PlotOps.dagsInside(r.b, _dags.value)
                if (d1.isEmpty() && d2.isEmpty()) d1 = plot.dag
                val p1 = plot.copy(pts = r.a, dag = d1, kind = kindOf(r.a, d1), sideOverrideFt = emptyMap(), diagOverrideFt = emptyMap(), edited = true)
                val p2 = Plot(nextPlotId(), r.b, d2, kindOf(r.b, d2), edited = true)
                setPlots(_plots.value.flatMap { if (it.id == plot.id) listOf(p1, p2) else listOf(it) })
                val f = ftPerPx()
                fun dec(p: Plot) = BanglaDigits.toBn(String.format(java.util.Locale.US, "%.2f", PlotMeasure.measure(p, f).decimal))
                "দুই ভাগ: ${dec(p1)} + ${dec(p2)} শতাংশ" to p1.id
            }
        }
    }

    /** যে প্লটগুলো এই প্লটকে ছোঁয় (জোড়া লাগানোর তালিকার জন্য) */
    fun touchingPlots(p: Plot): List<Plot> {
        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        for (i in 0 until p.n) { x0 = minOf(x0, p.pts[2 * i]); x1 = maxOf(x1, p.pts[2 * i]); y0 = minOf(y0, p.pts[2 * i + 1]); y1 = maxOf(y1, p.pts[2 * i + 1]) }
        return _plots.value.filter { q ->
            q.id != p.id && (0 until q.n).any { i -> q.pts[2 * i] in (x0 - 4)..(x1 + 4) && q.pts[2 * i + 1] in (y0 - 4)..(y1 + 4) } &&
                com.mouza.vectorizer.core.PlotOps.touches(p.pts, q.pts)
        }
    }

    /** দুই প্লট জোড়া: a-এর id থাকে, দাগ নম্বর মিলিয়ে "/" দিয়ে। ফেরত: (বার্তা, নতুন id বা null) */
    fun mergePlots(a: Plot, bId: Int): Pair<String, Int?> {
        val b = _plots.value.firstOrNull { it.id == bId } ?: return "দ্বিতীয় প্লট পাওয়া যায়নি" to null
        return when (val r = com.mouza.vectorizer.core.PlotFill.merge(a.pts, b.pts)) {
            is com.mouza.vectorizer.core.PlotFill.Result.Fail -> r.reasonBn to null
            is com.mouza.vectorizer.core.PlotFill.Result.Ok -> {
                val dag = (a.dag.split("/") + b.dag.split("/")).filter { it.isNotEmpty() }.distinct().joinToString("/")
                val m = a.copy(pts = r.pts, dag = dag, kind = kindOf(r.pts, dag), sideOverrideFt = emptyMap(), diagOverrideFt = emptyMap(), edited = true)
                setPlots(_plots.value.filterNot { it.id == bId }.map { if (it.id == a.id) m else it })
                val dec = BanglaDigits.toBn(String.format(java.util.Locale.US, "%.2f", PlotMeasure.measure(m, ftPerPx()).decimal))
                "জোড়া লাগানো হলো: ${label(m)} · $dec শতাংশ" to m.id
            }
        }
    }

    /** নকশা ট্যাবে দুই ট্যাপে জোড়া */
    fun mergeAt(firstId: Int, x: Float, y: Float): Boolean {
        val a = _plots.value.firstOrNull { it.id == firstId } ?: return false
        val b = plotAt(x, y) ?: run { _toast.value = "দ্বিতীয় ট্যাপে কোনো প্লট নেই"; return false }
        if (b.id == a.id) { _toast.value = "একই প্লট; পাশের প্লটে ট্যাপ করুন"; return false }
        _toast.value = mergePlots(a, b.id).first
        return true
    }

    /**
     * মূল ম্যাপে এক পয়েন্ট থেকে আরেক পয়েন্টে নতুন বাহু এঁকে প্লট ভাগ করা।
     * দুই প্রান্তে পাশের প্লটের সাথে স্বয়ংক্রিয় T-জংশন তৈরি হয় (আনডু-যোগ্য)।
     */
    fun drawEdge(ax: Float, ay: Float, bx: Float, by: Float, snapTolPx: Float): Boolean {
        if (kotlin.math.hypot(bx - ax, by - ay) < 2f) {
            _toast.value = "দুটি বিন্দু খুব কাছাকাছি; আরেকটু দূরে ট্যাপ করুন"
            return false
        }
        val current = _plots.value
        val mx = (ax + bx) * 0.5f
        val my = (ay + by) * 0.5f
        val vTol = snapTolPx.coerceIn(6f, 22f)
        val edgeReach = maxOf(snapTolPx * 1.4f, 12f)

        // মধ্যবিন্দু যে প্লটের ভেতরে আছে সেটি আগে পরীক্ষা; না হলে যে প্লটের সীমানায় দুই বিন্দুই সবচেয়ে কাছে
        val candidates = ArrayList<Plot>()
        plotAt(mx, my)?.let { candidates.add(it) }
        for (pl in current) {
            if (candidates.any { it.id == pl.id }) continue
            val da = CornerEditor.nearestEdge(pl.pts, ax, ay).second
            val db = CornerEditor.nearestEdge(pl.pts, bx, by).second
            if (da <= edgeReach && db <= edgeReach && PlotMeasure.contains(pl.pts, mx, my)) {
                candidates.add(pl)
            }
        }

        // ১) একক প্লটের ভেতরে হলে সরাসরি প্রজেক্ট করে ভাগ
        var lastErr = "দুই বিন্দু একই প্লটের সীমানায় থাকতে হবে"
        for (plot in candidates) {
            val pa = com.mouza.vectorizer.core.PlotOps.project(plot.pts, ax, ay, vTol)
            val pb = com.mouza.vectorizer.core.PlotOps.project(plot.pts, bx, by, vTol)
            val da = kotlin.math.hypot(pa.x - ax, pa.y - ay)
            val db = kotlin.math.hypot(pb.x - bx, pb.y - by)
            if (da > edgeReach || db > edgeReach) {
                lastErr = "দুটি বিন্দু প্লটের কোণা বা বাহুর ওপর ট্যাপ করুন"
                continue
            }
            when (val r = com.mouza.vectorizer.core.PlotOps.split(plot.pts, pa, pb)) {
                is com.mouza.vectorizer.core.PlotOps.SplitResult.Fail -> lastErr = r.reasonBn
                is com.mouza.vectorizer.core.PlotOps.SplitResult.Ok -> {
                    var d1 = com.mouza.vectorizer.core.PlotOps.dagsInside(r.a, _dags.value)
                    val d2 = com.mouza.vectorizer.core.PlotOps.dagsInside(r.b, _dags.value)
                    if (d1.isEmpty() && d2.isEmpty()) d1 = plot.dag
                    val p1 = plot.copy(
                        pts = r.a, dag = d1, kind = kindOf(r.a, d1),
                        sideOverrideFt = emptyMap(), diagOverrideFt = emptyMap(), edited = true,
                    )
                    val p2 = Plot(nextPlotId(), r.b, d2, kindOf(r.b, d2), edited = true)
                    val rawUpdated = current.flatMap { if (it.id == plot.id) listOf(p1, p2) else listOf(it) }
                    val welded = com.mouza.vectorizer.core.PlotTopology.weld(
                        rawUpdated,
                        vertexTol = 2.5f,
                        edgeTol = 2.5f,
                        markEdited = false,
                    ).plots
                    setPlots(welded)
                    val f = ftPerPx()
                    fun dec(p: Plot) = BanglaDigits.toBn(String.format(java.util.Locale.US, "%.2f", PlotMeasure.measure(p, f).decimal))
                    _toast.value = "নতুন বাহু যুক্ত: ${dec(p1)} + ${dec(p2)} শতাংশ"
                    return true
                }
            }
        }

        // ২) একাধিক প্লটের ওপর দিয়ে লম্বা রেখা গেলে প্রতিটি ক্রস-করা প্লট একসাথে ভাগ (এক আনডু ধাপে)
        var nextId = nextPlotId()
        val replacements = HashMap<Int, List<Plot>>()
        var splitCount = 0
        for (plot in current) {
            val hits = segmentPlotIntersections(ax, ay, bx, by, plot.pts, edgeReach)
            if (hits.size < 2) continue
            // পরপর থাকা ছেদবিন্দুর জোড়া নিয়ে যেটির মধ্যবিন্দু প্লটের ভেতরে আছে সেটি দিয়ে ভাগ
            for (k in 0 until hits.size - 1) {
                val h0 = hits[k]
                val h1 = hits[k + 1]
                if (kotlin.math.hypot(h1.second - h0.second, h1.third - h0.third) < 2.5f) continue
                val smx = (h0.second + h1.second) * 0.5f
                val smy = (h0.third + h1.third) * 0.5f
                if (!PlotMeasure.contains(plot.pts, smx, smy)) continue
                val pa = com.mouza.vectorizer.core.PlotOps.project(plot.pts, h0.second, h0.third, vTol)
                val pb = com.mouza.vectorizer.core.PlotOps.project(plot.pts, h1.second, h1.third, vTol)
                val r = com.mouza.vectorizer.core.PlotOps.split(plot.pts, pa, pb)
                if (r is com.mouza.vectorizer.core.PlotOps.SplitResult.Ok) {
                    var d1 = com.mouza.vectorizer.core.PlotOps.dagsInside(r.a, _dags.value)
                    val d2 = com.mouza.vectorizer.core.PlotOps.dagsInside(r.b, _dags.value)
                    if (d1.isEmpty() && d2.isEmpty()) d1 = plot.dag
                    val p1 = plot.copy(
                        pts = r.a, dag = d1, kind = kindOf(r.a, d1),
                        sideOverrideFt = emptyMap(), diagOverrideFt = emptyMap(), edited = true,
                    )
                    val p2 = Plot(nextId++, r.b, d2, kindOf(r.b, d2), edited = true)
                    replacements[plot.id] = listOf(p1, p2)
                    splitCount++
                    break
                }
            }
        }
        if (splitCount > 0) {
            val rawUpdated = current.flatMap { replacements[it.id] ?: listOf(it) }
            val welded = com.mouza.vectorizer.core.PlotTopology.weld(
                rawUpdated,
                vertexTol = 3.0f,
                edgeTol = 3.0f,
                markEdited = false,
            ).plots
            setPlots(welded)
            _toast.value = "${BanglaDigits.toBn(splitCount.toString())}টি প্লটে নতুন বাহু যুক্ত হয়েছে"
            return true
        }

        _toast.value = lastErr
        return false
    }

    /** A–B রেখাংশের সাথে প্লটের সীমানার সব ছেদবিন্দু: (t, x, y) t অনুযায়ী সাজানো */
    private fun segmentPlotIntersections(
        ax: Float, ay: Float, bx: Float, by: Float, pts: FloatArray, endTol: Float,
    ): List<Triple<Float, Float, Float>> {
        val n = pts.size / 2
        val found = ArrayList<Triple<Float, Float, Float>>()
        val rx = bx - ax
        val ry = by - ay
        for (i in 0 until n) {
            val j = (i + 1) % n
            val cx = pts[2 * i]; val cy = pts[2 * i + 1]
            val sx = pts[2 * j] - cx; val sy = pts[2 * j + 1] - cy
            val denom = rx * sy - ry * sx
            if (kotlin.math.abs(denom) < 1e-5f) continue
            val qpx = cx - ax; val qpy = cy - ay
            val t = (qpx * sy - qpy * sx) / denom
            val u = (qpx * ry - qpy * rx) / denom
            if (t in -0.02f..1.02f && u in -0.02f..1.02f) {
                val ix = ax + t.coerceIn(0f, 1f) * rx
                val iy = ay + t.coerceIn(0f, 1f) * ry
                if (found.none { kotlin.math.hypot(it.second - ix, it.third - iy) < 2.0f }) {
                    found.add(Triple(t.coerceIn(0f, 1f), ix, iy))
                }
            }
        }
        // যদি প্রান্তবিন্দু A বা B সরাসরি সীমানার কাছে থাকে কিন্তু কোণার কারণে মিস হয়
        if (CornerEditor.nearestEdge(pts, ax, ay).second <= endTol && found.none { kotlin.math.hypot(it.second - ax, it.third - ay) < 2.0f }) {
            found.add(Triple(0f, ax, ay))
        }
        if (CornerEditor.nearestEdge(pts, bx, by).second <= endTol && found.none { kotlin.math.hypot(it.second - bx, it.third - by) < 2.0f }) {
            found.add(Triple(1f, bx, by))
        }
        return found.sortedBy { it.first }
    }

    /**
     * মূল ম্যাপে বাহুর ওপর ট্যাপ করে সেটি মুছে ফেলা (দুই পাশের প্লট স্বয়ংক্রিয়ভাবে জোড়া লাগবে)।
     * বাইরের খোলা সীমানা মুছে প্লট নষ্ট হওয়া ঠেকাতে শুধু দুই প্লটের মাঝের সাধারণ বাহুতেই কাজ করে।
     */
    fun deleteEdgeAt(x: Float, y: Float, hitTolPx: Float): Boolean {
        val current = _plots.value
        val tol = hitTolPx.coerceAtLeast(4f)
        val hits = ArrayList<Pair<Plot, Float>>()
        for (pl in current) {
            val d = CornerEditor.nearestEdge(pl.pts, x, y).second
            if (d <= tol) hits.add(pl to d)
        }
        if (hits.isEmpty()) {
            _toast.value = "কোনো বাহু পাওয়া যায়নি—বাহুর ওপর ট্যাপ করুন"
            return false
        }
        val sorted = hits.sortedBy { it.second }.distinctBy { it.first.id }
        if (sorted.size < 2) {
            val plot = sorted[0].first
            if (plot.n <= 3) {
                _toast.value = "ত্রিভুজ প্লটের বাইরের বাহু মোছা যায় না (কমপক্ষে ৪টি কোণা দরকার)"
                return false
            }
            val e = CornerEditor.nearestEdge(plot.pts, x, y).first
            val j = (e + 1) % plot.n
            var mx = (plot.pts[2 * e] + plot.pts[2 * j]) * 0.5f
            var my = (plot.pts[2 * e + 1] + plot.pts[2 * j + 1]) * 0.5f
            // কাছাকাছি অপর প্লটের কোণা বা রেখার সংযোগস্থল থাকলে সেখানেই স্ন্যাপ
            val snapR = maxOf(tol * 2f, 10f)
            val snap = snapIndex()?.snap(mx, my, snapR, excludePlot = plot.id)
            var snapLabel = ""
            if (snap != null && snap.kind != CornerEditor.SnapKind.NONE) {
                mx = snap.x
                my = snap.y
                snapLabel = " · স্ন্যাপ: ${snap.kind.bn}"
            }
            // বাহু (e → j) বাদ দিয়ে দুই পাশের বাহু এক বিন্দু M(mx, my)-এ জোড়া
            val newPts = FloatArray((plot.n - 1) * 2)
            var w = 0
            for (k in 0 until plot.n) {
                if (k == e) {
                    newPts[w++] = mx
                    newPts[w++] = my
                } else if (k == j) {
                    continue
                } else {
                    newPts[w++] = plot.pts[2 * k]
                    newPts[w++] = plot.pts[2 * k + 1]
                }
            }
            val updatedPlot = plot.copy(
                pts = newPts,
                sideOverrideFt = emptyMap(),
                diagOverrideFt = emptyMap(),
                edited = true,
            )
            val rawUpdated = current.map { if (it.id == plot.id) updatedPlot else it }
            val welded = com.mouza.vectorizer.core.PlotTopology.weld(
                rawUpdated,
                vertexTol = 4.5f,
                edgeTol = 4.5f,
                markEdited = false,
            )
            setPlots(welded.plots)
            val juncNote = if (welded.insertedJunctions > 0) " (${BanglaDigits.toBn(welded.insertedJunctions.toString())} T-জংশন)" else ""
            _toast.value = "বাহু মুছে পাশের বাহু জোড়া হয়েছে$snapLabel$juncNote"
            return true
        }
        val a = sorted[0].first
        val b = sorted[1].first
        return when (val r = com.mouza.vectorizer.core.PlotFill.merge(a.pts, b.pts)) {
            is com.mouza.vectorizer.core.PlotFill.Result.Fail -> {
                _toast.value = "${r.reasonBn} (আগে 'সীমানা মেলান' চেপে দেখুন)"
                false
            }
            is com.mouza.vectorizer.core.PlotFill.Result.Ok -> {
                val dag = (a.dag.split("/") + b.dag.split("/")).filter { it.isNotEmpty() }.distinct().joinToString("/")
                val merged = a.copy(
                    pts = r.pts, dag = dag, kind = kindOf(r.pts, dag),
                    sideOverrideFt = emptyMap(), diagOverrideFt = emptyMap(), edited = true,
                )
                setPlots(current.filterNot { it.id == b.id }.map { if (it.id == a.id) merged else it })
                val dec = BanglaDigits.toBn(String.format(java.util.Locale.US, "%.2f", PlotMeasure.measure(merged, ftPerPx()).decimal))
                _toast.value = "বাহু মুছে জোড়া হলো: ${label(merged)} · $dec শতাংশ"
                true
            }
        }
    }

    // ---------- কোণা এডিট ----------
    private var snapIndex: CornerEditor.SnapIndex? = null

    /** স্ন্যাপের লক্ষ্য: ভেক্টর রেখার সংযোগ/বাঁক/রেখা + বর্তমান সব প্লটের কোণা (প্রথমবার তৈরি, পরে ক্যাশ) */
    fun snapIndex(): CornerEditor.SnapIndex? {
        snapIndex?.let { return it }
        val b = baseResult ?: return null
        return CornerEditor.SnapIndex(_lines.value + _customLines.value, _plots.value).also { snapIndex = it }
    }

    /**
     * কোণা এডিট সংরক্ষণ।
     * moves = সরানো প্রতিটি আসল কোণার [পুরনো x, পুরনো y, নতুন x, নতুন y];
     * withNeighbors হলে পাশের প্লটের একই কোণাও সরে (সীমানা ফাঁক/ওভারল্যাপ হয় না)।
     * ফেরত: কতগুলো পাশের প্লট বদলেছে।
     */
    fun savePlotWithCorners(p: Plot, moves: List<FloatArray>, withNeighbors: Boolean): Int {
        val before = _plots.value.firstOrNull { it.id == p.id }
        var list = _plots.value.map { if (it.id == p.id) p.copy(edited = true) else it }
        var changed = 0
        if (withNeighbors) {
            val r = CornerEditor.propagate(list, p.id, moves)
            val welded = com.mouza.vectorizer.core.PlotTopology.weld(
                r.first,
                vertexTol = 4.5f,
                edgeTol = 4.5f,
                markEdited = false,
            )
            list = welded.plots
            changed = maxOf(r.second, welded.changedPlots)
        }
        setPlots(list)
        val auto = baseResult?.plots?.firstOrNull { it.id == p.id }
        if (auto != null && before != null && !auto.pts.contentEquals(p.pts)) saveCornerLabel(auto, p)
        return changed
    }

    /**
     * কোণা-মডেলের ভবিষ্যৎ প্রশিক্ষণের জন্য লেবেল: স্বয়ংক্রিয় কোণা বনাম হাতে ঠিক করা কোণা।
     * training_data/corners/corner_edits.jsonl (প্রতি লাইনে একটি প্লট) + ওই এলাকার নকশার ছবি।
     */
    private fun saveCornerLabel(auto: Plot, fixed: Plot) {
        val g = gray ?: return
        runCatching {
            val dir = File(store.root, "corners").apply { mkdirs() }
            var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
            for (pts in listOf(auto.pts, fixed.pts)) for (i in 0 until pts.size / 2) {
                x0 = minOf(x0, pts[2 * i]); x1 = maxOf(x1, pts[2 * i]); y0 = minOf(y0, pts[2 * i + 1]); y1 = maxOf(y1, pts[2 * i + 1])
            }
            val pad = 24
            val rx = maxOf(0, x0.toInt() - pad); val ry = maxOf(0, y0.toInt() - pad)
            val rw = minOf(g.cols(), x1.toInt() + pad) - rx; val rh = minOf(g.rows(), y1.toInt() + pad) - ry
            if (rw <= 0 || rh <= 0) return
            val name = "plot_${fixed.id}_${System.currentTimeMillis().toString(36)}"
            val sub = g.submat(Rect(rx, ry, rw, rh))
            val bmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888); Utils.matToBitmap(sub, bmp); sub.release()
            File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }; bmp.recycle()
            fun arr(p: FloatArray) = (0 until p.size / 2).joinToString(",", "[", "]") {
                "[${"%.2f".format(java.util.Locale.US, p[2 * it] - rx)},${"%.2f".format(java.util.Locale.US, p[2 * it + 1] - ry)}]"
            }
            File(dir, "corner_edits.jsonl").appendText(
                "{\"image\":\"$name.png\",\"plot\":${fixed.id},\"dag\":\"${fixed.dag}\",\"offset\":[$rx,$ry]," +
                    "\"auto\":${arr(auto.pts)},\"fixed\":${arr(fixed.pts)}}\n")
            _storeCounts.value = store.counts()
        }
    }

    /**
     * এডিটরের পেছনে দেখানোর জন্য নকশার আসল ছবির অংশ (কাজের পিক্সেলে rect)।
     * লম্বা দিক maxSide-এর বেশি হলে ছোট করা হয়। ফেরত: ছবি ও আসল rect [x0,y0,x1,y1]।
     */
    fun mapCrop(x0: Float, y0: Float, x1: Float, y1: Float, maxSide: Int = 1600): Pair<Bitmap, IntArray>? {
        val g = gray
        if (g != null && !g.empty()) {
            return runCatching {
                val rx = x0.toInt().coerceIn(0, g.cols() - 1); val ry = y0.toInt().coerceIn(0, g.rows() - 1)
                val rx1 = x1.toInt().coerceIn(rx + 1, g.cols()); val ry1 = y1.toInt().coerceIn(ry + 1, g.rows())
                val sub = g.submat(Rect(rx, ry, rx1 - rx, ry1 - ry))
                val s = minOf(1.0, maxSide.toDouble() / maxOf(sub.cols(), sub.rows()))
                val small = Mat()
                if (s < 1.0) org.opencv.imgproc.Imgproc.resize(sub, small, org.opencv.core.Size(sub.cols() * s, sub.rows() * s), 0.0, 0.0,
                    org.opencv.imgproc.Imgproc.INTER_AREA) else sub.copyTo(small)
                sub.release()
                val bmp = Bitmap.createBitmap(small.cols(), small.rows(), Bitmap.Config.ARGB_8888)
                Utils.matToBitmap(small, bmp); small.release()
                bmp to intArrayOf(rx, ry, rx1, ry1)
            }.getOrNull()
        }
        val res = current() ?: return null
        val mapW = res.width.coerceAtLeast(1)
        val mapH = res.height.coerceAtLeast(1)
        val rx = x0.toInt().coerceIn(0, mapW - 1)
        val ry = y0.toInt().coerceIn(0, mapH - 1)
        val rx1 = x1.toInt().coerceIn(rx + 1, mapW)
        val ry1 = y1.toInt().coerceIn(ry + 1, mapH)
        return synchronized(hrDecoderLock) {
            val dec = hrDecoder ?: return@synchronized null
            if (dec.isRecycled || hrDecoderW <= 0 || hrDecoderH <= 0) return@synchronized null
            runCatching {
                val sx = hrDecoderW.toFloat() / mapW
                val sy = hrDecoderH.toFloat() / mapH
                val dx0 = (rx * sx).toInt().coerceIn(0, hrDecoderW - 1)
                val dy0 = (ry * sy).toInt().coerceIn(0, hrDecoderH - 1)
                val dx1 = (rx1 * sx).toInt().coerceIn(dx0 + 1, hrDecoderW)
                val dy1 = (ry1 * sy).toInt().coerceIn(dy0 + 1, hrDecoderH)
                val rw = dx1 - dx0
                val rh = dy1 - dy0
                var sample = 1
                while (maxOf(rw, rh) / (sample * 2) >= maxSide) sample *= 2
                val opts = android.graphics.BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.RGB_565 // হ্যাং-মুক্ত কম RAM
                }
                val bmp = dec.decodeRegion(android.graphics.Rect(dx0, dy0, dx1, dy1), opts) ?: return@runCatching null
                bmp to intArrayOf(rx, ry, rx1, ry1)
            }.getOrNull()
        }
    }

    fun resetPlot(id: Int): Plot? {
        val orig = baseResult?.plots?.firstOrNull { it.id == id } ?: return null
        setPlots(_plots.value.map { if (it.id == id) orig else it })
        return orig
    }

    fun deletePlot(id: Int) { setPlots(_plots.value.filterNot { it.id == id }); _selected.value = null }

    fun setScale(feetPerMapInch: Double) { _scale.value = MapScale(feetPerMapInch, 1.0); scheduleProjectSave() }

    fun confirmScale(feetPerMapInch: Double) {
        _scale.value = MapScale(feetPerMapInch, 1.0)
        _needsScaleConfirmation.value = false
        val ratio = kotlin.math.round(feetPerMapInch * 12.0).toInt()
        _toast.value = "স্কেল নিশ্চিত: ১ : ${BanglaDigits.toBn(ratio.toString())}"
        scheduleProjectSave()
    }

    /**
     * ক্যালিব্রেশন: কোনো বাহুর মাঠের আসল মাপ জানা থাকলে পুরো নকশার স্কেল সেই অনুযায়ী ঠিক করা।
     * নতুন গুণক = পুরাতন গুণক × (আসল মাপ / নকশা থেকে পাওয়া মাপ)
     */
    fun calibrate(plot: Plot, sideIdx: Int, actualFt: Double) {
        val auto = PlotMeasure.measure(plot.copy(sideOverrideFt = emptyMap(), diagOverrideFt = emptyMap()), ftPerPx()).autoSidesFt[sideIdx]
        if (auto <= 0 || actualFt <= 0) return
        val s = _scale.value
        _scale.value = s.copy(calibration = s.calibration * actualFt / auto)
        scheduleProjectSave()
    }

    fun resetCalibration() { _scale.value = _scale.value.copy(calibration = 1.0); scheduleProjectSave() }

    fun deleteDag(id: Int) {
        _dags.value.firstOrNull { it.id == id }?.let { _deleted.value = _deleted.value + it }
        _dags.value = _dags.value.filterNot { it.id == id }
    }

    // ---------- নিয়ম যাচাই ও থ্রেশহোল্ড ----------
    fun setMaxDag(v: Int) { _maxDag.value = v; prefs.edit().putInt("max_dag", v).apply() }

    /** নতুন থ্রেশহোল্ডে সব (হাতে সংশোধিত নয় এমন) নম্বরের অবস্থা আবার ঠিক করা, তারপর নিয়ম যাচাই */
    fun applyThreshold(t: Float) {
        _threshold.value = t; prefs.edit().putFloat("threshold", t).apply()
        val hard = setOf(DagIssue.HAS_JUNK, DagIssue.LEADING_ZERO)
        _dags.value = _dags.value.map { d ->
            if (d.status == DagStatus.EDITED || d.value.isEmpty()) d
            else d.copy(status = DigitRecognizer.statusFor(d.value, d.confidence, d.issues.intersect(hard), false, t))
        }
        runValidation()
    }

    fun resetThreshold() { prefs.edit().remove("threshold").apply(); applyThreshold(meta.confirmThreshold) }

    fun runValidation() {
        val (out, rep) = DagValidator.validate(_dags.value, _maxDag.value.takeIf { it > 0 }, _threshold.value)
        _dags.value = out; _validation.value = rep
    }

    fun evaluate() { _report.value = ModelEvaluator.evaluate(_dags.value, _deleted.value, _threshold.value) }

    // ---------- প্রশিক্ষণ ডেটা ----------
    private fun work(msg: String, block: suspend () -> String) {
        viewModelScope.launch {
            _busy.value = msg
            val res = try { withContext(Dispatchers.Default) { block() } } catch (e: Throwable) { "সমস্যা: ${e.message}" }
            _storeCounts.value = store.counts()
            _busy.value = null; _lastMsg.value = res
        }
    }
    private val _lastMsg = MutableStateFlow<String?>(null)
    val lastMsg: StateFlow<String?> = _lastMsg

    /**
     * এই নকশা থেকে ফোনের প্রশিক্ষণ ডেটায় যোগ:
     *  - হাতে যাচাই/সংশোধিত নম্বরের অঙ্ক (map_)
     *  - মুছে ফেলা বক্স → junk_text (map_)
     *  - স্বয়ংক্রিয় কঠিন নেগেটিভ: junk_line, junk_dot (neg_)
     *  - includeAuto হলে খুব উঁচু আত্মবিশ্বাসের (≥০.৯৯) নিশ্চিত নম্বরও (auto_), নিয়ম ভঙ্গ না থাকলে
     */
    fun saveTrainingFromMap(includeAuto: Boolean) {
        val text = textMask ?: return
        val tag = System.currentTimeMillis().toString(36)
        work("এই নকশার ডেটা সংরক্ষণ হচ্ছে…") {
            var nMap = 0; var nAuto = 0; var nNeg = 0
            for (d in _dags.value) {
                val auto = d.status == DagStatus.CONFIRMED && d.confidence >= 0.99f && d.issues.isEmpty()
                if (d.status != DagStatus.EDITED && !(includeAuto && auto)) continue
                val digits = DigitSegmenter.segment(text, d.box)
                if (digits.size != d.value.length) continue
                val pre = if (d.status == DagStatus.EDITED) "map" else "auto"
                digits.forEachIndexed { k, a -> if (store.save(d.value[k].toString(), "${pre}_${tag}_${d.id}_$k", a)) { if (pre == "map") nMap++ else nAuto++ } }
            }
            for (d in _deleted.value) DigitSegmenter.segment(text, d.box).forEachIndexed { k, a ->
                if (store.save("junk_text", "map_${tag}_${d.id}_$k", a)) nMap++
            }
            negatives?.samples?.forEach { if (store.save(it.label, it.name, it.arr)) nNeg++ }
            "সংরক্ষিত: যাচাই করা $nMap, স্বয়ংক্রিয় নিশ্চিত $nAuto, কঠিন নেগেটিভ $nNeg"
        }
    }

    fun generateSynthetic(count: Int) {
        val neg = negatives
        work("কৃত্রিম নম্বর তৈরি হচ্ছে…") {
            val gen = SyntheticGenerator(getApplication())
            val tag = System.currentTimeMillis().toString(36)
            val n = gen.generate(count, neg?.digitHeight ?: 20, neg?.linePatches ?: emptyList(), tag,
                progress = { _busy.value = "কৃত্রিম নম্বর তৈরি হচ্ছে… $it/$count" }) { l, name, a -> store.save(l, name, a) }
            "কৃত্রিম অঙ্ক তৈরি: $n"
        }
    }

    fun importDataset(uri: Uri, mode: DatasetImporter.Mode, offset: Int, maxPerClass: Int) {
        work("ডেটাসেট আমদানি হচ্ছে…") {
            val r = DatasetImporter(getApplication(), store).import(uri, mode, System.currentTimeMillis().toString(36), offset, maxPerClass) {
                _busy.value = "ডেটাসেট আমদানি হচ্ছে… $it"
            }
            "আমদানি: ${r.imported}, বাদ: ${r.skipped}"
        }
    }

    fun clearTraining(prefix: String?) = work("মুছে ফেলা হচ্ছে…") { store.clear(prefix); "মুছে ফেলা হয়েছে" }

    /** পুরো প্রশিক্ষণ ডেটা + মূল্যায়ন রিপোর্ট ZIP করে শেয়ার (কম্পিউটারে train_bn_digits.py চালানোর জন্য) */
    fun shareTrainingData(onIntent: (Intent) -> Unit) {
        viewModelScope.launch {
            _busy.value = "ZIP তৈরি হচ্ছে…"
            val intent = withContext(Dispatchers.IO) {
                val ctx = getApplication<Application>()
                val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
                _report.value?.let { File(store.root, "evaluation_report.csv").writeText(ModelEvaluator.toCsv(it)) }
                val zip = store.zipTo(File(dir, "training_data.zip"))
                val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", zip)
                Intent(Intent.ACTION_SEND).apply {
                    type = "application/zip"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            _busy.value = null
            onIntent(Intent.createChooser(intent, "প্রশিক্ষণ ডেটা শেয়ার"))
        }
    }

    // ---------- প্লটের ধরন (পুকুর/বাড়ি/রাস্তা) অফলাইন TFLite ট্রেনিং ----------
    fun reclassifyAllPlots() {
        val currentPlots = _plots.value
        if (currentPlots.isEmpty()) return
        viewModelScope.launch {
            _busy.value = "পুকুর, বাড়ি ও রাস্তা শনাক্ত হচ্ছে…"
            val (updated, msg) = withContext(Dispatchers.Default) {
                MainViewModelPlotTrainHelper.reclassifyPlots(getApplication(), currentPlots, gray, textMask)
            }
            setPlots(updated)
            _busy.value = null
            _lastMsg.value = msg
            _toast.value = msg
        }
    }

    fun savePlotTrainingFromMap(includeAuto: Boolean) {
        val currentPlots = _plots.value
        viewModelScope.launch {
            _busy.value = "প্লট প্যাচ সংরক্ষণ হচ্ছে…"
            val msg = withContext(Dispatchers.Default) {
                MainViewModelPlotTrainHelper.saveAllPlotsToTraining(
                    getApplication(), plotStore, currentPlots, gray, textMask, includeAuto
                )
            }
            _plotStoreCounts.value = plotStore.counts()
            _busy.value = null
            _lastMsg.value = msg
        }
    }

    fun clearPlotTraining(prefix: String?) {
        viewModelScope.launch {
            _busy.value = "প্লট ডেটা মুছে ফেলা হচ্ছে…"
            withContext(Dispatchers.Default) { plotStore.clear(prefix) }
            _plotStoreCounts.value = plotStore.counts()
            _busy.value = null
            _lastMsg.value = "প্লট ট্রেনিং ডেটা মুছে ফেলা হয়েছে"
        }
    }

    fun sharePlotTrainingData(onIntent: (Intent) -> Unit) {
        viewModelScope.launch {
            _busy.value = "প্লট ডেটা ZIP তৈরি হচ্ছে…"
            val intent = withContext(Dispatchers.IO) {
                MainViewModelPlotTrainHelper.buildSharePlotTrainingIntent(getApplication(), plotStore)
            }
            _busy.value = null
            onIntent(Intent.createChooser(intent, "প্লট ট্রেনিং ডেটা শেয়ার"))
        }
    }

    /** তালিকায় দেখানোর জন্য বক্সের আশপাশের ছোট ছবি */
    fun thumbnail(d: DagNumber): Bitmap? {
        val g = gray ?: return null
        val pad = 6
        val x0 = maxOf(0, d.box.x - pad); val y0 = maxOf(0, d.box.y - pad)
        val x1 = minOf(g.cols(), d.box.x + d.box.w + pad); val y1 = minOf(g.rows(), d.box.y + d.box.h + pad)
        val sub = g.submat(Rect(x0, y0, x1 - x0, y1 - y0))
        val bmp = Bitmap.createBitmap(sub.cols(), sub.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(sub, bmp); sub.release()
        return bmp
    }

    private fun bForSave(): MapResult? {
        val b = baseResult ?: return null
        return b.with(dags = _dags.value, plots = _plots.value, scale = _scale.value, lines = _lines.value)
    }

    private fun current(): MapResult? {
        val b = baseResult ?: return null
        return b.with(dags = _dags.value, plots = _plots.value, scale = _scale.value, lines = _lines.value + _customLines.value)
    }

    /** সব ফাইল তৈরি করে শেয়ার মেনু খোলে। */
    fun exportAll(onIntent: (Intent) -> Unit) {
        val r = current() ?: return
        viewModelScope.launch {
            _state.value.let { prev ->
                val intent = withContext(Dispatchers.IO) {
                    val ctx = getApplication<Application>()
                    val dir = File(ctx.cacheDir, "exports").apply { deleteRecursively(); mkdirs() }
                    val files = listOf(
                        File(dir, "mouza_vector.svg").also { SvgExporter.write(r, it) },
                        File(dir, "mouza_vector.dxf").also { DxfExporter.write(r, it) },
                        File(dir, "mouza_vector.pdf").also { PdfExporter.write(r, it, overlayDag = false) },
                        File(dir, "mouza_dag_check.pdf").also { PdfExporter.write(r, it, overlayDag = true) },
                        File(dir, "mouza_plot_measure.pdf").also { PlotExporter.pdf(r, it) },
                        File(dir, "plots.csv").also { PlotExporter.csv(r, it) },
                    )
                    val csv = File(dir, "dag_numbers.csv"); val sum = File(dir, "dag_summary.csv")
                    CsvExporter.write(r, csv, sum)
                    val tdir = File(dir, "training_data")
                    textMask?.let { TrainingDataExporter.write(it, r.dags, tdir, _deleted.value) }
                    val zip = File(dir, "mouza_all.zip")
                    ZipOutputStream(zip.outputStream()).use { z ->
                        (files + csv + sum).forEach { f ->
                            z.putNextEntry(ZipEntry(f.name)); f.inputStream().use { it.copyTo(z) }; z.closeEntry()
                        }
                        tdir.walkTopDown().filter { it.isFile }.forEach { f ->
                            z.putNextEntry(ZipEntry("training_data/" + f.relativeTo(tdir).path))
                            f.inputStream().use { it.copyTo(z) }; z.closeEntry()
                        }
                    }
                    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", zip)
                    Intent(Intent.ACTION_SEND).apply {
                        type = "application/zip"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
                _state.value = prev
                onIntent(Intent.createChooser(intent, "ফাইল শেয়ার করুন"))
            }
        }
    }

    /** নির্দিষ্ট একটি ফরম্যাট তৈরি করে শেয়ার মেনু খোলে। */
    fun exportSingle(kind: com.mouza.vectorizer.ui.ExportKind, onIntent: (Intent) -> Unit) {
        if (kind == com.mouza.vectorizer.ui.ExportKind.ALL_ZIP) {
            exportAll(onIntent)
            return
        }
        val r = current() ?: return
        val base = _docName.value.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "mouza" }
        viewModelScope.launch {
            val intent = withContext(Dispatchers.IO) {
                val ctx = getApplication<Application>()
                val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
                val (file, mime) = when (kind) {
                    com.mouza.vectorizer.ui.ExportKind.DXF ->
                        File(dir, "${base}.dxf").also { DxfExporter.write(r, it) } to "application/dxf"
                    com.mouza.vectorizer.ui.ExportKind.PDF_MEASURE ->
                        File(dir, "${base}_plot_measure.pdf").also { PlotExporter.pdf(r, it) } to "application/pdf"
                    com.mouza.vectorizer.ui.ExportKind.PDF_DAG_CHECK ->
                        File(dir, "${base}_dag_check.pdf").also { PdfExporter.write(r, it, overlayDag = true) } to "application/pdf"
                    com.mouza.vectorizer.ui.ExportKind.SVG ->
                        File(dir, "${base}.svg").also { SvgExporter.write(r, it) } to "image/svg+xml"
                    com.mouza.vectorizer.ui.ExportKind.CSV_PLOTS ->
                        File(dir, "${base}_plots.csv").also { PlotExporter.csv(r, it) } to "text/csv"
                    com.mouza.vectorizer.ui.ExportKind.CSV_DAGS -> {
                        val list = File(dir, "${base}_dag_numbers.csv")
                        val sum = File(dir, "${base}_dag_summary.csv")
                        CsvExporter.write(r, list, sum)
                        list to "text/csv"
                    }
                    com.mouza.vectorizer.ui.ExportKind.ALL_ZIP -> error("unreachable")
                }
                val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)
                Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            onIntent(Intent.createChooser(intent, "ফাইল শেয়ার করুন"))
        }
    }

    override fun onCleared() { textMask?.release(); gray?.release(); closeHrDecoder() }
}
