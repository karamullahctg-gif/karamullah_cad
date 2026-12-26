package com.mouza.vectorizer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mouza.vectorizer.MainViewModel
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.ui.theme.CadColors
import kotlin.math.hypot

private fun parseNum(s: String): Double? =
    BanglaDigits.toEn(s).trim().toDoubleOrNull()

private fun DrawScope.drawCrossMark(p: Offset, c: Color) {
    drawLine(c, p - Offset(24f, 0f), p + Offset(24f, 0f), 3f)
    drawLine(c, p - Offset(0f, 24f), p + Offset(0f, 24f), 3f)
    drawCircle(c, radius = 6f, center = p, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5f))
}

/**
 * মূল স্ক্যানে দুই বিন্দু (ক, খ) বেছে জানা দূরত্ব দিয়ে পুরো সিটের স্কেল ঠিক করা
 * (আতশ কাচ, কোণা স্ন্যাপিং ও ০.৫px সূক্ষ্ম টিউনিংসহ — SurveyNavy লাইট থিম)।
 */
@Composable
fun TwoPointScaleDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    val scan by vm.scanPreview.collectAsState()
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = CadColors.Bg, contentColor = CadColors.TextPrimary) {
            val bmp = scan
            val workW = vm.workWidth()
            if (bmp == null || workW == 0) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("মূল স্ক্যান পাওয়া যায়নি। নকশাটি আবার খুলুন।", style = MaterialTheme.typography.bodyLarge, color = CadColors.TextPrimary)
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = CadColors.Navy, contentColor = CadColors.PureWhite),
                        modifier = Modifier.testTag("two_point_scale_close_empty"),
                    ) { Text("বন্ধ করুন") }
                }
                return@Surface
            }

            val img = remember(bmp) { bmp.asImageBitmap() }
            val toWork = workW.toFloat() / bmp.width
            var zoom by remember { mutableFloatStateOf(1f) }
            var pan by remember { mutableStateOf(Offset.Zero) }
            var a by remember { mutableStateOf<Offset?>(null) }
            var b by remember { mutableStateOf<Offset?>(null) }
            var second by remember { mutableStateOf(false) }
            var ft by remember { mutableStateOf("") }
            var inch by remember { mutableStateOf("") }
            var view by remember { mutableStateOf(IntSize.Zero) }
            fun base() = if (view.width == 0 || view.height == 0) 1f else minOf(view.width.toFloat() / bmp.width, view.height.toFloat() / bmp.height)
            fun put(p: Offset) { if (second) b = p else a = p }
            val active = if (second) b else a

            Column(modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                // SurveyNavy হেডার
                Surface(color = CadColors.Navy, shadowElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.Straighten, contentDescription = null, tint = CadColors.PureWhite, modifier = Modifier.size(22.dp))
                        Text(
                            "২-বিন্দু স্কেল ক্যালিব্রেশন",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = CadColors.PureWhite,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onDismiss, modifier = Modifier.testTag("two_point_scale_close")) {
                            Icon(Icons.Outlined.Close, contentDescription = "বন্ধ করুন", tint = CadColors.PureWhite)
                        }
                    }
                }

                // ক / খ বিন্দু নির্বাচন চিপ
                Surface(color = CadColors.PureWhite, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = !second,
                            onClick = { second = false },
                            label = { Text("ক বিন্দু" + if (a != null) " ✓" else "", fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CadColors.CoralSoft,
                                selectedLabelColor = CadColors.Coral,
                            ),
                            modifier = Modifier.testTag("two_point_chip_a"),
                        )
                        FilterChip(
                            selected = second,
                            onClick = { second = true },
                            label = { Text("খ বিন্দু" + if (b != null) " ✓" else "", fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CadColors.InfoBannerBg,
                                selectedLabelColor = CadColors.Navy,
                            ),
                            modifier = Modifier.testTag("two_point_chip_b"),
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "নকশায় ট্যাপ করুন",
                            style = MaterialTheme.typography.labelSmall,
                            color = CadColors.TextSecondary,
                        )
                    }
                }
                HorizontalDivider(color = CadColors.Border, thickness = 0.8.dp)

                // মূল স্ক্যান ক্যানভাস + আতশ কাচ
                Box(modifier = Modifier.fillMaxWidth().weight(1f).background(CadColors.SoftCanvasTint).clipToBounds()) {
                    Canvas(
                        modifier = Modifier.fillMaxSize()
                            .pointerInput(bmp) {
                                detectTransformGestures { c, move, z, _ ->
                                    val nz = (zoom * z).coerceIn(1f, 30f)
                                    pan = c - (c - pan) * (nz / zoom) + move
                                    zoom = nz
                                }
                            }
                            .pointerInput(bmp, second, view) {
                                detectTapGestures { t ->
                                    val scale = zoom * base()
                                    val p = (t - pan) / scale
                                    if (p.x in 0f..bmp.width.toFloat() && p.y in 0f..bmp.height.toFloat()) {
                                        val r = 14.dp.toPx() / scale * toWork
                                        put(vm.nearestCorner(p.x * toWork, p.y * toWork, r)
                                            ?.let { Offset(it.first / toWork, it.second / toWork) } ?: p)
                                    }
                                }
                            },
                    ) {
                        view = IntSize(size.width.toInt(), size.height.toInt())
                        val k = zoom * base()
                        withTransform({ translate(pan.x, pan.y); scale(k, k, Offset.Zero) }) { drawImage(img) }
                        val sa = a?.let { it * k + pan }
                        val sb = b?.let { it * k + pan }
                        if (sa != null && sb != null) drawLine(CadColors.Emerald, sa, sb, 5f)
                        sa?.let { drawCrossMark(it, CadColors.Coral) }
                        sb?.let { drawCrossMark(it, CadColors.Navy) }
                    }
                    active?.let { p ->
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                                .size(126.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(2.dp, CadColors.Navy, RoundedCornerShape(14.dp))
                                .background(CadColors.PureWhite)
                                .clipToBounds(),
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val k = size.width / 60f
                                val c = Offset(size.width / 2f, size.height / 2f)
                                withTransform({ translate(c.x - p.x * k, c.y - p.y * k); scale(k, k, Offset.Zero) }) { drawImage(img) }
                                drawCrossMark(c, if (second) CadColors.Navy else CadColors.Coral)
                            }
                        }
                    }
                }

                // নিচের কন্ট্রোল প্যানেল
                Surface(color = CadColors.PureWhite, shadowElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("←" to Offset(-0.5f, 0f), "→" to Offset(0.5f, 0f), "↑" to Offset(0f, -0.5f), "↓" to Offset(0f, 0.5f))
                                .forEach { (label, d) ->
                                    OutlinedButton(
                                        onClick = { active?.let { put(it + d) } },
                                        enabled = active != null,
                                        border = BorderStroke(1.dp, CadColors.Border),
                                        contentPadding = PaddingValues(0.dp),
                                        modifier = Modifier.weight(1f).height(48.dp),
                                    ) { Text(label, color = CadColors.Navy, fontWeight = FontWeight.Bold) }
                                }
                        }
                        val pa = a; val pb = b
                        val px = if (pa != null && pb != null) hypot(pa.x - pb.x, pa.y - pb.y) * toWork else 0f
                        val feet = (parseNum(ft) ?: 0.0) + (parseNum(inch) ?: 0.0) / 12.0
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val keys = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                            OutlinedTextField(
                                value = ft,
                                onValueChange = { ft = it },
                                modifier = Modifier.weight(1f).testTag("two_point_feet_input"),
                                label = { Text("আসল ফুট") },
                                singleLine = true,
                                keyboardOptions = keys,
                                shape = RoundedCornerShape(12.dp),
                            )
                            OutlinedTextField(
                                value = inch,
                                onValueChange = { inch = it },
                                modifier = Modifier.weight(1f).testTag("two_point_inch_input"),
                                label = { Text("ইঞ্চি") },
                                singleLine = true,
                                keyboardOptions = keys,
                                shape = RoundedCornerShape(12.dp),
                            )
                        }
                        if (px > 0f) {
                            Text(
                                "এখনকার স্কেলে ক–খ: ${BanglaDigits.toBn("%.1f".format(px * vm.ftPerPx()))} ফুট",
                                style = MaterialTheme.typography.labelMedium,
                                color = CadColors.Emerald,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                enabled = vm.canRestoreScale(),
                                onClick = { vm.restoreScale(); onDismiss() },
                                border = BorderStroke(1.dp, CadColors.Border),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.height(48.dp).testTag("two_point_restore_scale"),
                            ) { Text("আগের স্কেল", color = CadColors.Navy) }
                            Button(
                                enabled = px > 20f && feet > 0,
                                onClick = { vm.calibrateByPoints(px.toDouble(), feet); onDismiss() },
                                colors = ButtonDefaults.buttonColors(containerColor = CadColors.Navy, contentColor = CadColors.PureWhite),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("two_point_apply_scale"),
                            ) { Text("স্কেল ঠিক করুন", fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }
    }
}
