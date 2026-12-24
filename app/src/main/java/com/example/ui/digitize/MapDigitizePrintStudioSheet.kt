package com.example.ui.digitize

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.toBengaliDigits
import com.example.ui.theme.SurveyNavy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Custom Print Studio modal with editable header/footer/surveyor fields, paper selector,
 * toggles, and real in-app multi-page PDF preview before saving/sharing.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun MapDigitizePrintStudioSheet(
    fileName: String,
    scaleLabelBn: String,
    plots: List<DigitizePlot>,
    annotations: List<DigitizeAnnotation>,
    feetPerPx: Double,
    settings: DigitizePrintSettings,
    onSettingsChange: (DigitizePrintSettings) -> Unit,
    onSavePdf: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var activeTab by remember { mutableIntStateOf(0) }
    var previewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var pageCount by remember { mutableIntStateOf(1) }
    var pageIndex by remember { mutableIntStateOf(0) }
    var isRendering by remember { mutableStateOf(false) }
    var previewTrigger by remember { mutableIntStateOf(0) }

    val previewFile = remember { File(context.cacheDir, "digitize_print_preview.pdf") }

    DisposableEffect(Unit) {
        onDispose {
            previewBmp = null
            runCatching { previewFile.delete() }
        }
    }

    LaunchedEffect(activeTab, pageIndex, previewTrigger, settings, plots.size) {
        if (activeTab != 1 || plots.isEmpty()) return@LaunchedEffect
        isRendering = true
        val rendered = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = MapDigitizePdfHelper.buildPdfBytes(
                    fileName = fileName,
                    scaleLabelBn = scaleLabelBn,
                    plots = plots,
                    feetPerPx = feetPerPx,
                    printSettings = settings,
                    annotations = annotations,
                )
                FileOutputStream(previewFile).use { it.write(bytes) }
                ParcelFileDescriptor.open(previewFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { pdf ->
                        val count = pdf.pageCount.coerceAtLeast(1)
                        val safe = pageIndex.coerceIn(0, count - 1)
                        pdf.openPage(safe).use { page ->
                            val ratio = 1100f / maxOf(page.width, page.height).coerceAtLeast(1)
                            val w = (page.width * ratio).toInt().coerceAtLeast(240)
                            val h = (page.height * ratio).toInt().coerceAtLeast(240)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            Canvas(bmp).drawColor(AndroidColor.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            Triple(bmp, count, safe)
                        }
                    }
                }
            }.getOrNull()
        }
        isRendering = false
        if (rendered != null) {
            val oldBmp = previewBmp
            previewBmp = rendered.first
            if (oldBmp != null && oldBmp !== rendered.first && !oldBmp.isRecycled) {
                oldBmp.recycle()
            }
            pageCount = rendered.second
            pageIndex = rendered.third
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color.White) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("প্রিন্ট স্টুডিও — কাস্টম PDF", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = SurveyNavy)
            TabRow(selectedTabIndex = activeTab, containerColor = Color.White) {
                Tab(selected = activeTab == 0, onClick = { activeTab = 0 }, text = { Text("সাজান") })
                Tab(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1; previewTrigger++ },
                    text = { Text("PDF প্রিভিউ") },
                )
            }

            if (activeTab == 0) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp, max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("কাগজের মাপ", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DigitizePagePaper.entries.forEach { p ->
                            FilterChip(
                                selected = settings.paper == p,
                                onClick = { onSettingsChange(settings.copy(paper = p)) },
                                label = { Text(p.labelBn, fontSize = 12.sp) },
                            )
                        }
                    }
                    Text("নকশা ঘোরানো (Rotation)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 90, 180, 270).forEach { deg ->
                            FilterChip(
                                selected = settings.rotationDegrees == deg,
                                onClick = { onSettingsChange(settings.copy(rotationDegrees = deg)) },
                                label = { Text("${toBengaliDigits(deg)}°", fontSize = 12.sp) },
                            )
                        }
                    }
                    Text("প্রিন্ট টেমপ্লেট", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DigitizePrintTemplate.entries.forEach { tpl ->
                            FilterChip(
                                selected = settings.templateId == tpl.id,
                                onClick = { onSettingsChange(settings.copy(templateId = tpl.id)) },
                                label = { Text(tpl.labelBn, fontSize = 12.sp) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = settings.organizationName,
                        onValueChange = { onSettingsChange(settings.copy(organizationName = it)) },
                        label = { Text("প্রতিষ্ঠানের নাম (হেডার)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = settings.reportTitle,
                        onValueChange = { onSettingsChange(settings.copy(reportTitle = it)) },
                        label = { Text("রিপোর্ট শিরোনাম (ঐচ্ছিক)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = settings.mouzaJlKhatian,
                        onValueChange = { onSettingsChange(settings.copy(mouzaJlKhatian = it)) },
                        label = { Text("মৌজা / জে.এল. / খতিয়ান নং") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = settings.upazilaDistrict,
                        onValueChange = { onSettingsChange(settings.copy(upazilaDistrict = it)) },
                        label = { Text("উপজেলা / জেলা") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = settings.surveyorName,
                        onValueChange = { onSettingsChange(settings.copy(surveyorName = it)) },
                        label = { Text("সার্ভেয়ারের নাম") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    StudioToggle("উত্তর দিক (North Arrow)", settings.showNorthArrow) {
                        onSettingsChange(settings.copy(showNorthArrow = it))
                    }
                    StudioToggle("গ্রাফিক স্কেলবার", settings.showScaleBar) {
                        onSettingsChange(settings.copy(showScaleBar = it))
                    }
                    StudioToggle("দাগের ভেতর শতক লিখুন", settings.showAreaLabel) {
                        onSettingsChange(settings.copy(showAreaLabel = it))
                    }
                    StudioToggle("পরের পৃষ্ঠায় প্লট সারণি", settings.showSummaryTable) {
                        onSettingsChange(settings.copy(showSummaryTable = it))
                    }
                    StudioToggle("স্বাক্ষর ঘর (সার্ভেয়ার/মালিক)", settings.showSignatures) {
                        onSettingsChange(settings.copy(showSignatures = it))
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp, max = 380.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        color = Color(0xFFF1F5F9),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            when {
                                plots.isEmpty() -> Text("প্রিভিউ দেখার জন্য অন্তত ১টি প্লট প্রয়োজন", color = Color.Gray, fontSize = 12.5.sp)
                                isRendering -> CircularProgressIndicator(color = SurveyNavy)
                                previewBmp != null && !previewBmp!!.isRecycled -> Image(
                                    bitmap = previewBmp!!.asImageBitmap(),
                                    contentDescription = "PDF পৃষ্ঠার প্রিভিউ",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxWidth().padding(6.dp).clip(RoundedCornerShape(6.dp)),
                                )
                                else -> Text("প্রিভিউ তৈরি করা যায়নি", color = Color.Gray, fontSize = 12.5.sp)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(enabled = pageIndex > 0, onClick = { pageIndex-- }) {
                            Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = "আগের পৃষ্ঠা")
                        }
                        Text(
                            "পৃষ্ঠা ${toBengaliDigits(pageIndex + 1)} / ${toBengaliDigits(pageCount)}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                        Row {
                            IconButton(onClick = { previewTrigger++ }) {
                                Icon(Icons.Filled.Refresh, contentDescription = "প্রিভিউ রিফ্রেশ")
                            }
                            IconButton(enabled = pageIndex < pageCount - 1, onClick = { pageIndex++ }) {
                                Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = "পরের পৃষ্ঠা")
                            }
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("বন্ধ") }
                Button(
                    onClick = onSavePdf,
                    enabled = plots.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                    modifier = Modifier.weight(1.6f).testTag("digitize_print_studio_save"),
                ) {
                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("PDF সেভ ও শেয়ার", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun StudioToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 13.sp, color = Color(0xFF0F172A))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
