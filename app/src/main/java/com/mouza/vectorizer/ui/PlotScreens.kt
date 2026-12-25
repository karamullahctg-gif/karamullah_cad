package com.mouza.vectorizer.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.mouza.vectorizer.core.CornerEditor
import com.mouza.vectorizer.core.PlotOps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mouza.vectorizer.MainViewModel
import com.mouza.vectorizer.ui.theme.CadColors
import com.mouza.vectorizer.core.MapScale
import com.mouza.vectorizer.core.Plot
import com.mouza.vectorizer.core.PlotKind
import com.mouza.vectorizer.core.PlotMeasure
import com.mouza.vectorizer.ocr.BanglaDigits
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.hypot

private fun f(v: Double, d: Int) = BanglaDigits.toBn(String.format(Locale.US, "%.${d}f", v))
/** "১২.৫" বা "12.5" → 12.5; ফাঁকা হলে null */
private fun parseLen(s: String): Double? {
    val bn = "০১২৩৪৫৬৭৮৯"
    val t = buildString { for (c in s.trim()) { val i = bn.indexOf(c); append(if (i >= 0) ('0' + i) else c) } }
    return t.toDoubleOrNull()?.takeIf { it > 0 }
}

// ===================================================================
// প্লট তালিকা + স্কেল
// ===================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlotListScreen(vm: MainViewModel) {
    val plots by vm.plots.collectAsState()
    val scale by vm.scale.collectAsState()
    var query by remember { mutableStateOf("") }
    var showStrips by remember { mutableStateOf(false) }
    val fpp = vm.ftPerPx()
    val list = remember(plots, query, showStrips, scale) {
        val q = BanglaDigits.toEn(query)
        plots.filter { (showStrips || it.kind.isPrimaryLand) && (q.isEmpty() || it.dag.split("/").any { d -> d == q }) }
            .sortedWith(compareBy({ it.dag.isEmpty() }, { it.dag.substringBefore("/").toIntOrNull() ?: Int.MAX_VALUE }))
    }
    val total = remember(list, scale) { list.sumOf { PlotMeasure.measure(it, fpp).decimal } }

    Column(Modifier.fillMaxSize()) {
        ScaleBar(vm, scale)
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(query, { query = it }, label = { Text("দাগ নম্বর খুঁজুন") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            FilterChip(showStrips, { showStrips = !showStrips }, label = { Text("পাড়/রাস্তা") })
        }
        Text("${BanglaDigits.toBn(list.size.toString())}টি প্লট · মোট ${f(total, 2)} শতাংশ",
            Modifier.padding(8.dp), style = MaterialTheme.typography.labelLarge)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(8.dp)) {
            items(list, key = { it.id }) { p ->
                val m = remember(p, scale) { PlotMeasure.measure(p, fpp) }
                val kindColor = CadCanvasSettings.plotKindColor(p.kind)
                Card(Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable { vm.openPlot(p.id) }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(if (p.dag.isNotEmpty()) "দাগ ${BanglaDigits.toBn(p.dag)}" else "দাগ নম্বর নেই (প্লট ${BanglaDigits.toBn(p.id.toString())})",
                                fontWeight = FontWeight.Bold)
                            Text("${f(m.decimal, 2)} শতাংশ · ${f(m.areaSqFt, 0)} বর্গফুট · ${BanglaDigits.toBn(p.n.toString())} বাহু",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        if (p.kind != PlotKind.PLOT && kindColor != null) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = kindColor.copy(alpha = 0.18f),
                            ) {
                                Text(
                                    p.kind.shortBn,
                                    color = kindColor,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                        if (p.edited) AssistChip(onClick = { vm.openPlot(p.id) }, label = { Text("সংশোধিত") })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScaleBar(vm: MainViewModel, scale: MapScale) {
    var open by remember { mutableStateOf(false) }
    val name = MapScale.PRESETS.firstOrNull { it.second == scale.feetPerMapInch }?.first
        ?: "১ ইঞ্চি = ${f(scale.feetPerMapInch, 1)} ফুট"
    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ExposedDropdownMenuBox(open, { open = it }, Modifier.weight(1f)) {
            OutlinedTextField(name, {}, readOnly = true, label = { Text("নকশার স্কেল") },
                modifier = Modifier.menuAnchor().fillMaxWidth())
            ExposedDropdownMenu(open, { open = false }) {
                MapScale.PRESETS.forEach { (n, v) -> DropdownMenuItem(text = { Text(n) }, onClick = { vm.setScale(v); open = false }) }
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text("ক্যালিব্রেশন ×${f(scale.calibration, 4)}", style = MaterialTheme.typography.labelMedium)
            if (scale.calibration != 1.0) TextButton(onClick = { vm.resetCalibration() }) { Text("রিসেট") }
        }
    }
}
// ===================================================================
// প্লট এডিটর (কোণা এডিটসহ)
// ===================================================================

/** আনডু-র জন্য এক অবস্থা */
private class EditSnap(val pts: FloatArray, val origins: List<FloatArray?>, val sides: Map<Int, String>, val diags: Map<Int, String>)

@Composable
fun PlotEditorScreen(
    vm: MainViewModel,
    original: Plot,
    currentIndex: Int = 0,
    totalCount: Int = 1,
    onSaveNext: (() -> Unit)? = null,
    onClose: () -> Unit,
) {
    val scale by vm.scale.collectAsState()
    val allPlots by vm.plots.collectAsState()
    var plot by remember(original.id) { mutableStateOf(original) }
    /** প্রতিটি কোণার এডিটর খোলার সময়কার অবস্থান (নতুন যোগ করা কোণা হলে null); পাশের প্লট সরাতে লাগে */
    var origins by remember(original.id) {
        mutableStateOf(List<FloatArray?>(original.n) { floatArrayOf(original.pts[2 * it], original.pts[2 * it + 1]) })
    }
    var selV by remember(original.id) { mutableIntStateOf(-1) }
    val sideText = remember(original.id) { mutableStateMapOf<Int, String>() }
    val diagText = remember(original.id) { mutableStateMapOf<Int, String>() }
    var dagText by remember(original.id) { mutableStateOf(BanglaDigits.toBn(original.dag)) }
    val history = remember(original.id) { mutableStateListOf<EditSnap>() }
    var snapOn by remember { mutableStateOf(true) }
    var neighborsOn by remember { mutableStateOf(true) }
    var showMap by remember { mutableStateOf(true) }
    var msg by remember(original.id) { mutableStateOf("") }
    var splitMode by remember(original.id) { mutableStateOf(false) }
    val splitPts = remember(original.id) { mutableStateListOf<PlotOps.EdgePoint>() }
    var mergeMenu by remember(original.id) { mutableStateOf(false) }

    fun loadTexts(p: Plot) {
        sideText.clear(); diagText.clear()
        p.sideOverrideFt.forEach { (k, v) -> sideText[k] = f(v, 1) }
        p.diagOverrideFt.forEach { (k, v) -> diagText[k] = f(v, 1) }
    }
    LaunchedEffect(original.id) { loadTexts(original) }

    fun pushHistory() {
        history.add(EditSnap(plot.pts.copyOf(), origins.toList(), sideText.toMap(), diagText.toMap()))
        if (history.size > 60) history.removeAt(0)
    }
    fun undo() {
        val h = history.removeLastOrNull() ?: return
        plot = plot.copy(pts = h.pts); origins = h.origins
        sideText.clear(); sideText.putAll(h.sides); diagText.clear(); diagText.putAll(h.diags)
        if (selV >= plot.n) selV = -1
        msg = "আগের অবস্থায় ফেরানো হলো"
    }

    val effective = plot.copy(
        sideOverrideFt = sideText.mapNotNull { (k, v) -> parseLen(v)?.let { k to it } }.toMap().filterKeys { it < plot.n },
        diagOverrideFt = diagText.mapNotNull { (k, v) -> parseLen(v)?.let { k to it } }.toMap()
            .filterKeys { it < PlotMeasure.diagonals(plot.n).size },
        dag = dagText.split("/").map { BanglaDigits.toEn(it) }.filter { it.isNotEmpty() }.joinToString("/"),
    )
    val fpp = vm.ftPerPx()
    val m = remember(effective, scale) { PlotMeasure.measure(effective, fpp) }

    // কোন আসল কোণাগুলো পাশের প্লটের সাথে ভাগ করা (রিং দিয়ে দেখানো হয়)
    val shared = remember(original.id, allPlots) {
        BooleanArray(original.n) { CornerEditor.sharedCorners(allPlots, original.id, original.pts[2 * it], original.pts[2 * it + 1]).isNotEmpty() }
    }
    fun isShared(i: Int): Boolean {
        val o = origins.getOrNull(i) ?: return false
        for (k in 0 until original.n) if (original.pts[2 * k] == o[0] && original.pts[2 * k + 1] == o[1]) return shared[k]
        return false
    }

    /** স্ন্যাপ: radiusPx = কাজের-পিক্সেলে ব্যাসার্ধ */
    fun snapPoint(x: Float, y: Float, radiusPx: Float): Pair<Float, Float> {
        if (!snapOn) return x to y
        val s = vm.snapIndex()?.snap(x, y, radiusPx, excludePlot = plot.id) ?: return x to y
        msg = if (s.kind == CornerEditor.SnapKind.NONE) "স্ন্যাপের কাছে কিছু নেই, যেখানে ছেড়েছেন সেখানেই"
        else "স্ন্যাপ: ${s.kind.bn}"
        return s.x to s.y
    }

    fun insertAt(edge: Int, x: Float, y: Float) {
        pushHistory()
        val sides = CornerEditor.remapSidesInsert(sideText.toMap(), edge)
        plot = plot.copy(pts = CornerEditor.insertOnEdge(plot.pts, edge, x, y))
        origins = CornerEditor.insertAt(origins, edge, null)
        sideText.clear(); sideText.putAll(sides); diagText.clear()
        selV = edge + 1
        msg = "নতুন কোণা ${PlotMeasure.vertexName(edge + 1)} যোগ হলো"
    }
    fun deleteAt(v: Int) {
        if (plot.n <= 3) return
        val ox = plot.pts[2 * v]
        val oy = plot.pts[2 * v + 1]
        pushHistory()
        val sides = CornerEditor.remapSidesDelete(sideText.toMap(), v, plot.n)
        val newPts = CornerEditor.deleteVertex(plot.pts, v)
        plot = plot.copy(pts = newPts)
        origins = CornerEditor.deleteAt(origins, v)
        sideText.clear(); sideText.putAll(sides); diagText.clear()
        var bestI = 0
        var bestD = Float.MAX_VALUE
        for (k in 0 until plot.n) {
            val d = kotlin.math.hypot(plot.pts[2 * k] - ox, plot.pts[2 * k + 1] - oy)
            if (d < bestD) { bestD = d; bestI = k }
        }
        selV = bestI
        msg = "কোণা বাদ · কাছের কোণা ${PlotMeasure.vertexName(bestI)} বাছাই হয়েছে"
    }
    fun nudge(dx: Float, dy: Float) {
        if (selV !in 0 until plot.n) return
        pushHistory()
        val pts = plot.pts.copyOf(); pts[2 * selV] += dx; pts[2 * selV + 1] += dy; plot = plot.copy(pts = pts)
    }

    // নকশার পটভূমি (প্লটের চারপাশসহ), প্রথমবার পটভূমিতে তৈরি
    val bounds = remember(original.id) { paddedBounds(original.pts) }
    val bg by produceState<Pair<androidx.compose.ui.graphics.ImageBitmap, IntArray>?>(null, original.id) {
        value = withContext(Dispatchers.Default) {
            vm.mapCrop(bounds[0], bounds[1], bounds[2], bounds[3])?.let { (b, r) -> b.asImageBitmap() to r }
        }
    }
    val neighbors = remember(original.id, allPlots) {
        allPlots.filter { p -> p.id != original.id && (0 until p.n).any { i ->
            p.pts[2 * i] in bounds[0]..bounds[2] && p.pts[2 * i + 1] in bounds[1]..bounds[3] } }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (effective.dag.isNotEmpty()) "দাগ ${BanglaDigits.toBn(effective.dag)}" else "প্লট ${BanglaDigits.toBn(plot.id.toString())}",
                    style = MaterialTheme.typography.titleLarge)
                if (totalCount > 1) {
                    Text(
                        "প্লট ${BanglaDigits.toBn((currentIndex + 1).toString())} / ${BanglaDigits.toBn(totalCount.toString())}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CadColors.Gold,
                    )
                }
            }
            TextButton(enabled = history.isNotEmpty(), onClick = { undo() }) { Text("আনডু") }
            TextButton(onClick = onClose) { Text("বন্ধ") }
        }

        PolygonCanvas(
            plot = effective, m = m, selV = selV, bounds = bounds, background = if (showMap) bg else null,
            neighbors = neighbors, isShared = ::isShared, splitPts = splitPts,
            onSplitTap = if (!splitMode) null else { x, y, tol ->
                if (splitPts.size >= 2) splitPts.clear()
                splitPts.add(PlotOps.project(plot.pts, x, y, tol))
                msg = if (splitPts.size == 1) "প্রথম বিন্দু বসানো হলো; এবার সীমানার আরেকটি বিন্দুতে ট্যাপ করুন"
                else "দুটি বিন্দু বসানো হলো; \"ভাগ করুন\" চাপুন"
            },
            onSelect = { selV = it },
            onDragStart = { pushHistory() },
            onMove = { i, dx, dy ->
                val pts = plot.pts.copyOf(); pts[2 * i] += dx; pts[2 * i + 1] += dy; plot = plot.copy(pts = pts)
            },
            onDragEnd = { i, radiusPx ->
                val (sx, sy) = snapPoint(plot.pts[2 * i], plot.pts[2 * i + 1], radiusPx)
                val pts = plot.pts.copyOf(); pts[2 * i] = sx; pts[2 * i + 1] = sy; plot = plot.copy(pts = pts)
            },
            onInsert = { edge, x, y, radiusPx ->
                val (sx, sy) = snapPoint(x, y, radiusPx); insertAt(edge, sx, sy)
            },
        )
        if (msg.isNotEmpty()) Text(msg, Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary)

        // ২-বিন্দু ভাগ ও জোড়া
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (!splitMode) {
                OutlinedButton(onClick = { splitMode = true; splitPts.clear(); msg = "সীমানার ওপর প্রথম বিন্দুতে ট্যাপ করুন (কোণার কাছে ট্যাপ করলে কোণাতেই বসবে)" }) {
                    Text("২-বিন্দু ভাগ")
                }
                Box {
                    OutlinedButton(onClick = { mergeMenu = true }) { Text("পাশের প্লটের সাথে জোড়া") }
                    DropdownMenu(mergeMenu, { mergeMenu = false }) {
                        val touching = remember(effective.pts, allPlots) { vm.touchingPlots(effective) }
                        if (touching.isEmpty()) DropdownMenuItem(text = { Text("ছোঁয়া কোনো প্লট নেই") }, onClick = { mergeMenu = false })
                        touching.forEach { q ->
                            val dec = PlotMeasure.measure(q, fpp).decimal
                            DropdownMenuItem(
                                text = { Text((if (q.dag.isNotEmpty()) "দাগ ${BanglaDigits.toBn(q.dag)}" else "প্লট ${BanglaDigits.toBn(q.id.toString())}") + " · ${f(dec, 2)} শতাংশ") },
                                onClick = {
                                    mergeMenu = false
                                    val (t, id) = vm.mergePlots(effective, q.id)
                                    if (id != null) { vm.showToast(t); onClose() } else msg = t
                                })
                        }
                    }
                }
            } else {
                Text("বিন্দু ${BanglaDigits.toBn(splitPts.size.toString())}/২", style = MaterialTheme.typography.labelLarge)
                Button(enabled = splitPts.size == 2, onClick = {
                    val (t, id) = vm.splitPlot(effective, splitPts[0], splitPts[1])
                    if (id != null) { vm.showToast(t); onClose() } else { msg = t; splitPts.clear() }
                }) { Text("ভাগ করুন") }
                OutlinedButton(onClick = { splitMode = false; splitPts.clear(); msg = "" }) { Text("বাতিল") }
            }
        }

        // টগল
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(snapOn, { snapOn = !snapOn }, label = { Text("রেখায় স্ন্যাপ") })
            FilterChip(neighborsOn, { neighborsOn = !neighborsOn }, label = { Text("পাশের প্লটও") })
            FilterChip(showMap, { showMap = !showMap }, label = { Text("নকশা") })
        }
        // কোণা যোগ/বাদ/সোজা করা
        if (selV < 0) {
            Text(
                "কোণা যোগ বা বাদ দিতে ওপরের যে কোনো কোণায় (ক, খ…) ট্যাপ করুন",
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelMedium,
                color = CadColors.Gold,
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedButton(
                enabled = selV >= 0,
                onClick = {
                    val j = (selV + 1) % plot.n; val p = plot.pts
                    insertAt(selV, (p[2 * selV] + p[2 * j]) / 2, (p[2 * selV + 1] + p[2 * j + 1]) / 2)
                },
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = CadColors.Cyan,
                    disabledContentColor = CadColors.TextMuted,
                ),
            ) { Text("কোণা যোগ") }
            OutlinedButton(
                enabled = selV >= 0 && plot.n > 3,
                onClick = { deleteAt(selV) },
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = CadColors.Coral,
                    disabledContentColor = CadColors.TextMuted,
                ),
            ) { Text("কোণা বাদ") }
            OutlinedButton(onClick = {
                val (np, keep) = CornerEditor.removeCollinear(plot.pts, maxOffPx = (0.5 / vm.ftPerPx()).toFloat().coerceIn(0.8f, 3f))
                if (np.size == plot.pts.size) { msg = "সোজা রেখায় বাড়তি কোণা পাওয়া যায়নি"; return@OutlinedButton }
                pushHistory()
                val removed = plot.n - np.size / 2
                plot = plot.copy(pts = np); origins = keep.map { origins[it] }
                sideText.clear(); diagText.clear(); selV = -1
                msg = "${BanglaDigits.toBn(removed.toString())}টি বাড়তি কোণা বাদ (হাতের মাপ আবার দিন)"
            }) { Text("সোজা করো") }
        }
        // সূক্ষ্ম সরানো (০.৫ পিক্সেল করে)
        if (selV >= 0) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("কোণা ${PlotMeasure.vertexName(selV)}:", style = MaterialTheme.typography.labelLarge, color = CadColors.Cyan)
            val st = 0.5f
            OutlinedButton(onClick = { nudge(-st, 0f) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(48.dp)) { Text("←") }
            OutlinedButton(onClick = { nudge(0f, -st) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(48.dp)) { Text("↑") }
            OutlinedButton(onClick = { nudge(0f, st) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(48.dp)) { Text("↓") }
            OutlinedButton(onClick = { nudge(st, 0f) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(48.dp)) { Text("→") }
            if (snapOn) TextButton(onClick = {
                pushHistory()
                val (sx, sy) = snapPoint(plot.pts[2 * selV], plot.pts[2 * selV + 1], 8f)
                val pts = plot.pts.copyOf(); pts[2 * selV] = sx; pts[2 * selV + 1] = sy; plot = plot.copy(pts = pts)
            }) { Text("স্ন্যাপ") }
        }
        Text(
            "কোণা টেনে সরান; ছাড়লে কাছের রেখার সংযোগে বসবে। বাহুতে লম্বা চাপ দিলে সেখানে নতুন কোণা। " +
                "দুই আঙুলে জুম, ফাঁকা জায়গায় টেনে সরান, দুবার ট্যাপে বড় করুন। রিং দেওয়া কোণা পাশের প্লটের সাথে ভাগ করা।",
            Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall)

        OutlinedTextField(dagText, { dagText = it }, label = { Text("দাগ নম্বর (একাধিক হলে / দিয়ে)") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp))

        // ক্ষেত্রফল
        Card(Modifier.fillMaxWidth().padding(8.dp)) {
            Column(Modifier.padding(12.dp)) {
                Text("ক্ষেত্রফল: ${PlotMeasure.area(m)}", fontWeight = FontWeight.Bold)
                Text("নকশা থেকে: ${f(m.shapeAreaSqFt / PlotMeasure.SQFT_PER_DECIMAL, 2)} শতাংশ (${f(m.shapeAreaSqFt, 0)} বর্গফুট)")
                val autoM = remember(original.id, scale) { PlotMeasure.measure(original.copy(sideOverrideFt = emptyMap(), diagOverrideFt = emptyMap()), fpp) }
                if (!plot.pts.contentEquals(original.pts))
                    Text("কোণা বদলের আগে: ${f(autoM.shapeAreaSqFt / PlotMeasure.SQFT_PER_DECIMAL, 2)} শতাংশ", style = MaterialTheme.typography.bodySmall)
                m.heronAreaSqFt?.let {
                    Text("মাপ থেকে (হেরন): ${f(it / PlotMeasure.SQFT_PER_DECIMAL, 2)} শতাংশ (${f(it, 0)} বর্গফুট)")
                    if (!m.heronValid) Text(
                        if (!m.convex) "প্লটটি অবতল, তাই ত্রিভুজ-পদ্ধতির ক্ষেত্রফল ভুল হতে পারে; নকশার ক্ষেত্রফল দেখানো হচ্ছে।"
                        else "দেওয়া মাপে কোনো ত্রিভুজ তৈরি হয় না (এক বাহু অন্য দুইয়ের যোগফলের চেয়ে বড়)। মাপ যাচাই করুন।",
                        color = MaterialTheme.colorScheme.error)
                }
                Text("পরিসীমা: ${PlotMeasure.ft(m.perimeterFt)}")
            }
        }

        Text("বাহু", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.titleMedium)
        for (i in 0 until plot.n) {
            val j = (i + 1) % plot.n
            MeasureRow(
                name = "${PlotMeasure.vertexName(i)}–${PlotMeasure.vertexName(j)}",
                autoFt = m.autoSidesFt[i], text = sideText[i] ?: "", highlighted = selV == i,
                onText = { sideText[i] = it },
                onCalibrate = parseLen(sideText[i] ?: "")?.let { v -> { vm.calibrate(effective, i, v); sideText.remove(i) } },
            )
        }
        if (m.diags.isNotEmpty()) {
            Text("কর্ণ", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.titleMedium)
            m.diags.forEachIndexed { k, d ->
                MeasureRow(
                    name = "${PlotMeasure.vertexName(d.a)}–${PlotMeasure.vertexName(d.b)}" + if (!d.inTriangulation) " (তথ্য)" else "",
                    autoFt = m.autoDiagsFt[k], text = diagText[k] ?: "", highlighted = false,
                    onText = { diagText[k] = it }, onCalibrate = null,
                )
            }
        }

        val commitSave: () -> Unit = {
            val moves = ArrayList<FloatArray>()
            for (i in 0 until plot.n) {
                val o = origins.getOrNull(i) ?: continue
                val nx = plot.pts[2 * i]; val ny = plot.pts[2 * i + 1]
                if (o[0] != nx || o[1] != ny) moves.add(floatArrayOf(o[0], o[1], nx, ny))
            }
            vm.savePlotWithCorners(effective, moves, neighborsOn)
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.deletePlot(plot.id) }, modifier = Modifier.weight(1f)) { Text("প্লট বাদ") }
            OutlinedButton(onClick = {
                vm.resetPlot(plot.id)?.let {
                    pushHistory()
                    plot = it; selV = -1; loadTexts(it); dagText = BanglaDigits.toBn(it.dag)
                    origins = List(it.n) { k -> floatArrayOf(it.pts[2 * k], it.pts[2 * k + 1]) }
                    msg = "স্বয়ংক্রিয় কোণায় ফেরানো হলো"
                }
            }, modifier = Modifier.weight(1f)) { Text("স্বয়ংক্রিয়") }
            Button(onClick = {
                commitSave()
                onClose()
            }, modifier = Modifier.weight(1.4f)) { Text("সংরক্ষণ") }
        }
        if (onSaveNext != null) {
            FilledTonalButton(
                onClick = {
                    commitSave()
                    onSaveNext()
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = CadColors.GoldSoft,
                    contentColor = CadColors.Gold,
                ),
            ) {
                Text("সংরক্ষণ করে পরের প্লটে যান →", fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** প্লটের চারপাশে ২৫% জায়গা রেখে সীমা [x0,y0,x1,y1] */
private fun paddedBounds(p: FloatArray): FloatArray {
    var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
    for (k in 0 until p.size / 2) { x0 = minOf(x0, p[2 * k]); x1 = maxOf(x1, p[2 * k]); y0 = minOf(y0, p[2 * k + 1]); y1 = maxOf(y1, p[2 * k + 1]) }
    val padX = (x1 - x0) * 0.25f + 6; val padY = (y1 - y0) * 0.25f + 6
    return floatArrayOf(x0 - padX, y0 - padY, x1 + padX, y1 + padY)
}

@Composable
private fun MeasureRow(name: String, autoFt: Double, text: String, highlighted: Boolean,
                       onText: (String) -> Unit, onCalibrate: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)
            .background(if (highlighted) Color(0x1F1E6EE6) else Color.Transparent),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(name, Modifier.width(76.dp), fontWeight = FontWeight.Bold)
        Text("${f(autoFt, 1)} ফুট\n${f(autoFt / PlotMeasure.FT_PER_LINK, 0)} লিংক", Modifier.width(96.dp),
            style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(text, onText, singleLine = true, placeholder = { Text("মাঠের মাপ") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
        if (onCalibrate != null) TextButton(onClick = onCalibrate) { Text("স্কেল\nঠিক") }
    }
}

