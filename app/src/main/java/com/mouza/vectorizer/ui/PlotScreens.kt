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
        plots.filter { (showStrips || it.kind == PlotKind.PLOT) && (q.isEmpty() || it.dag.split("/").any { d -> d == q }) }
            .sortedWith(compareBy({ it.dag.isEmpty() }, { it.dag.substringBefore("/").toIntOrNull() ?: Int.MAX_VALUE }))
    }
    val total = remember(list, scale) { list.sumOf { PlotMeasure.measure(it, fpp).decimal } }

    Column(Modifier.fillMaxSize()) {
        ScaleBar(vm, scale)
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(query, { query = it }, label = { Text("দাগ নম্বর খুঁজুন") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            FilterChip(showStrips, { showStrips = !showStrips }, label = { Text("রাস্তা/খাল") })
        }
        Text("${BanglaDigits.toBn(list.size.toString())}টি প্লট · মোট ${f(total, 2)} শতাংশ",
            Modifier.padding(8.dp), style = MaterialTheme.typography.labelLarge)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(8.dp)) {
            items(list, key = { it.id }) { p ->
                val m = remember(p, scale) { PlotMeasure.measure(p, fpp) }
                Card(Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable { vm.openPlot(p.id) }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (p.dag.isNotEmpty()) "দাগ ${BanglaDigits.toBn(p.dag)}" else "দাগ নম্বর নেই (প্লট ${BanglaDigits.toBn(p.id.toString())})",
                                fontWeight = FontWeight.Bold)
                            Text("${f(m.decimal, 2)} শতাংশ · ${f(m.areaSqFt, 0)} বর্গফুট · ${BanglaDigits.toBn(p.n.toString())} বাহু",
                                style = MaterialTheme.typography.bodySmall)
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

/** জুম/প্যান অবস্থা: স্ক্রিন = (ছবি − bounds.topLeft) × base × zoom + offset + pan */
private class ViewXf(val bounds: FloatArray) {
    var size by mutableStateOf(androidx.compose.ui.geometry.Size.Zero)
    var zoom by mutableFloatStateOf(1f)
    var pan by mutableStateOf(Offset.Zero)
    val base get() = if (size.width == 0f) 1f else minOf(size.width / (bounds[2] - bounds[0]), size.height / (bounds[3] - bounds[1]))
    val s get() = base * zoom
    private val ox get() = if (size.width == 0f) 0f else (size.width - (bounds[2] - bounds[0]) * base) / 2
    private val oy get() = if (size.width == 0f) 0f else (size.height - (bounds[3] - bounds[1]) * base) / 2
    fun toScreen(x: Float, y: Float) = Offset((x - bounds[0]) * s + ox * zoom + pan.x, (y - bounds[1]) * s + oy * zoom + pan.y)
    fun toImage(o: Offset) = Offset((o.x - pan.x - ox * zoom) / s + bounds[0], (o.y - pan.y - oy * zoom) / s + bounds[1])
    /** স্ক্রিনের c বিন্দু স্থির রেখে জুম */
    fun zoomAt(c: Offset, factor: Float) {
        val img = toImage(c)
        zoom = (zoom * factor).coerceIn(1f, 80f)
        val after = toScreen(img.x, img.y)
        pan += c - after
    }
    fun reset() { zoom = 1f; pan = Offset.Zero }
}

/**
 * বহুভুজ আঁকা ও কোণা এডিট: পেছনে নকশার ছবি, পাশের প্লট (হালকা), বাহু (নীল), কর্ণ (ধূসর ড্যাশ),
 * কোণার নাম ও মাপ। কোণা টানার সময় ওপরের কোণে ৪ গুণ বড় করে দেখানো (ম্যাগনিফায়ার)।
 */
@Composable
private fun PolygonCanvas(
    plot: Plot, m: PlotMeasure.Measurement, selV: Int, bounds: FloatArray,
    background: Pair<androidx.compose.ui.graphics.ImageBitmap, IntArray>?, neighbors: List<Plot>,
    isShared: (Int) -> Boolean, splitPts: List<PlotOps.EdgePoint>, onSplitTap: ((Float, Float, Float) -> Unit)?,
    onSelect: (Int) -> Unit, onDragStart: () -> Unit, onMove: (Int, Float, Float) -> Unit,
    onDragEnd: (Int, Float) -> Unit, onInsert: (Int, Float, Float, Float) -> Unit,
) {
    val xf = remember(plot.id) { ViewXf(bounds) }
    val latestPlot by rememberUpdatedState(plot)
    val cbSelect by rememberUpdatedState(onSelect)
    val cbStart by rememberUpdatedState(onDragStart)
    val cbMove by rememberUpdatedState(onMove)
    val cbEnd by rememberUpdatedState(onDragEnd)
    val cbInsert by rememberUpdatedState(onInsert)
    val cbSplit by rememberUpdatedState(onSplitTap)
    var dragIdx by remember { mutableIntStateOf(-1) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    val vertexHitPx = with(density) { 28.dp.toPx() }
    val edgeHitPx = with(density) { 24.dp.toPx() }
    val snapScreenPx = with(density) { 20.dp.toPx() }
    /** স্ক্রিনের স্ন্যাপ দূরত্ব = কাজের পিক্সেলে কত */
    fun snapRadius() = (snapScreenPx / xf.s).coerceIn(1.5f, 12f)

    fun nearestVertex(pos: Offset): Int {
        var best = -1; var bd = vertexHitPx
        val p = latestPlot.pts
        for (k in 0 until latestPlot.n) {
            val q = xf.toScreen(p[2 * k], p[2 * k + 1]); val d = hypot(q.x - pos.x, q.y - pos.y)
            if (d < bd) { bd = d; best = k }
        }
        return best
    }

    Box(Modifier.fillMaxWidth().height(380.dp).padding(8.dp)) {
        Canvas(
            Modifier.fillMaxSize().background(Color(0xFFF7F7F2)).clipToBounds()
                .pointerInput(plot.id) {
                    detectTapGestures(
                        onTap = { pos ->
                            val sp = cbSplit
                            if (sp != null) { val img = xf.toImage(pos); sp(img.x, img.y, edgeHitPx / xf.s) } else cbSelect(nearestVertex(pos))
                        },
                        onDoubleTap = { pos -> xf.zoomAt(pos, 2f) },
                        onLongPress = { pos ->
                            if (nearestVertex(pos) >= 0) return@detectTapGestures
                            val img = xf.toImage(pos)
                            val (edge, d) = CornerEditor.nearestEdge(latestPlot.pts, img.x, img.y)
                            if (edge >= 0 && d * xf.s < edgeHitPx) {
                                val n = latestPlot.n; val j = (edge + 1) % n; val p = latestPlot.pts
                                val (_, t) = CornerEditor.segDist(img.x, img.y, p[2 * edge], p[2 * edge + 1], p[2 * j], p[2 * j + 1])
                                cbInsert(edge, p[2 * edge] + t * (p[2 * j] - p[2 * edge]), p[2 * edge + 1] + t * (p[2 * j + 1] - p[2 * edge + 1]), snapRadius())
                            }
                        },
                    )
                }
                .pointerInput(plot.id) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val v = nearestVertex(down.position)
                        var moved = false; var multi = false
                        while (true) {
                            val ev = awaitPointerEvent()
                            val pressed = ev.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2) {
                                if (dragIdx >= 0) { cbEnd(dragIdx, snapRadius()); dragIdx = -1 }
                                multi = true
                                val z = ev.calculateZoom(); val c = ev.calculateCentroid()
                                if (c != Offset.Unspecified) xf.zoomAt(c, z)
                                xf.pan += ev.calculatePan()
                                ev.changes.forEach { it.consume() }
                            } else if (!multi) {
                                val ch = pressed[0]
                                if (!moved && (ch.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                    moved = true
                                    if (v >= 0) { cbSelect(v); cbStart(); dragIdx = v }
                                }
                                if (moved) {
                                    val d = ch.position - ch.previousPosition
                                    if (v >= 0) { finger = ch.position; cbMove(v, d.x / xf.s, d.y / xf.s) } else xf.pan += d
                                    ch.consume()
                                }
                            }
                        }
                        if (dragIdx >= 0) { cbEnd(dragIdx, snapRadius()); dragIdx = -1 }
                    }
                }
        ) {
            xf.size = this.size
            drawScene(xf, plot, m, selV, background, neighbors, isShared, labels = true)

            // সক্রিয়/টানা কোণায় লাইভ কোণের আর্চ ও ডিগ্রি (যেমন: ৯৭°)
            val activeV = if (dragIdx in 0 until plot.n) dragIdx else if (selV in 0 until plot.n) selV else -1
            if (activeV >= 0 && plot.n >= 3) {
                drawVertexAngle(xf, plot.pts, activeV, highlight = dragIdx >= 0)
            }

            // ভাগের বিন্দু ও রেখা
            if (splitPts.isNotEmpty()) {
                val red = Color(0xFFFF5252)
                val ss = splitPts.map { xf.toScreen(it.x, it.y) }
                if (ss.size == 2) drawLine(red, ss[0], ss[1], 5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 10f)))
                ss.forEach { drawCircle(Color.White, 15f, it); drawCircle(red, 11f, it) }
            }

            // ম্যাগনিফায়ার লেন্স (Area Expert স্টাইল): ৪ গুণ জুম + সবুজ ক্রসহেয়ার + স্ন্যাপ ব্যাজ
            if (dragIdx in 0 until plot.n) {
                val q = xf.toScreen(plot.pts[2 * dragIdx], plot.pts[2 * dragIdx + 1])
                val r = 132f
                val center = if (finger.x < size.width / 2) Offset(size.width - r - 18f, r + 18f) else Offset(r + 18f, r + 18f)
                val clip = Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, r)) }
                drawCircle(Color(0xFF0E1219), r + 6f, center)
                clipPath(clip) {
                    withTransform({ translate(center.x - q.x, center.y - q.y); scale(4f, 4f, pivot = q) }) {
                        drawScene(xf, plot, m, dragIdx, background, neighbors, isShared, labels = false, thin = 4f, boostInk = true)
                    }
                }
                // ডাবল ক্রসহেয়ার ও গ্রিন রিং
                drawCircle(Color(0xFF22C55E), r, center, style = Stroke(5f))
                drawCircle(Color(0xAAFFC82C), r - 8f, center, style = Stroke(1.5f))
                drawLine(Color(0xFF22C55E), center - Offset(28f, 0f), center + Offset(28f, 0f), 3f)
                drawLine(Color(0xFF22C55E), center - Offset(0f, 28f), center + Offset(0f, 28f), 3f)
                drawCircle(Color(0xFFFFC82C), 5f, center)

                // লেন্সের নিচে লাইভ কোণ/স্ন্যাপ পিল
                val degVal = interiorAngleDeg(plot.pts, dragIdx)
                val badgeText = "${BanglaDigits.toBn(degVal.toInt().toString())}°"
                val pillW = 112f
                val pillH = 38f
                val pillTop = center.y + r - 14f
                drawRoundRect(
                    color = Color(0xEE141923),
                    topLeft = Offset(center.x - pillW / 2f, pillTop),
                    size = androidx.compose.ui.geometry.Size(pillW, pillH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(19f, 19f),
                )
                drawRoundRect(
                    color = Color(0xFFFFC82C),
                    topLeft = Offset(center.x - pillW / 2f, pillTop),
                    size = androidx.compose.ui.geometry.Size(pillW, pillH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(19f, 19f),
                    style = Stroke(2f),
                )
                drawContext.canvas.nativeCanvas.drawText(
                    badgeText,
                    center.x,
                    pillTop + 27f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.rgb(255, 200, 44)
                        textSize = 26f
                        textAlign = Paint.Align.CENTER
                        isFakeBoldText = true
                    },
                )
            }
        }
        // ডান পাশে ভাসমান কমপ্যাক্ট ভার্টিক্যাল টুল প্যানেল
        Surface(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp),
            shape = RoundedCornerShape(16.dp),
            color = Color(0xDD141923),
            border = androidx.compose.foundation.BorderStroke(0.8.dp, Color(0xFF2A3446)),
        ) {
            Column(
                modifier = Modifier.padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                IconButton(onClick = { xf.zoomAt(Offset(xf.size.width / 2, xf.size.height / 2), 1.6f) }) {
                    Text("+", color = Color(0xFFFFC82C), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                HorizontalDivider(color = Color(0xFF2A3446), modifier = Modifier.width(28.dp))
                IconButton(onClick = { xf.zoomAt(Offset(xf.size.width / 2, xf.size.height / 2), 1 / 1.6f) }) {
                    Text("−", color = Color(0xFFF1F5F9), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                HorizontalDivider(color = Color(0xFF2A3446), modifier = Modifier.width(28.dp))
                IconButton(onClick = { xf.reset() }) {
                    Text("□", color = Color(0xFF94A3B8), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun interiorAngleDeg(pts: FloatArray, i: Int): Float {
    val n = pts.size / 2
    val prev = (i - 1 + n) % n
    val next = (i + 1) % n
    val ax = pts[2 * prev] - pts[2 * i]
    val ay = pts[2 * prev + 1] - pts[2 * i + 1]
    val bx = pts[2 * next] - pts[2 * i]
    val by = pts[2 * next + 1] - pts[2 * i + 1]
    val la = hypot(ax, ay)
    val lb = hypot(bx, by)
    if (la < 1e-3f || lb < 1e-3f) return 0f
    val cos = ((ax * bx + ay * by) / (la * lb)).coerceIn(-1f, 1f)
    return Math.toDegrees(kotlin.math.acos(cos.toDouble())).toFloat()
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawVertexAngle(
    xf: ViewXf,
    pts: FloatArray,
    i: Int,
    highlight: Boolean,
) {
    val n = pts.size / 2
    val prev = (i - 1 + n) % n
    val next = (i + 1) % n
    val c = xf.toScreen(pts[2 * i], pts[2 * i + 1])
    val p1 = xf.toScreen(pts[2 * prev], pts[2 * prev + 1])
    val p2 = xf.toScreen(pts[2 * next], pts[2 * next + 1])
    val a1 = Math.toDegrees(atan2((p1.y - c.y).toDouble(), (p1.x - c.x).toDouble())).toFloat()
    val a2 = Math.toDegrees(atan2((p2.y - c.y).toDouble(), (p2.x - c.x).toDouble())).toFloat()
    var sweep = a2 - a1
    while (sweep <= -180f) sweep += 360f
    while (sweep > 180f) sweep -= 360f
    val deg = kotlin.math.abs(sweep)
    val arcR = if (highlight) 58f else 44f
    val arcColor = if (highlight) Color(0xFFFFC82C) else Color(0xCC38BDF8)

    drawArc(
        color = arcColor,
        startAngle = a1,
        sweepAngle = sweep,
        useCenter = false,
        topLeft = Offset(c.x - arcR, c.y - arcR),
        size = androidx.compose.ui.geometry.Size(arcR * 2f, arcR * 2f),
        style = Stroke(width = if (highlight) 4f else 2.5f),
    )

    val midRad = Math.toRadians((a1 + sweep / 2f).toDouble())
    val tx = c.x + (kotlin.math.cos(midRad) * (arcR + 28f)).toFloat()
    val ty = c.y + (kotlin.math.sin(midRad) * (arcR + 28f)).toFloat()
    val label = "${BanglaDigits.toBn(deg.toInt().toString())}°"
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(255, 229, 143)
        textSize = if (highlight) 32f else 26f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(220, 15, 20, 30)
    }
    val tw = paint.measureText(label)
    drawContext.canvas.nativeCanvas.drawRoundRect(
        tx - tw / 2f - 10f,
        ty - 24f,
        tx + tw / 2f + 10f,
        ty + 10f,
        10f,
        10f,
        bgPaint,
    )
    drawContext.canvas.nativeCanvas.drawText(label, tx, ty, paint)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawScene(
    xf: ViewXf, plot: Plot, m: PlotMeasure.Measurement, sel: Int,
    background: Pair<androidx.compose.ui.graphics.ImageBitmap, IntArray>?, neighbors: List<Plot>,
    isShared: (Int) -> Boolean, labels: Boolean, thin: Float = 1f, boostInk: Boolean = false,
) {
    val hasBg = background != null
    val sideColor = if (hasBg) Color(0xFFFF5252) else Color(0xFFFFC82C)
    val diagColor = Color(0xFF94A3B8)
    val selColor = Color(0xFF38BDF8)
    val p = plot.pts; val n = plot.n
    fun sc(i: Int) = xf.toScreen(p[2 * i], p[2 * i + 1])

    if (!hasBg) {
        drawRect(Color(0xFF0E1219))
    }

    background?.let { (img, r) ->
        val a = xf.toScreen(r[0].toFloat(), r[1].toFloat()); val b = xf.toScreen(r[2].toFloat(), r[3].toFloat())
        drawImage(
            img,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(img.width, img.height),
            dstOffset = IntOffset(a.x.toInt(), a.y.toInt()),
            dstSize = IntSize((b.x - a.x).toInt().coerceAtLeast(1), (b.y - a.y).toInt().coerceAtLeast(1)),
            alpha = if (boostInk) 1f else 0.90f,
            colorFilter = if (boostInk) CadCanvasSettings.LOUPE_INK_BOOST else null,
        )
    }
    // পাশের প্লট
    for (nb in neighbors) {
        val path = Path()
        for (k in 0 until nb.n) { val q = xf.toScreen(nb.pts[2 * k], nb.pts[2 * k + 1]); if (k == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y) }
        path.close()
        drawPath(path, Color(0xBB22C55E), style = Stroke(2.2f / thin))
    }
    if (labels) m.diags.forEach { d ->
        drawLine(diagColor, sc(d.a), sc(d.b), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))
    }
    val path = Path()
    for (k in 0 until n) { val q = sc(k); if (k == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y) }
    path.close()
    drawPath(path, sideColor.copy(alpha = 0.08f))
    drawPath(path, sideColor, style = Stroke(4f / thin))
    if (sel in 0 until n) drawLine(selColor, sc(sel), sc((sel + 1) % n), 7f / thin)

    if (labels) {
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 28f
            textAlign = Paint.Align.CENTER
            color = if (hasBg) android.graphics.Color.rgb(17, 24, 39) else android.graphics.Color.rgb(255, 229, 143)
            isFakeBoldText = true
        }
        val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (hasBg) android.graphics.Color.argb(200, 255, 255, 255) else android.graphics.Color.argb(200, 15, 20, 30)
        }
        val dp = Paint(tp).apply { textSize = 23f; color = android.graphics.Color.rgb(148, 163, 184) }
        val vp = Paint(tp).apply {
            textSize = 32f
            isFakeBoldText = true
            color = if (hasBg) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
        val nc = drawContext.canvas.nativeCanvas
        fun along(a: Offset, b: Offset, t: String, paint: Paint) {
            var ang = Math.toDegrees(atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble())).toFloat()
            if (ang > 90) ang -= 180f; if (ang < -90) ang += 180f
            nc.save()
            nc.translate((a.x + b.x) / 2, (a.y + b.y) / 2)
            nc.rotate(ang)
            val tw = paint.measureText(t)
            nc.drawRoundRect(-tw / 2 - 6f, -32f, tw / 2 + 6f, -2f, 6f, 6f, pillBg)
            nc.drawText(t, 0f, -9f, paint)
            nc.restore()
        }
        m.diags.forEachIndexed { k, d -> along(sc(d.a), sc(d.b), f(m.diagsFt[k], 1), dp) }
        for (k in 0 until n) along(sc(k), sc((k + 1) % n), f(m.sidesFt[k], 1) + "'", tp)
        val (cx, cy) = PlotMeasure.centroid(p)
        val c = xf.toScreen(cx, cy)
        for (k in 0 until n) {
            val q = sc(k); val dx = q.x - c.x; val dy = q.y - c.y; val l = hypot(dx, dy).coerceAtLeast(1f)
            nc.drawText(PlotMeasure.vertexName(k), q.x + dx / l * 32f, q.y + dy / l * 32f + 12f, vp)
        }
        val areaLabel = "${f(m.decimal, 2)} শতাংশ"
        val ap = Paint(vp).apply { color = android.graphics.Color.rgb(34, 197, 94); textSize = 30f }
        val aw = ap.measureText(areaLabel)
        nc.drawRoundRect(c.x - aw / 2 - 12f, c.y - 24f, c.x + aw / 2 + 12f, c.y + 18f, 10f, 10f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.argb(220, 15, 20, 30) })
        nc.drawText(areaLabel, c.x, c.y + 8f, ap)
    }
    for (k in 0 until n) {
        val q = sc(k)
        if (isShared(k)) drawCircle(Color(0xFF22C55E), (if (k == sel) 22f else 17f) / thin, q, style = Stroke(3.5f / thin))
        drawCircle(Color.White, (if (k == sel) 15f else 11f) / thin, q)
        drawCircle(if (k == sel) selColor else sideColor, (if (k == sel) 11.5f else 8.5f) / thin, q)
    }
}
