package com.mouza.vectorizer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mouza.vectorizer.MainViewModel
import com.mouza.vectorizer.ocr.BanglaDigits
import kotlin.math.hypot

private fun num(s: String): Double? =
    s.map { if (it in '০'..'৯') '0' + (it - '০') else it }.joinToString("").trim().toDoubleOrNull()

private fun DrawScope.mark(p: Offset, c: Color) {
    drawLine(c, p - Offset(24f, 0f), p + Offset(24f, 0f), 3f)
    drawLine(c, p - Offset(0f, 24f), p + Offset(0f, 24f), 3f)
}

/** মূল স্ক্যানে দুই বিন্দু (ক, খ) বেছে জানা দূরত্ব দিয়ে পুরো সিটের স্কেল ঠিক করা (আতশ কাচ ও ০.৫px টিউনিং সহ) */
@Composable
fun TwoPointScaleDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    val scan by vm.scanPreview.collectAsState()
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            val bmp = scan
            val workW = vm.workWidth()
            if (bmp == null || workW == 0) {
                Column(Modifier.padding(24.dp)) {
                    Text("মূল স্ক্যান পাওয়া যায়নি। নকশাটি আবার খুলুন।")
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onDismiss) { Text("বন্ধ") }
                }
                return@Surface
            }
            val img = remember(bmp) { bmp.asImageBitmap() }
            val toWork = workW.toFloat() / bmp.width
            var zoom by remember { mutableFloatStateOf(1f) }
            var pan by remember { mutableStateOf(Offset.Zero) }
            var a by remember { mutableStateOf<Offset?>(null) }   // স্ক্যান-ছবির পিক্সেলে
            var b by remember { mutableStateOf<Offset?>(null) }
            var second by remember { mutableStateOf(false) }
            var ft by remember { mutableStateOf("") }
            var inch by remember { mutableStateOf("") }
            var view by remember { mutableStateOf(IntSize.Zero) }
            fun base() = minOf(view.width.toFloat() / bmp.width, view.height.toFloat() / bmp.height)
            fun put(p: Offset) { if (second) b = p else a = p }
            val active = if (second) b else a

            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!second, { second = false }, { Text("ক বিন্দু") })
                    FilterChip(second, { second = true }, { Text("খ বিন্দু") })
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("বন্ধ") }
                }
                Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
                    Canvas(Modifier.fillMaxSize()
                        .pointerInput(bmp) { detectTransformGestures { c, move, z, _ ->
                            val nz = (zoom * z).coerceIn(1f, 30f)
                            pan = c - (c - pan) * (nz / zoom) + move
                            zoom = nz
                        } }
                        .pointerInput(bmp, second) { detectTapGestures { t ->
                            val p = (t - pan) / (zoom * base())
                            if (p.x in 0f..bmp.width.toFloat() && p.y in 0f..bmp.height.toFloat()) {
                                val r = 14.dp.toPx() / (zoom * base()) * toWork
                                put(vm.nearestCorner(p.x * toWork, p.y * toWork, r)
                                    ?.let { Offset(it.first / toWork, it.second / toWork) } ?: p)
                            }
                        } }
                    ) {
                        view = IntSize(size.width.toInt(), size.height.toInt())
                        val k = zoom * base()
                        withTransform({ translate(pan.x, pan.y); scale(k, k, Offset.Zero) }) { drawImage(img) }
                        val sa = a?.let { it * k + pan }; val sb = b?.let { it * k + pan }
                        if (sa != null && sb != null) drawLine(Color.Magenta, sa, sb, 5f)
                        sa?.let { mark(it, Color.Red) }; sb?.let { mark(it, Color.Blue) }
                    }
                    // আতশ কাচ: বাছাই করা বিন্দুর চারপাশ বড় করে (Loupe Magnifier)
                    active?.let { p ->
                        Canvas(Modifier.size(130.dp).padding(6.dp).clipToBounds()) {
                            drawRect(Color.White)
                            val k = size.width / 60f
                            val c = Offset(size.width / 2, size.height / 2)
                            withTransform({ translate(c.x - p.x * k, c.y - p.y * k); scale(k, k, Offset.Zero) }) { drawImage(img) }
                            mark(c, if (second) Color.Blue else Color.Red)
                        }
                    }
                }
                Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("←" to Offset(-0.5f, 0f), "→" to Offset(0.5f, 0f), "↑" to Offset(0f, -0.5f), "↓" to Offset(0f, 0.5f))
                        .forEach { (label, d) -> OutlinedButton(onClick = { active?.let { put(it + d) } }) { Text(label) } }
                }
                val pa = a; val pb = b
                val px = if (pa != null && pb != null) hypot(pa.x - pb.x, pa.y - pb.y) * toWork else 0f
                val feet = (num(ft) ?: 0.0) + (num(inch) ?: 0.0) / 12.0
                Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val keys = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    OutlinedTextField(ft, { ft = it }, Modifier.weight(1f), label = { Text("ফুট") }, keyboardOptions = keys)
                    OutlinedTextField(inch, { inch = it }, Modifier.weight(1f), label = { Text("ইঞ্চি") }, keyboardOptions = keys)
                }
                if (px > 0f) Text("এখনকার স্কেলে ক–খ: " + BanglaDigits.toBn("%.1f".format(px * vm.ftPerPx())) + " ফুট",
                    Modifier.padding(horizontal = 12.dp))
                Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = px > 20f && feet > 0, onClick = { vm.calibrateByPoints(px.toDouble(), feet); onDismiss() }) { Text("স্কেল ঠিক করুন") }
                    OutlinedButton(enabled = vm.canRestoreScale(), onClick = { vm.restoreScale(); onDismiss() }) { Text("আগের স্কেল") }
                }
            }
        }
    }
}
