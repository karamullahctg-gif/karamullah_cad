package com.mouza.vectorizer

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mouza.vectorizer.core.CornerEditor
import com.mouza.vectorizer.core.DagIssue
import com.mouza.vectorizer.core.DagNumber
import com.mouza.vectorizer.core.DagStatus
import com.mouza.vectorizer.core.MapResult
import com.mouza.vectorizer.core.MapScale
import com.mouza.vectorizer.core.MouzaPipeline
import com.mouza.vectorizer.core.PipelineConfig
import com.mouza.vectorizer.core.Plot
import com.mouza.vectorizer.core.PlotFill
import com.mouza.vectorizer.core.PlotKind
import com.mouza.vectorizer.core.PlotMeasure
import com.mouza.vectorizer.core.PlotOps
import com.mouza.vectorizer.core.PlotTopology
import com.mouza.vectorizer.core.Polyline
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.ocr.DagValidator
import com.mouza.vectorizer.ocr.DigitRecognizer
import com.mouza.vectorizer.ocr.ModelMeta
import com.mouza.vectorizer.training.DatasetImporter
import com.mouza.vectorizer.training.HardNegativeMiner
import com.mouza.vectorizer.training.ModelEvaluator
import com.mouza.vectorizer.training.SyntheticGenerator
import com.mouza.vectorizer.training.TrainingStore
import com.mouza.vectorizer.ui.ExportKind
import com.mouza.vectorizer.ui.PreviewRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.opencv.core.Mat
import java.io.File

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

    // ---------- মডেল ও প্রশিক্ষণ ডেটা (ব্যাকগ্রাউন্ড IO-তে লোড যাতে টুল ওপেন ফাস্ট থাকে) ----------
    private val prefs = app.getSharedPreferences("model", android.content.Context.MODE_PRIVATE)
    val store = TrainingStore(app)
    var meta: ModelMeta by mutableStateOf(ModelMeta.LEGACY); private set

    private val _threshold = MutableStateFlow(prefs.getFloat("threshold", ModelMeta.LEGACY.confirmThreshold))
    val threshold: StateFlow<Float> = _threshold
    private val _maxDag = MutableStateFlow(prefs.getInt("max_dag", 0))
    val maxDag: StateFlow<Int> = _maxDag
    private val _deleted = MutableStateFlow<List<DagNumber>>(emptyList())
    val deleted: StateFlow<List<DagNumber>> = _deleted
    private var negatives: HardNegativeMiner.Result? = null

    private val _storeCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val storeCounts: StateFlow<Map<String, Int>> = _storeCounts
    val plotStore = com.mouza.vectorizer.training.PlotTrainingStore(app)
    val hatchStore = com.mouza.vectorizer.training.PlotHatchStore(app)
    var hasPlotKindModel: Boolean by mutableStateOf(false); private set
    var hasPondHatchModel: Boolean by mutableStateOf(false); private set
    private val _plotStoreCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val plotStoreCounts: StateFlow<Map<String, Int>> = _plotStoreCounts
    private val _hatchStoreCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val hatchStoreCounts: StateFlow<Map<String, Int>> = _hatchStoreCounts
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
    private val _savedProjects = MutableStateFlow<List<com.mouza.vectorizer.data.SavedProjectSummary>>(emptyList())
    val savedProjects: StateFlow<List<com.mouza.vectorizer.data.SavedProjectSummary>> = _savedProjects

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val s = MainViewModelIoHelper.loadStartupSnapshot(app, projectStore, store, plotStore, hatchStore)
            withContext(Dispatchers.Main.immediate) {
                _savedProjects.value = s.savedProjects; meta = s.meta
                if (!prefs.contains("threshold")) _threshold.value = s.meta.confirmThreshold
                hasPlotKindModel = s.hasPlotKindModel; hasPondHatchModel = s.hasPondHatchModel
                _storeCounts.value = s.storeCounts; _plotStoreCounts.value = s.plotStoreCounts; _hatchStoreCounts.value = s.hatchStoreCounts
            }
        }
    }

    // এডিট ও ট্যাব বদলের পরেও ম্যাপের জুম, প্যান ও মোড অক্ষত রাখতে ViewModel-এ সংরক্ষণ
    var mapZoom: Float = 1f
    var mapPanX: Float = 0f
    var mapPanY: Float = 0f
    var mapModeName: String = "OPEN"

    fun resetMapViewport() { mapZoom = 1f; mapPanX = 0f; mapPanY = 0f }

    private val hrDecoderLock = Any()
    private var hrDecoder: android.graphics.BitmapRegionDecoder? = null
    private var hrDecoderW: Int = 0
    private var hrDecoderH: Int = 0
    private fun closeHrDecoder() = synchronized(hrDecoderLock) {
        runCatching { hrDecoder?.recycle() }; hrDecoder = null; hrDecoderW = 0; hrDecoderH = 0
    }
    private fun openHrDecoder(path: String?) {
        closeHrDecoder()
        val dec = MainViewModelIoHelper.openDecoder(path) ?: return
        synchronized(hrDecoderLock) { hrDecoder = dec; hrDecoderW = dec.width; hrDecoderH = dec.height }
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
            val id = projectStore.save(existing, name, baseOnly ?: r, scan, MainViewModelIoHelper.buildHrWriter(grayRef), customSnapshot)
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
            mapModeName = "EDIT"; snapIndex = null; _preview.value = null
            plotUndo.clear(); plotRedo.clear(); perPlotHistory.clear(); _canUndoPlots.value = false; _canRedoPlots.value = false
            _state.value = UiState.Done(loaded.result, _preview.value ?: emptyPreview)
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

    private fun resolveDisplayName(uri: Uri): String =
        MainViewModelIoHelper.resolveDisplayName(getApplication(), uri)

    fun cancelProcess() {
        processJob?.cancel()
        processJob = null
        _state.value = if (baseResult != null) {
            UiState.Done(current() ?: baseResult!!, _preview.value ?: emptyPreview)
        } else {
            UiState.Idle
        }
    }

    /** খোলা নকশা নিরাপদে সেভ করে বন্ধ করে শুরুর স্ক্রিনে (HomeScreen) ফেরা এবং নেটিভ মেমোরি মুক্ত করা */
    fun closeMap() {
        val r = current(); val base = bForSave(); val id = currentProjectId; val name = _docName.value
        val scan = _scanPreview.value; val custom = _customLines.value; val g = gray; val t = textMask
        processJob?.cancel(); processJob = null; saveJob?.cancel()
        _selected.value = null; _needsScaleConfirmation.value = false; _state.value = UiState.Idle
        baseResult = null; gray = null; textMask = null; _scanPreview.value = null; _preview.value = null
        _dags.value = emptyList(); _plots.value = emptyList(); _lines.value = emptyList(); _customLines.value = emptyList()
        plotUndo.clear(); plotRedo.clear(); perPlotHistory.clear(); _canUndoPlots.value = false; _canRedoPlots.value = false
        snapIndex = null; currentProjectId = null; resetMapViewport(); mapModeName = "EDIT"; closeHrDecoder()
        viewModelScope.launch(Dispatchers.IO) {
            if (r != null) runCatching {
                projectStore.save(id, name, base ?: r, scan, MainViewModelIoHelper.buildHrWriter(g), custom)
                _savedProjects.value = projectStore.list()
            }
            g?.release(); t?.release()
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
                plotUndo.clear(); plotRedo.clear(); perPlotHistory.clear(); _canUndoPlots.value = false; _canRedoPlots.value = false
                currentProjectId = null; resetMapViewport(); mapModeName = "EDIT"
                _needsScaleConfirmation.value = true
                _state.value = UiState.Done(out.result, emptyPreview)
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
        val res = MainViewModelPlotOpsHelper.computeUpdateDag(_dags.value, _plots.value, id, input)
        _dags.value = res.dags
        res.updatedPlots?.let { setPlots(it) }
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
        val res = MainViewModelPlotOpsHelper.computeUpdatePlotDag(_dags.value, _plots.value, plotId, input)
        _dags.value = res.dags
        res.updatedPlots?.let { setPlots(it) }
        scheduleProjectSave(immediate = true)
    }

    // ---------- দাগ ফিল / ভাগ / জোড়া ----------
    private val _toast = MutableStateFlow<String?>(null)
    /** নকশা ট্যাবে দেখানোর ছোট বার্তা */
    val toast: StateFlow<String?> = _toast
    fun clearToast() { _toast.value = null }
    fun showToast(m: String) { _toast.value = m }

    private val emptyPreview: Bitmap by lazy { Bitmap.createBitmap(1, 1, Bitmap.Config.RGB_565) }
    private val _preview = MutableStateFlow<Bitmap?>(null)
    val preview: StateFlow<Bitmap?> = _preview
    private fun refreshPreview() { /* লাইভ ভেক্টর ক্যানভাসে ২৪০০px বিটম্যাপের প্রয়োজন নেই — প্রতি এডিটে RAM/CPU বাঁচানো হয়েছে */ }

    private data class MapSnapshot(val plots: List<Plot>, val lines: List<Polyline>, val customLines: List<Polyline>)

    /** নকশা-স্তরের আনডু/রিডু (দাগ ফিল, ভাগ, জোড়া, মুক্ত রেখা, রেখা মোছা, কোণা এডিট, সংরক্ষণ) */
    private val plotUndo = ArrayDeque<MapSnapshot>()
    private val plotRedo = ArrayDeque<MapSnapshot>()
    private val _canUndoPlots = MutableStateFlow(false)
    val canUndoPlots: StateFlow<Boolean> = _canUndoPlots
    private val _canRedoPlots = MutableStateFlow(false)
    val canRedoPlots: StateFlow<Boolean> = _canRedoPlots

    private val perPlotHistory = com.mouza.vectorizer.core.PerPlotHistory()
    val perPlotHistoryVersion: StateFlow<Int> = perPlotHistory.version
    private fun pushSnapshot() {
        plotUndo.addLast(MapSnapshot(_plots.value, _lines.value, _customLines.value))
        while (plotUndo.size > 30) plotUndo.removeFirst()
        plotRedo.clear(); _canUndoPlots.value = true; _canRedoPlots.value = false
    }
    private fun setPlots(list: List<Plot>) {
        val before = _plots.value
        pushSnapshot(); perPlotHistory.recordTransition(before, list)
        _plots.value = list; snapIndex = null; refreshPreview(); scheduleProjectSave()
    }
    fun canUndoPlot(plotId: Int): Boolean = perPlotHistory.canUndo(plotId)
    fun canRedoPlot(plotId: Int): Boolean = perPlotHistory.canRedo(plotId)
    fun undoSinglePlot(plotId: Int): Boolean = applyPerPlotHistory(perPlotHistory.undo(plotId, _plots.value))
    fun redoSinglePlot(plotId: Int): Boolean = applyPerPlotHistory(perPlotHistory.redo(plotId, _plots.value))
    private fun applyPerPlotHistory(res: com.mouza.vectorizer.core.PerPlotHistory.Result): Boolean = when (res) {
        is com.mouza.vectorizer.core.PerPlotHistory.Result.Conflict -> { _toast.value = res.reasonBn; false }
        is com.mouza.vectorizer.core.PerPlotHistory.Result.Ok -> {
            pushSnapshot(); _plots.value = res.plots; snapIndex = null; refreshPreview(); scheduleProjectSave()
            _toast.value = res.message; true
        }
    }
    fun undoPlots() {
        val prev = plotUndo.removeLastOrNull() ?: return
        plotRedo.addLast(MapSnapshot(_plots.value, _lines.value, _customLines.value))
        _plots.value = prev.plots; _lines.value = prev.lines; _customLines.value = prev.customLines; snapIndex = null
        _canUndoPlots.value = plotUndo.isNotEmpty(); _canRedoPlots.value = plotRedo.isNotEmpty()
        _toast.value = "আগের অবস্থায় ফেরানো হলো"; refreshPreview(); scheduleProjectSave()
    }
    fun redoPlots() {
        val next = plotRedo.removeLastOrNull() ?: return
        plotUndo.addLast(MapSnapshot(_plots.value, _lines.value, _customLines.value))
        _plots.value = next.plots; _lines.value = next.lines; _customLines.value = next.customLines; snapIndex = null
        _canUndoPlots.value = plotUndo.isNotEmpty(); _canRedoPlots.value = plotRedo.isNotEmpty()
        _toast.value = "পরের অবস্থায় নেওয়া হলো"; refreshPreview(); scheduleProjectSave()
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

    /** ৩-বিন্দু Quadratic Bézier বক্র রেখা সংরক্ষণ (আনডু-যোগ্য; DXF/SVG/PDF-এ পলিলাইন হিসেবে যায়) */
    fun addFreeCurve(xy: FloatArray): Boolean {
        if (xy.size < 6) return false
        pushSnapshot()
        _customLines.value = _customLines.value + Polyline(xy, closed = false)
        snapIndex = null; refreshPreview(); scheduleProjectSave()
        _toast.value = "নতুন বক্র রেখা যোগ হয়েছে (মোট ${BanglaDigits.toBn(_customLines.value.size.toString())}টি)"
        return true
    }

    /** যেকোনো মুক্ত রেখা, মূল রেখা বা দুই প্লটের মাঝের সাধারণ বাহু এক ট্যাপে মুছে ফেলা (আনডু-যোগ্য) */
    fun deleteLineAt(x: Float, y: Float, hitTolPx: Float): Boolean {
        val tol = hitTolPx.coerceAtLeast(4f)
        val cList = _customLines.value
        val bestC = MainViewModelPlotOpsHelper.findLineHit(cList, x, y, tol)
        if (bestC >= 0) {
            pushSnapshot()
            _customLines.value = cList.filterIndexed { idx, _ -> idx != bestC }
            snapIndex = null; refreshPreview(); scheduleProjectSave()
            _toast.value = "মুক্ত রেখা মুছে ফেলা হয়েছে"
            return true
        }
        val rList = _lines.value
        val bestR = MainViewModelPlotOpsHelper.findLineHit(rList, x, y, tol)
        if (bestR >= 0) {
            pushSnapshot()
            _lines.value = rList.filterIndexed { idx, _ -> idx != bestR }
            snapIndex = null; refreshPreview(); scheduleProjectSave()
            _toast.value = "রেখা মুছে ফেলা হয়েছে"
            return true
        }
        return deleteEdgeAt(x, y, tol)
    }

    /** মূল ক্যানভাস থেকে লাইভ কোণা এডিট এক আনডু ধাপে সংরক্ষণ */
    fun commitLivePlots(updated: List<Plot>, toastMsg: String? = null) {
        setPlots(updated)
        if (toastMsg != null) _toast.value = toastMsg
    }

    /** পাশাপাশি প্লটের ডাবল বাহু মিলিয়ে একক সীমানা ও স্বয়ংক্রিয় T-জংশন তৈরি (আনডু-যোগ্য) */
    fun weldSharedBorders() = viewModelScope.launch {
        val snap = _plots.value
        val res = withContext(Dispatchers.Default) { MainViewModelPlotOpsHelper.computeWeldSharedBorders(snap) }
        if (res.updated != null && _plots.value === snap) setPlots(res.updated); _toast.value = res.message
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
        val res = MainViewModelPlotOpsHelper.computeStraightenPlots(_plots.value, ids, ftPerPx())
        if (res.updated != null) setPlots(res.updated)
        if (res.message.isNotEmpty()) _toast.value = res.message
        return res.metaA to res.metaB
    }

    /** একাধিক প্লটের ধরন একসাথে বদলানো + ট্রেনিং ডেটায় সংরক্ষণ */
    fun setPlotsKind(ids: Set<Int>, kind: PlotKind) {
        val before = _plots.value
        val res = MainViewModelPlotOpsHelper.computeSetPlotsKind(before, ids, kind)
        if (res.updated != null) {
            setPlots(res.updated)
            val saved = MainViewModelPlotTrainHelper.saveManualLabel(plotStore, before, ids, kind, gray, textMask)
            val savedH = MainViewModelPlotTrainHelper.saveManualHatchForPlots(hatchStore, before, ids, kind, gray)
            if (saved > 0) _plotStoreCounts.value = plotStore.counts()
            if (savedH > 0) _hatchStoreCounts.value = hatchStore.counts()
            val extra = if (saved > 0 || savedH > 0) " (ডেটায় $saved প্লট/$savedH হ্যাচ)" else ""
            _toast.value = res.message + extra
        } else if (res.message.isNotEmpty()) {
            _toast.value = res.message
        }
    }

    /** একাধিক নির্বাচিত পাশাপাশি প্লট একসাথে জোড়া লাগানো (এক আনডু ধাপে) */
    fun mergeSelectedPlots(ids: Set<Int>): Pair<String, Int?> {
        val res = MainViewModelPlotOpsHelper.computeMergeSelectedPlots(_plots.value, ids, ftPerPx())
        if (res.updated != null) setPlots(res.updated)
        if (res.message.isNotEmpty()) _toast.value = res.message
        return res.message to res.mergedId
    }

    private fun nextPlotId() = maxOf(_plots.value.maxOfOrNull { it.id } ?: -1, baseResult?.plots?.maxOfOrNull { it.id } ?: -1) + 1

    /** নকশার কোনো প্লটের ভেতরে (x,y) থাকলে সেই প্লট (সবচেয়ে ছোটটি) */
    fun plotAt(x: Float, y: Float): Plot? = MainViewModelPlotOpsHelper.plotAt(_plots.value, x, y)

    /** দাগ ফিল: ট্যাপের জায়গায় বাদ পড়া প্লট তৈরি করে এডিটরে খোলা */
    fun fillAt(x: Float, y: Float) {
        val b = baseResult ?: return
        plotAt(x, y)?.let { _toast.value = "এখানে আগেই প্লট আছে: " + MainViewModelPlotOpsHelper.plotLabel(it); _selected.value = it.id; return }
        viewModelScope.launch {
            _toast.value = "প্লট খোঁজা হচ্ছে…"
            val r = withContext(Dispatchers.Default) { PlotFill.fill(b.lines, _plots.value, b.width, b.height, x, y) }
            when (r) {
                is PlotFill.Result.Fail -> _toast.value = r.reasonBn
                is PlotFill.Result.Ok -> {
                    val dag = PlotOps.dagsInside(r.pts, _dags.value)
                    val p = Plot(nextPlotId(), r.pts, dag, MainViewModelPlotOpsHelper.kindOf(r.pts, dag), edited = true)
                    setPlots(_plots.value + p)
                    val dec = MainViewModelPlotOpsHelper.formatDec(PlotMeasure.measure(p, ftPerPx()).decimal)
                    _toast.value = "নতুন প্লট: ${MainViewModelPlotOpsHelper.plotLabel(p)} · $dec শতাংশ" +
                        if (r.gap > 0) " (ভাঙা রেখা জোড়া লাগিয়ে)" else ""
                    _selected.value = p.id
                }
            }
        }
    }

    /** ২-বিন্দু ভাগ। ফেরত: (বার্তা, প্রথম অংশের id বা null) */
    fun splitPlot(plot: Plot, a: PlotOps.EdgePoint, b: PlotOps.EdgePoint): Pair<String, Int?> {
        val res = MainViewModelPlotOpsHelper.computeSplitPlot(_plots.value, _dags.value, plot, a, b, nextPlotId(), ftPerPx())
        if (res.updated != null) setPlots(res.updated)
        return res.message to res.mergedId
    }

    /** যে প্লটগুলো এই প্লটকে ছোঁয় (জোড়া লাগানোর তালিকার জন্য) */
    fun touchingPlots(p: Plot): List<Plot> = MainViewModelPlotOpsHelper.touchingPlots(_plots.value, p)

    /** দুই প্লট জোড়া: a-এর id থাকে, দাগ নম্বর মিলিয়ে "/" দিয়ে। ফেরত: (বার্তা, নতুন id বা null) */
    fun mergePlots(a: Plot, bId: Int): Pair<String, Int?> {
        val res = MainViewModelPlotOpsHelper.computeMergePlots(_plots.value, a, bId, ftPerPx())
        if (res.updated != null) setPlots(res.updated)
        return res.message to res.mergedId
    }

    /** নকশা ট্যাবে দুই ট্যাপে জোড়া */
    fun mergeAt(firstId: Int, x: Float, y: Float): Boolean {
        val a = _plots.value.firstOrNull { it.id == firstId } ?: return false
        val b = plotAt(x, y) ?: run { _toast.value = "দ্বিতীয় ট্যাপে কোনো প্লট নেই"; return false }
        if (b.id == a.id) { _toast.value = "একই প্লট; পাশের প্লটে ট্যাপ করুন"; return false }
        _toast.value = mergePlots(a, b.id).first
        return true
    }

    /** মূল ম্যাপে এক পয়েন্ট থেকে আরেক পয়েন্টে নতুন বাহু এঁকে প্লট ভাগ করা। */
    fun drawEdge(ax: Float, ay: Float, bx: Float, by: Float, snapTolPx: Float): Boolean {
        val res = MainViewModelPlotOpsHelper.computeDrawEdge(
            _plots.value, _dags.value, ax, ay, bx, by, snapTolPx, nextPlotId(), ftPerPx(),
        )
        if (res.updated != null) setPlots(res.updated)
        _toast.value = res.message
        return res.updated != null
    }

    /** মূল ম্যাপে বাহুর ওপর ট্যাপ করে সেটি মুছে ফেলা বা পাশের প্লট জোড়া লাগানো। */
    fun deleteEdgeAt(x: Float, y: Float, hitTolPx: Float): Boolean {
        val res = MainViewModelPlotOpsHelper.computeDeleteEdgeAt(
            _plots.value, x, y, hitTolPx, snapIndexProvider = { snapIndex() }, ftPerPx = ftPerPx(),
        )
        if (res.updated != null) setPlots(res.updated)
        _toast.value = res.message
        return res.updated != null
    }

    // ---------- কোণা এডিট ----------
    @Volatile private var snapIndex: CornerEditor.SnapIndex? = null

    /** স্ন্যাপের লক্ষ্য: ভেক্টর রেখার সংযোগ/বাঁক/রেখা + বর্তমান সব প্লটের কোণা (প্রথমবার তৈরি, পরে ক্যাশ) */
    fun snapIndex(): CornerEditor.SnapIndex? {
        snapIndex?.let { return it }
        if (baseResult == null) return null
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
            val welded = com.mouza.vectorizer.core.PlotTopology.weld(r.first, vertexTol = 4.5f, edgeTol = 4.5f, markEdited = false)
            list = welded.plots
            changed = maxOf(r.second, welded.changedPlots)
        }
        setPlots(list)
        val auto = baseResult?.plots?.firstOrNull { it.id == p.id }
        if (auto != null && before != null && !auto.pts.contentEquals(p.pts)) saveCornerLabel(auto, p)
        return changed
    }
    private fun saveCornerLabel(auto: Plot, fixed: Plot) {
        val g = gray ?: return
        if (MainViewModelIoHelper.saveCornerLabel(g, store, auto, fixed)) _storeCounts.value = store.counts()
    }

    /** এডিটরের পেছনে দেখানোর জন্য নকশার আসল ছবির অংশ (কাজের পিক্সেলে rect)। */
    fun mapCrop(x0: Float, y0: Float, x1: Float, y1: Float, maxSide: Int = 1600): Pair<Bitmap, IntArray>? {
        val g = gray
        if (g != null && !g.empty()) return MainViewModelIoHelper.cropFromGrayMat(g, x0, y0, x1, y1, maxSide)
        val res = current() ?: return null
        return synchronized(hrDecoderLock) {
            val dec = hrDecoder ?: return@synchronized null
            MainViewModelIoHelper.cropFromDecoder(
                dec, hrDecoderW, hrDecoderH, res.width.coerceAtLeast(1), res.height.coerceAtLeast(1), x0, y0, x1, y1, maxSide,
            )
        }
    }

    fun resetPlot(id: Int): Plot? = baseResult?.plots?.firstOrNull { it.id == id }?.also { orig ->
        setPlots(_plots.value.map { if (it.id == id) orig else it })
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

    private var previousCalibration: Double? = null
    fun workWidth(): Int = baseResult?.width ?: 0
    fun canRestoreScale(): Boolean = previousCalibration != null
    fun nearestCorner(x: Float, y: Float, r: Float): Pair<Float, Float>? = MainViewModelPlotOpsHelper.nearestCorner(_plots.value, x, y, r)
    fun calibrateByPoints(distPx: Double, actualFt: Double) {
        val s = _scale.value; if (distPx <= 0 || actualFt <= 0 || ftPerPx() <= 0) return
        previousCalibration = s.calibration
        _scale.value = s.copy(calibration = s.calibration * actualFt / (distPx * ftPerPx())); scheduleProjectSave()
    }
    fun restoreScale() {
        val c = previousCalibration ?: return
        _scale.value = _scale.value.copy(calibration = c); previousCalibration = null; scheduleProjectSave()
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

    /** এই নকশা থেকে যাচাই/মুছে ফেলা অঙ্ক ও কঠিন নেগেটিভ প্রশিক্ষণ ডেটায় যোগ। */
    fun saveTrainingFromMap(includeAuto: Boolean) {
        val text = textMask ?: return
        val tag = System.currentTimeMillis().toString(36)
        work("এই নকশার ডেটা সংরক্ষণ হচ্ছে…") { MainViewModelIoHelper.saveTrainingFromMap(text, _dags.value, _deleted.value, negatives, store, includeAuto, tag) }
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
                MainViewModelIoHelper.buildShareTrainingIntent(getApplication(), store, _report.value)
            }
            _busy.value = null
            onIntent(Intent.createChooser(intent, "প্রশিক্ষণ ডেটা শেয়ার"))
        }
    }

    // ---------- প্লটের ধরন ও পুকুর পাড়ের হ্যাচ অফলাইন TFLite ট্রেনিং ----------
    private fun workPlot(msg: String, block: suspend () -> String) = viewModelScope.launch {
        _busy.value = msg
        val res = withContext(Dispatchers.Default) { block() }
        _plotStoreCounts.value = plotStore.counts()
        _hatchStoreCounts.value = hatchStore.counts()
        _busy.value = null; _lastMsg.value = res
    }
    fun reclassifyAllPlots() {
        val currentPlots = _plots.value; if (currentPlots.isEmpty()) return
        viewModelScope.launch {
            _busy.value = "পুকুর, বাড়ি ও রাস্তা শনাক্ত হচ্ছে…"
            val (updated, msg) = withContext(Dispatchers.Default) { MainViewModelPlotTrainHelper.reclassifyPlots(getApplication(), currentPlots, gray, textMask) }
            setPlots(updated); _busy.value = null; _lastMsg.value = msg; _toast.value = msg
        }
    }
    fun savePlotTrainingFromMap(includeAuto: Boolean) = workPlot("প্লট প্যাচ সংরক্ষণ হচ্ছে…") { MainViewModelPlotTrainHelper.saveAllPlotsToTraining(getApplication(), plotStore, _plots.value, gray, textMask, includeAuto) }
    fun clearPlotTraining(prefix: String?) = workPlot("প্লট ডেটা মুছে ফেলা হচ্ছে…") { plotStore.clear(prefix); "প্লট ট্রেনিং ডেটা মুছে ফেলা হয়েছে" }
    fun sharePlotTrainingData(onIntent: (Intent) -> Unit) = viewModelScope.launch {
        _busy.value = "প্লট ডেটা ZIP তৈরি হচ্ছে…"
        val intent = withContext(Dispatchers.IO) { MainViewModelPlotTrainHelper.buildSharePlotTrainingIntent(getApplication(), plotStore) }
        _busy.value = null; onIntent(Intent.createChooser(intent, "প্লট ট্রেনিং ডেটা শেয়ার"))
    }
    fun saveHatchTrainingFromMap(includeAuto: Boolean) = workPlot("হ্যাচ স্ট্রিপ (64×32) সংরক্ষণ হচ্ছে…") { MainViewModelPlotTrainHelper.saveHatchStripsFromMap(hatchStore, _plots.value, gray, includeAuto) }
    fun clearHatchTraining(prefix: String?) = workPlot("হ্যাচ ডেটা মুছে ফেলা হচ্ছে…") { hatchStore.clear(prefix); "হ্যাচ ট্রেনিং ডেটা মুছে ফেলা হয়েছে" }
    fun shareHatchTrainingData(onIntent: (Intent) -> Unit) = viewModelScope.launch {
        _busy.value = "হ্যাচ ডেটা ZIP তৈরি হচ্ছে…"
        val intent = withContext(Dispatchers.IO) { MainViewModelPlotTrainHelper.buildShareHatchTrainingIntent(getApplication(), hatchStore) }
        _busy.value = null; onIntent(Intent.createChooser(intent, "হ্যাচ ট্রেনিং ডেটা শেয়ার"))
    }
    fun thumbnail(d: DagNumber): Bitmap? = gray?.let { MainViewModelIoHelper.createThumbnail(it, d) }
    private fun bForSave(): MapResult? = baseResult?.with(dags = _dags.value, plots = _plots.value, scale = _scale.value, lines = _lines.value)
    private fun current(): MapResult? = baseResult?.with(dags = _dags.value, plots = _plots.value, scale = _scale.value, lines = _lines.value + _customLines.value)
    fun exportAll(onIntent: (Intent) -> Unit) {
        val r = current() ?: return
        viewModelScope.launch {
            val prev = _state.value
            val intent = withContext(Dispatchers.IO) { MainViewModelIoHelper.buildExportAllIntent(getApplication(), r, textMask, _deleted.value) }
            _state.value = prev; onIntent(Intent.createChooser(intent, "ফাইল শেয়ার করুন"))
        }
    }

    /** নির্দিষ্ট একটি ফরম্যাট তৈরি করে শেয়ার মেনু খোলে। */
    fun exportSingle(kind: ExportKind, onIntent: (Intent) -> Unit) {
        if (kind == ExportKind.ALL_ZIP) { exportAll(onIntent); return }
        val r = current() ?: return
        viewModelScope.launch {
            val intent = withContext(Dispatchers.IO) { MainViewModelIoHelper.buildExportSingleIntent(getApplication(), _docName.value, r, kind) }
            onIntent(Intent.createChooser(intent, "ফাইল শেয়ার করুন"))
        }
    }

    override fun onCleared() { textMask?.release(); gray?.release(); closeHrDecoder() }
}
