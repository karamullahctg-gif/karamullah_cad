package com.mouza.vectorizer.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mouza.vectorizer.MainViewModel
import com.mouza.vectorizer.core.DagNumber
import com.mouza.vectorizer.core.DagStatus
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.ui.theme.CadColors
import kotlin.math.roundToInt

/**
 * সন্দেহজনক / অনিশ্চিত দাগ নম্বরগুলো একটার পর একটা যাচাই করার পপআপ কিউ ("দেখে নিন")।
 */
@Composable
fun DagReviewDialog(
    vm: MainViewModel,
    mapWidth: Int,
    mapHeight: Int,
    onDismiss: () -> Unit,
) {
    val dags by vm.dags.collectAsState()
    val scanPreview by vm.scanPreview.collectAsState()

    val queue = remember(dags) {
        dags.filter { it.status == DagStatus.UNCERTAIN || it.status == DagStatus.FRAGMENT || it.issues.isNotEmpty() }
            .sortedBy { it.confidence }
    }
    var skippedIds by remember { mutableStateOf(setOf<Int>()) }
    val pending = queue.filterNot { it.id in skippedIds }
    val totalInitial = remember { queue.size.coerceAtLeast(1) }
    val current = pending.firstOrNull()

    LaunchedEffect(current) {
        if (current == null) {
            if (skippedIds.isEmpty() && queue.isEmpty()) {
                vm.showToast("সব সন্দেহজনক দাগ যাচাই হয়েছে")
            }
            onDismiss()
        }
    }
    if (current == null) return

    val doneCount = (totalInitial - pending.size).coerceAtLeast(0)
    var input by remember(current.id) { mutableStateOf(BanglaDigits.toBn(current.value)) }

    val thumb: Bitmap? = remember(current.id, scanPreview) {
        val sp = scanPreview
        if (sp != null && mapWidth > 0 && mapHeight > 0) {
            runCatching {
                val sx = sp.width.toFloat() / mapWidth
                val sy = sp.height.toFloat() / mapHeight
                val padX = maxOf(current.box.w * 0.65f, 36f)
                val padY = maxOf(current.box.h * 0.75f, 30f)
                val x0 = ((current.box.x - padX) * sx).roundToInt().coerceIn(0, sp.width - 2)
                val y0 = ((current.box.y - padY) * sy).roundToInt().coerceIn(0, sp.height - 2)
                val x1 = ((current.box.x + current.box.w + padX) * sx).roundToInt().coerceIn(x0 + 1, sp.width)
                val y1 = ((current.box.y + current.box.h + padY) * sy).roundToInt().coerceIn(y0 + 1, sp.height)
                Bitmap.createBitmap(sp, x0, y0, x1 - x0, y1 - y0)
            }.getOrNull() ?: vm.thumbnail(current)
        } else {
            vm.thumbnail(current)
        }
    }

    fun confirmAndNext() {
        val cleaned = input.trim()
        if (cleaned.isNotEmpty()) {
            vm.updateDag(current.id, cleaned)
        } else {
            vm.confirmDag(current.id)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(24.dp),
            color = CadColors.Surface,
            border = BorderStroke(1.dp, CadColors.Border),
            tonalElevation = 8.dp,
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // শিরোনাম ও কাউন্টার
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            "দাগ নম্বর যাচাই",
                            style = MaterialTheme.typography.titleMedium,
                            color = CadColors.TextPrimary,
                        )
                        Text(
                            "${BanglaDigits.toBn((doneCount + 1).coerceAtMost(totalInitial).toString())} / ${BanglaDigits.toBn(totalInitial.toString())} · বাকি ${BanglaDigits.toBn(pending.size.toString())}টি",
                            style = MaterialTheme.typography.labelSmall,
                            color = CadColors.Gold,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("review_close_button"),
                    ) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = "বন্ধ করুন",
                            tint = CadColors.TextSecondary,
                        )
                    }
                }

                // আসল নকশা থেকে ক্রপ করা জুমড ছবি
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF1F1A14),
                    border = BorderStroke(1.dp, CadColors.Border),
                ) {
                    if (thumb != null) {
                        Image(
                            bitmap = remember(thumb) { thumb.asImageBitmap() },
                            contentDescription = "দাগ নম্বরের মূল ছবি",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(6.dp),
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            Text("ছবি পাওয়া যায়নি", color = CadColors.TextMuted)
                        }
                    }
                }

                // অবস্থা ও সমস্যা ব্যাজ
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusBadge(
                        text = current.status.bn,
                        color = if (current.status == DagStatus.FRAGMENT) CadColors.Coral else CadColors.Amber,
                    )
                    StatusBadge(
                        text = "আস্থা ${BanglaDigits.toBn((current.confidence * 100f).roundToInt().toString())}%",
                        color = CadColors.Cyan,
                    )
                    current.issues.firstOrNull()?.let { issue ->
                        StatusBadge(text = issue.bn, color = CadColors.Coral)
                    }
                }

                if (current.issues.size > 1) {
                    Text(
                        "নোট: ${current.issues.joinToString(" · ") { it.bn }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = CadColors.TextSecondary,
                    )
                }

                // বাংলা/ইংরেজি ইনপুট বক্স
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("সঠিক দাগ নম্বর লিখুন") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { confirmAndNext() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("review_dag_input"),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CadColors.Gold,
                        unfocusedBorderColor = CadColors.Border,
                        focusedLabelColor = CadColors.Gold,
                        cursorColor = CadColors.Gold,
                    ),
                )

                // অ্যাকশন বাটন সারি
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { vm.deleteDag(current.id) },
                        modifier = Modifier.testTag("review_delete_button"),
                    ) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = "ভুল চিহ্ন মুছুন",
                            tint = CadColors.Coral,
                        )
                    }
                    OutlinedButton(
                        onClick = { skippedIds = skippedIds + current.id },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("review_skip_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CadColors.Border),
                    ) {
                        Text("এড়িয়ে যান", color = CadColors.TextSecondary)
                    }
                    Button(
                        onClick = { confirmAndNext() },
                        modifier = Modifier
                            .weight(1.2f)
                            .height(48.dp)
                            .testTag("review_confirm_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("বসান", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(0.6.dp, color.copy(alpha = 0.5f)),
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            color = color,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
