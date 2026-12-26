package com.mouza.vectorizer.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mouza.vectorizer.MainViewModel
import com.mouza.vectorizer.core.Plot
import com.mouza.vectorizer.core.PlotMeasure
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.ui.theme.CadColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

/**
 * ক্যানভাসে কোনো প্লটে ট্যাপ করলে দ্রুত তথ্য, মাপ, দাগ নম্বর সম্পাদনা ও এডিটরে যাওয়ার বটম শিট।
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlotInfoSheet(
    vm: MainViewModel,
    plot: Plot,
    mapWidth: Int,
    mapHeight: Int,
    onDismiss: () -> Unit,
    onOpenEditor: () -> Unit,
    onEditOnMap: () -> Unit = onOpenEditor,
    currentIndex: Int = 0,
    totalCount: Int = 1,
    onPrev: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
) {
    val scaleState by vm.scale.collectAsState()
    val scanPreview by vm.scanPreview.collectAsState()
    val historyVersion by vm.perPlotHistoryVersion.collectAsState()
    val canUndoThisPlot = remember(plot.id, historyVersion) { vm.canUndoPlot(plot.id) }
    val canRedoThisPlot = remember(plot.id, historyVersion) { vm.canRedoPlot(plot.id) }
    val ftPerPx = scaleState.ftPerPx(vm.mmPerPx)
    val meas = remember(plot, ftPerPx) { PlotMeasure.measure(plot, ftPerPx) }
    val perimeterFt = remember(meas) { meas.sidesFt.sum() }

    var dagInput by remember(plot.id, plot.dag) { mutableStateOf(BanglaDigits.toBn(plot.dag)) }
    var savedFeedback by remember(plot.id) { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val cropImg by produceState<androidx.compose.ui.graphics.ImageBitmap?>(initialValue = null, plot.id, scanPreview) {
        val sp = scanPreview ?: run { value = null; return@produceState }
        if (sp.isRecycled || mapWidth <= 0 || mapHeight <= 0 || plot.n < 3) { value = null; return@produceState }
        val ptsCopy = plot.pts.copyOf()
        value = withContext(Dispatchers.Default) {
            runCatching {
                if (sp.isRecycled) return@runCatching null
                var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
                var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
                for (i in 0 until ptsCopy.size / 2) {
                    val x = ptsCopy[2 * i]; val y = ptsCopy[2 * i + 1]
                    if (x < minX) minX = x; if (y < minY) minY = y
                    if (x > maxX) maxX = x; if (y > maxY) maxY = y
                }
                val padX = ((maxX - minX) * 0.25f).coerceAtLeast(30f)
                val padY = ((maxY - minY) * 0.25f).coerceAtLeast(30f)
                val sx = sp.width.toFloat() / mapWidth
                val sy = sp.height.toFloat() / mapHeight
                val x0 = ((minX - padX) * sx).roundToInt().coerceIn(0, sp.width - 2)
                val y0 = ((minY - padY) * sy).roundToInt().coerceIn(0, sp.height - 2)
                val x1 = ((maxX + padX) * sx).roundToInt().coerceIn(x0 + 1, sp.width)
                val y1 = ((maxY + padY) * sy).roundToInt().coerceIn(y0 + 1, sp.height)
                Bitmap.createBitmap(sp, x0, y0, x1 - x0, y1 - y0).asImageBitmap()
            }.getOrNull()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = CadColors.Surface,
        contentColor = CadColors.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // শিরোনাম + আগের/পরের প্লট নেভিগেশন
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (plot.dag.isNotEmpty()) "দাগ ${BanglaDigits.toBn(plot.dag)}" else "প্লট ${BanglaDigits.toBn(plot.id.toString())}",
                        style = MaterialTheme.typography.titleLarge,
                        color = CadColors.Gold,
                    )
                    Text(
                        "${plot.kind.bn} · ${BanglaDigits.toBn(plot.n.toString())}টি কোণা" +
                            if (totalCount > 1) " · ${BanglaDigits.toBn((currentIndex + 1).toString())}/${BanglaDigits.toBn(totalCount.toString())}" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = CadColors.TextSecondary,
                    )
                }
                if (totalCount > 1) {
                    IconButton(
                        onClick = { onPrev?.invoke() },
                        enabled = onPrev != null,
                        modifier = Modifier.testTag("plot_sheet_prev"),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "আগের প্লট",
                            tint = if (onPrev != null) CadColors.TextPrimary else CadColors.TextMuted,
                        )
                    }
                    IconButton(
                        onClick = { onNext?.invoke() },
                        enabled = onNext != null,
                        modifier = Modifier.testTag("plot_sheet_next"),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = "পরের প্লট",
                            tint = if (onNext != null) CadColors.Gold else CadColors.TextMuted,
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "বন্ধ করুন", tint = CadColors.TextSecondary)
                }
            }

            // শুধু এই প্লটের আলাদা আনডু/রিডু (অন্য প্লটের কাজ নষ্ট না করে)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { vm.undoSinglePlot(plot.id) },
                    enabled = canUndoThisPlot,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("plot_sheet_undo"),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "এই প্লট আনডু", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("এই প্লট আনডু", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
                OutlinedButton(
                    onClick = { vm.redoSinglePlot(plot.id) },
                    enabled = canRedoThisPlot,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("plot_sheet_redo"),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = "এই প্লট রিডু", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("রিডু", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }

            // মূল স্ক্যান থেকে ক্রপ ছবি
            val loadedCrop = cropImg
            if (loadedCrop != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth().height(120.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF1F1A14),
                    border = BorderStroke(1.dp, CadColors.Border),
                ) {
                    Image(
                        bitmap = loadedCrop,
                        contentDescription = "প্লটের মূল স্ক্যান",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(4.dp),
                    )
                }
            }

            // মূল মাপের KPI কার্ড
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricBox(
                    label = "ক্ষেত্রফল",
                    value = "${BanglaDigits.toBn(String.format(Locale.US, "%.2f", meas.decimal))} শতক",
                    accent = CadColors.Emerald,
                    modifier = Modifier.weight(1f),
                )
                MetricBox(
                    label = "একর",
                    value = BanglaDigits.toBn(String.format(Locale.US, "%.4f", meas.decimal / 100.0)),
                    accent = CadColors.Gold,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricBox(
                    label = "বর্গফুট",
                    value = BanglaDigits.toBn(String.format(Locale.US, "%,.0f", meas.areaSqFt)),
                    accent = CadColors.Cyan,
                    modifier = Modifier.weight(1f),
                )
                MetricBox(
                    label = "পরিসীমা",
                    value = "${BanglaDigits.toBn(String.format(Locale.US, "%.1f", perimeterFt))} ফুট",
                    accent = CadColors.TextPrimary,
                    modifier = Modifier.weight(1f),
                )
            }

            // বাহুগুলোর তালিকা
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = CadColors.SurfaceHigh,
                border = BorderStroke(0.8.dp, CadColors.Border),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "বাহুগুলোর দৈর্ঘ্য",
                        style = MaterialTheme.typography.labelLarge,
                        color = CadColors.TextSecondary,
                    )
                    val sidesToShow = meas.sidesFt.take(12)
                    sidesToShow.forEachIndexed { i, len ->
                        val isOverride = i in plot.sideOverrideFt
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "বাহু ${BanglaDigits.toBn((i + 1).toString())}${if (isOverride) " (হাতে দেওয়া)" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isOverride) CadColors.Gold else CadColors.TextSecondary,
                            )
                            Text(
                                "${BanglaDigits.toBn(String.format(Locale.US, "%.1f", len))} ফুট",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = CadColors.TextPrimary,
                            )
                        }
                    }
                    if (meas.sidesFt.size > 12) {
                        Text(
                            "…আরও ${BanglaDigits.toBn((meas.sidesFt.size - 12).toString())}টি বাহু (এডিটরে দেখুন)",
                            style = MaterialTheme.typography.labelSmall,
                            color = CadColors.TextMuted,
                        )
                    }
                }
            }

            // প্লটের ধরন পরিবর্তন (পুকুর/বাড়ি/রাস্তা — সাথে সাথে ট্রেনিং ডেটায় যুক্ত হয়)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "প্লটের ধরন (বদলালে অফলাইন ট্রেনিং ডেটায় যুক্ত হয়)",
                    style = MaterialTheme.typography.labelSmall,
                    color = CadColors.TextSecondary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    com.mouza.vectorizer.core.PlotKind.entries.forEach { k ->
                        val selected = plot.kind == k
                        val accent = CadCanvasSettings.plotKindColor(k) ?: CadColors.Gold
                        FilterChip(
                            selected = selected,
                            onClick = { vm.setPlotsKind(setOf(plot.id), k) },
                            label = { Text(k.shortBn, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent.copy(alpha = 0.22f),
                                selectedLabelColor = accent,
                            ),
                            modifier = Modifier.testTag("plot_sheet_kind_${k.id}"),
                        )
                    }
                }
            }

            // দাগ নম্বর পরিবর্তন + একটানা পরের প্লটে যাওয়ার বাটন
            val saveCurrent: () -> Unit = {
                vm.updatePlotDag(plot.id, dagInput)
                val normalized = dagInput.split("/").map { BanglaDigits.toEn(it) }.filter { it.isNotEmpty() }.joinToString("/")
                dagInput = BanglaDigits.toBn(normalized)
                savedFeedback = true
                vm.showToast("দাগ নম্বর সংরক্ষণ হয়েছে")
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = dagInput,
                        onValueChange = {
                            dagInput = it
                            savedFeedback = false
                        },
                        label = { Text("দাগ নম্বর (একাধিক হলে / দিয়ে)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = if (onNext != null) ImeAction.Next else ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = {
                                saveCurrent()
                                onNext?.invoke()
                            },
                            onDone = { saveCurrent() },
                        ),
                        modifier = Modifier.weight(1f).testTag("plot_sheet_dag_input"),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CadColors.Gold,
                            unfocusedBorderColor = CadColors.Border,
                            focusedLabelColor = CadColors.Gold,
                        ),
                    )
                    Button(
                        onClick = saveCurrent,
                        modifier = Modifier.height(54.dp).testTag("plot_sheet_save_dag"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (savedFeedback) CadColors.Emerald else CadColors.Gold,
                            contentColor = CadColors.OnGold,
                        ),
                    ) {
                        if (savedFeedback) {
                            Icon(Icons.Outlined.CheckCircle, contentDescription = "সংরক্ষিত", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(if (savedFeedback) "সেভড" else "সেভ", fontWeight = FontWeight.Bold)
                    }
                }
                if (onNext != null) {
                    FilledTonalButton(
                        onClick = {
                            saveCurrent()
                            onNext()
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("plot_sheet_save_next"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = CadColors.GoldSoft,
                            contentColor = CadColors.Gold,
                        ),
                    ) {
                        Text("সেভ করে পরের প্লটে যান", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = "পরের প্লট",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (savedFeedback) {
                    Text(
                        "✓ দাগ নম্বর ম্যাপ, দাগ তালিকা ও ফোনের প্রজেক্টে সংরক্ষণ হয়েছে",
                        style = MaterialTheme.typography.labelSmall,
                        color = CadColors.Emerald,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Text(
                "মাপ নকশার স্কেল থেকে হিসাব করা—আইনি জরিপ নয়।",
                style = MaterialTheme.typography.labelSmall,
                color = CadColors.TextMuted,
            )

            // নিচের অ্যাকশন বাটন
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = { confirmDelete = true },
                    modifier = Modifier.height(50.dp).testTag("plot_sheet_delete"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CadColors.Coral.copy(alpha = 0.6f)),
                ) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = "মুছুন",
                        tint = CadColors.Coral,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("মুছুন", color = CadColors.Coral)
                }
                Button(
                    onClick = onEditOnMap,
                    modifier = Modifier.weight(1f).height(50.dp).testTag("plot_sheet_edit_on_map"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(
                        Icons.Outlined.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("ম্যাপেই এডিট করুন", fontWeight = FontWeight.Bold)
                }
            }
            TextButton(
                onClick = onOpenEditor,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("plot_sheet_open_editor"),
            ) {
                Icon(Icons.Outlined.OpenInFull, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("বিস্তারিত ফিতা-মাপ ও কর্ণ এডিটর খুলুন", style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.height(10.dp))
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = CadColors.Surface,
            title = { Text("প্লট মুছে ফেলবেন?", color = CadColors.TextPrimary) },
            text = { Text("পরে 'আনডু' বাটনে চাপ দিয়ে ফেরত আনতে পারবেন।", color = CadColors.TextSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        vm.deletePlot(plot.id)
                        onDismiss()
                    },
                ) { Text("মুছুন", color = CadColors.Coral, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("বাতিল") }
            },
        )
    }
}

@Composable
private fun MetricBox(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = CadColors.SurfaceHigh,
        border = BorderStroke(0.8.dp, CadColors.Border),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = CadColors.TextSecondary)
            Text(
                value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = accent,
            )
        }
    }
}
