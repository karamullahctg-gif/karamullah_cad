package com.example.ui.autodag

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChangeHistory
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.PointFData
import com.example.model.toBengaliDigits
import com.example.ui.mapnoksha.GeoAreaCalculator
import com.example.ui.theme.BodyInk
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapBlueSoftBg
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import kotlin.math.hypot

/**
 * Pure Kotlin triangulation diagonal generator supporting 4 survey styles
 * (Shortest, Opposite, Fan from chosen corner, Zig-Zag) plus manual diagonals.
 */
internal object AutoDagTriangulationHelper {

    fun cornerLetter(index: Int): String {
        val letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        return if (index in letters.indices) letters[index].toString() else "P${index + 1}"
    }

    fun computeDiagonals(plot: AutoDagPlot): List<Pair<Int, Int>> {
        val n = plot.points.size
        if (n < 4) return plot.manualDiagonals.filter { (a, b) -> a in plot.points.indices && b in plot.points.indices && a != b }
        val base = when (plot.triangulationStyle) {
            TriangulationStyle.SHORTEST -> shortestDiagonals(plot.points)
            TriangulationStyle.OPPOSITE -> oppositeDiagonals(plot.points)
            TriangulationStyle.FAN -> fanDiagonals(plot.points, plot.fanCornerIndex.coerceIn(0, n - 1))
            TriangulationStyle.ZIG_ZAG -> zigZagDiagonals(plot.points)
        }
        val combined = LinkedHashSet<Pair<Int, Int>>()
        base.forEach { (a, b) -> combined.add(if (a < b) a to b else b to a) }
        plot.manualDiagonals.forEach { (a, b) ->
            if (a in plot.points.indices && b in plot.points.indices && a != b) {
                combined.add(if (a < b) a to b else b to a)
            }
        }
        return combined.toList()
    }

    private fun shortestDiagonals(pts: List<PointFData>): List<Pair<Int, Int>> {
        val n = pts.size
        if (n == 4) {
            val d02 = dist(pts[0], pts[2])
            val d13 = dist(pts[1], pts[3])
            return if (d02 <= d13) listOf(0 to 2) else listOf(1 to 3)
        }
        return GeoAreaCalculator.triangulate2D(pts.map { it.x.toDouble() to it.y.toDouble() })
    }

    private fun oppositeDiagonals(pts: List<PointFData>): List<Pair<Int, Int>> {
        val n = pts.size
        if (n == 4) {
            val d02 = dist(pts[0], pts[2])
            val d13 = dist(pts[1], pts[3])
            return if (d02 <= d13) listOf(1 to 3) else listOf(0 to 2)
        }
        val bestFan = (0 until n).maxByOrNull { c ->
            fanDiagonals(pts, c).sumOf { (a, b) -> dist(pts[a], pts[b]).toDouble() }
        } ?: 0
        return fanDiagonals(pts, bestFan)
    }

    private fun fanDiagonals(pts: List<PointFData>, baseIdx: Int): List<Pair<Int, Int>> {
        val n = pts.size
        if (n < 4) return emptyList()
        val out = mutableListOf<Pair<Int, Int>>()
        for (offset in 2..(n - 2)) {
            val target = (baseIdx + offset) % n
            if (isValidInternalDiagonal(pts, baseIdx, target, out)) {
                out.add(baseIdx to target)
            }
        }
        if (out.isEmpty()) return shortestDiagonals(pts)
        return out
    }

    private fun zigZagDiagonals(pts: List<PointFData>): List<Pair<Int, Int>> {
        val n = pts.size
        if (n < 4) return emptyList()
        val out = mutableListOf<Pair<Int, Int>>()
        var left = 0
        var right = n - 1
        var toggle = true
        while (right - left > 2) {
            val a = if (toggle) left + 1 else left
            val b = if (toggle) right else right - 1
            if (isValidInternalDiagonal(pts, a, b, out)) {
                out.add(a to b)
            }
            if (toggle) left++ else right--
            toggle = !toggle
        }
        if (out.isEmpty()) return shortestDiagonals(pts)
        return out
    }

    private fun dist(a: PointFData, b: PointFData): Float = hypot(b.x - a.x, b.y - a.y)

    private fun isValidInternalDiagonal(
        pts: List<PointFData>,
        i: Int,
        j: Int,
        existing: List<Pair<Int, Int>>,
    ): Boolean {
        val n = pts.size
        if (i == j || (i + 1) % n == j || (j + 1) % n == i) return false
        val a = pts[i]
        val b = pts[j]
        val mid = PointFData((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f)
        if (!pointInPolygon(mid, pts)) return false
        for (e in 0 until n) {
            val eNext = (e + 1) % n
            if (e == i || e == j || eNext == i || eNext == j) continue
            if (segmentsIntersect(a, b, pts[e], pts[eNext])) return false
        }
        for ((p, q) in existing) {
            if (p == i || p == j || q == i || q == j) continue
            if (segmentsIntersect(a, b, pts[p], pts[q])) return false
        }
        return true
    }

    private fun pointInPolygon(pt: PointFData, poly: List<PointFData>): Boolean {
        var inside = false
        var j = poly.lastIndex
        for (i in poly.indices) {
            val xi = poly[i].x; val yi = poly[i].y
            val xj = poly[j].x; val yj = poly[j].y
            val intersect = ((yi > pt.y) != (yj > pt.y)) &&
                (pt.x < (xj - xi) * (pt.y - yi) / ((yj - yi).takeIf { kotlin.math.abs(it) > 1e-6f } ?: 1e-6f) + xi)
            if (intersect) inside = !inside
            j = i
        }
        return inside
    }

    private fun segmentsIntersect(a: PointFData, b: PointFData, c: PointFData, d: PointFData): Boolean {
        fun orient(p: PointFData, q: PointFData, r: PointFData): Float =
            (q.x - p.x) * (r.y - p.y) - (q.y - p.y) * (r.x - p.x)
        val o1 = orient(a, b, c)
        val o2 = orient(a, b, d)
        val o3 = orient(c, d, a)
        val o4 = orient(c, d, b)
        return (o1 * o2 < 0f) && (o3 * o4 < 0f)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AutoDagTriangulationSheet(
    plot: AutoDagPlot,
    feetPerPx: Double,
    lengthUnit: AutoDagLengthUnit,
    isManualDiagonalMode: Boolean,
    onToggleShowDiagonals: (Boolean) -> Unit,
    onSelectStyle: (TriangulationStyle) -> Unit,
    onSelectFanCorner: (Int) -> Unit,
    onToggleManualMode: () -> Unit,
    onClearManualDiagonals: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val diagonals = AutoDagTriangulationHelper.computeDiagonals(plot)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PureWhite,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(color = MapBlueSoftBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.ChangeHistory, contentDescription = null, tint = MapBlue, modifier = Modifier.size(22.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("ত্রিভুজ কর্ণ স্টুডিও", fontWeight = FontWeight.Bold, fontSize = 16.5.sp, color = SurveyNavy)
                    Text("${plot.label} • ${toBengaliDigits(plot.points.size.toString())} কোণা", fontSize = 12.sp, color = MutedText)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "বন্ধ করুন", tint = MutedText)
                }
            }

            Surface(
                color = SoftCanvasTint,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, SubtleBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("নকশায় কর্ণ রেখা দেখান", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = SurveyNavy)
                        Text("PDF ও ক্যানভাসে ত্রিভুজ কর্ণের মাপসহ", fontSize = 11.5.sp, color = MutedText)
                    }
                    Switch(
                        checked = plot.showDiagonals,
                        onCheckedChange = onToggleShowDiagonals,
                        colors = SwitchDefaults.colors(checkedTrackColor = MapGreen, checkedThumbColor = PureWhite),
                    )
                }
            }

            Text("কর্ণের ধরন নির্বাচন করুন", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = SurveyNavy)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TriangulationStyle.entries.chunked(2).forEach { pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { style ->
                            val selected = plot.triangulationStyle == style
                            Surface(
                                color = if (selected) MapBlueSoftBg else SoftCanvasTint,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) MapBlue else SubtleBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectStyle(style) },
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                    Text(style.labelBn, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = if (selected) MapBlue else SurveyNavy)
                                    Text(style.subtitleBn, fontSize = 10.5.sp, color = MutedText)
                                }
                            }
                        }
                    }
                }
            }

            if (plot.triangulationStyle == TriangulationStyle.FAN && plot.points.size >= 4) {
                Text("পাখা কর্ণের মূল কোণা", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = SurveyNavy)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    plot.points.indices.forEach { idx ->
                        val active = plot.fanCornerIndex.coerceIn(0, plot.points.lastIndex) == idx
                        Surface(
                            color = if (active) SurveyNavy else SoftCanvasTint,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, if (active) SurveyNavy else SubtleBorder),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable { onSelectFanCorner(idx) },
                        ) {
                            Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    AutoDagTriangulationHelper.cornerLetter(idx),
                                    color = if (active) PureWhite else BodyInk,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    color = if (isManualDiagonalMode) MapGreen else MapGreenSoftBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MapGreen),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onToggleManualMode()
                            onDismiss()
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(Icons.Filled.Draw, contentDescription = null, tint = if (isManualDiagonalMode) PureWhite else MapGreen, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(6.dp))
                        Text(
                            if (isManualDiagonalMode) "ম্যানুয়াল কর্ণ বন্ধ করুন" else "ম্যানুয়াল কর্ণ আঁকুন",
                            color = if (isManualDiagonalMode) PureWhite else MapGreen,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                        )
                    }
                }
                if (plot.manualDiagonals.isNotEmpty()) {
                    Surface(
                        color = Color(0xFFFFEBEE),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MapRed.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onClearManualDiagonals),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "মুছুন", tint = MapRed, modifier = Modifier.size(16.dp))
                            Text("মুছুন", color = MapRed, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                        }
                    }
                }
            }

            if (diagonals.isNotEmpty()) {
                HorizontalDivider(color = SubtleBorder)
                Text("কর্ণের পরিমাপসমূহ (${toBengaliDigits(diagonals.size.toString())}টি)", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = SurveyNavy)
                Surface(color = SoftCanvasTint, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        diagonals.forEachIndexed { idx, (i1, i2) ->
                            val a = plot.points[i1]
                            val b = plot.points[i2]
                            val ft = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()) * feetPerPx
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "কর্ণ ${toBengaliDigits((idx + 1).toString())} (${AutoDagTriangulationHelper.cornerLetter(i1)}–${AutoDagTriangulationHelper.cornerLetter(i2)})",
                                    fontSize = 12.5.sp,
                                    color = BodyInk,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    AutoDagFormatter.formatLength(ft, lengthUnit),
                                    fontSize = 12.5.sp,
                                    color = MapBlue,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
