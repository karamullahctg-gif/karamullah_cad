package com.mouza.vectorizer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mouza.vectorizer.MainViewModel
import com.mouza.vectorizer.UiState
import com.mouza.vectorizer.core.PipelineConfig
import com.mouza.vectorizer.ui.theme.CadColors

@Composable
fun HomeScreen(
    vm: MainViewModel,
    err: UiState.Error?,
    onPick: () -> Unit,
) {
    var selectedPreset by remember { mutableStateOf(vm.preset) }
    val savedProjects by vm.savedProjects.collectAsState()
    var deleteCandidateId by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CadColors.Bg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // হিরো ভিজ্যুয়াল কার্ড: বাঁ পাশে স্ক্যান নকশা → ডান পাশে ডার্ক CAD ভেক্টর
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = CadColors.Surface,
            border = BorderStroke(1.dp, CadColors.Border),
        ) {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)),
                ) {
                    ScanToCadHeroCanvas(modifier = Modifier.fillMaxSize())

                    // নিচের বাম ও ডান ব্যাজ
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xCC1E1A14),
                        ) {
                            Text(
                                "স্ক্যান করা নকশা",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                color = Color(0xFFF3E6CA),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xCC0D1117),
                            border = BorderStroke(0.5.dp, CadColors.Gold.copy(alpha = 0.6f)),
                        ) {
                            Text(
                                "ডিজিটাল CAD নকশা",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                color = CadColors.Gold,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = CadColors.GoldSoft,
                            border = BorderStroke(0.5.dp, CadColors.Gold.copy(alpha = 0.45f)),
                        ) {
                            Text(
                                "অফলাইন AI + OpenCV",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                color = CadColors.Gold,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        Text(
                            "DXF · PDF · SVG · CSV",
                            color = CadColors.TextSecondary,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Text(
                        "স্ক্যান নকশা থেকে ডিজিটাল নকশা",
                        style = MaterialTheme.typography.titleLarge,
                        color = CadColors.TextPrimary,
                    )
                    Text(
                        "হাতে আঁকতে হবে না—সীমানা রেখা, প্লট ও বাংলা দাগ নম্বর স্বয়ংক্রিয়ভাবে বের করে মাপ ও CAD ফাইল তৈরি করুন।",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CadColors.TextSecondary,
                    )
                }
            }
        }

        // প্রধান বাটন: ফোন থেকে নকশা খুলুন
        Text(
            "নকশা খুলুন",
            style = MaterialTheme.typography.titleSmall,
            color = CadColors.TextSecondary,
            modifier = Modifier.padding(start = 4.dp),
        )

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pick_map_button")
                .clip(RoundedCornerShape(18.dp))
                .clickable(onClick = onPick),
            shape = RoundedCornerShape(18.dp),
            color = CadColors.SurfaceHigh,
            border = BorderStroke(1.2.dp, CadColors.Gold.copy(alpha = 0.65f)),
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(CadColors.Gold, CadColors.GoldDark),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.FolderOpen,
                        contentDescription = "নকশা খুলুন",
                        tint = CadColors.OnGold,
                        modifier = Modifier.size(28.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "ফোন থেকে খুলুন",
                        style = MaterialTheme.typography.titleMedium,
                        color = CadColors.TextPrimary,
                    )
                    Text(
                        "আপনার ফোনে রাখা স্ক্যান করা মৌজা নকশা নির্বাচন করুন",
                        style = MaterialTheme.typography.bodySmall,
                        color = CadColors.TextSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("PDF", "JPG", "PNG", "TIFF").forEach { fmt ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = CadColors.Bg,
                                border = BorderStroke(0.8.dp, CadColors.Border),
                            ) {
                                Text(
                                    fmt,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    color = CadColors.TextPrimary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
                Icon(
                    Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = CadColors.Gold,
                )
            }
        }

        // লেআউট প্রিসেট নির্বাচন
        Text(
            "স্ক্যান লেআউট",
            style = MaterialTheme.typography.titleSmall,
            color = CadColors.TextSecondary,
            modifier = Modifier.padding(start = 4.dp),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PresetCard(
                title = "CS/RS সিট",
                subtitle = "হাশিমপুর-১ ও সাধারণ",
                selected = selectedPreset === PipelineConfig.HASIMPUR,
                icon = Icons.Outlined.CropFree,
                modifier = Modifier.weight(1f).testTag("preset_cs_rs"),
                onClick = {
                    selectedPreset = PipelineConfig.HASIMPUR
                    vm.preset = PipelineConfig.HASIMPUR
                },
            )
            PresetCard(
                title = "হাশিমপুর-৭",
                subtitle = "নীল কালি ও পুকুরসহ",
                selected = selectedPreset === PipelineConfig.HASIMPUR_SHEET_7,
                icon = Icons.Outlined.Water,
                modifier = Modifier.weight(1f).testTag("preset_hasimpur_7"),
                onClick = {
                    selectedPreset = PipelineConfig.HASIMPUR_SHEET_7
                    vm.preset = PipelineConfig.HASIMPUR_SHEET_7
                },
            )
            PresetCard(
                title = "সাধারণ পাতা",
                subtitle = "পুরো ছবি স্ক্যান",
                selected = selectedPreset === PipelineConfig.GENERAL,
                icon = Icons.Outlined.GridOn,
                modifier = Modifier.weight(1f).testTag("preset_general"),
                onClick = {
                    selectedPreset = PipelineConfig.GENERAL
                    vm.preset = PipelineConfig.GENERAL
                },
            )
        }

        // ত্রুটি বার্তা
        if (err != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF2B1416),
                border = BorderStroke(1.dp, CadColors.Coral.copy(alpha = 0.55f)),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        Icons.Outlined.ErrorOutline,
                        contentDescription = "সমস্যা",
                        tint = CadColors.Coral,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        "সমস্যা: ${err.msg}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFECACA),
                    )
                }
            }
        }

        // আগের ডিজিটাল নকশা (অটো-সেভ হওয়া প্রজেক্ট)
        if (savedProjects.isNotEmpty()) {
            Text(
                "আগের ডিজিটাল নকশা",
                style = MaterialTheme.typography.titleSmall,
                color = CadColors.TextSecondary,
                modifier = Modifier.padding(start = 4.dp),
            )
            savedProjects.forEach { proj ->
                val dateTxt = remember(proj.savedAtMs) {
                    val fmt = java.text.SimpleDateFormat("dd/MM/yyyy · hh:mm a", java.util.Locale.getDefault())
                    com.mouza.vectorizer.ocr.BanglaDigits.toBn(fmt.format(java.util.Date(proj.savedAtMs)))
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("saved_project_${proj.id}")
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { vm.loadProject(proj.id) },
                    shape = RoundedCornerShape(16.dp),
                    color = CadColors.Surface,
                    border = BorderStroke(1.dp, CadColors.Border),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(CadColors.GoldSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Outlined.Map,
                                contentDescription = proj.name,
                                tint = CadColors.Gold,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                proj.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = CadColors.TextPrimary,
                                maxLines = 1,
                            )
                            Text(
                                "${com.mouza.vectorizer.ocr.BanglaDigits.toBn(proj.plotCount.toString())}টি প্লট · ${com.mouza.vectorizer.ocr.BanglaDigits.toBn(String.format(java.util.Locale.US, "%,.1f", proj.totalDecimal))} শতক",
                                style = MaterialTheme.typography.labelSmall,
                                color = CadColors.Gold,
                            )
                            Text(
                                dateTxt,
                                style = MaterialTheme.typography.labelSmall,
                                color = CadColors.TextMuted,
                            )
                        }
                        IconButton(
                            onClick = { deleteCandidateId = proj.id },
                            modifier = Modifier.testTag("delete_project_${proj.id}"),
                        ) {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = "মুছে ফেলুন",
                                tint = CadColors.TextMuted,
                            )
                        }
                    }
                }
            }
        }

        // মান-টিপস কার্ড
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = CadColors.Surface,
            border = BorderStroke(0.8.dp, CadColors.Border),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    Icons.Outlined.Info,
                    contentDescription = null,
                    tint = CadColors.Cyan,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    "ভালো ফলের জন্য পরিষ্কার স্ক্যান (৩০০–৪০০ DPI) দিন। মাপ নকশার স্কেল থেকে নেওয়া—আইনি জরিপ নয়।",
                    style = MaterialTheme.typography.bodySmall,
                    color = CadColors.TextSecondary,
                )
            }
        }

        Spacer(Modifier.height(8.dp))
    }

    deleteCandidateId?.let { id ->
        AlertDialog(
            onDismissRequest = { deleteCandidateId = null },
            containerColor = CadColors.Surface,
            title = { Text("সংরক্ষিত নকশা মুছবেন?", color = CadColors.TextPrimary) },
            text = { Text("এই ডিজিটাল নকশার সংরক্ষিত কপি ফোন থেকে মুছে যাবে।", color = CadColors.TextSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteProject(id)
                        deleteCandidateId = null
                    },
                ) { Text("মুছুন", color = CadColors.Coral, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidateId = null }) { Text("বাতিল") }
            },
        )
    }
}

@Composable
private fun PresetCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) CadColors.GoldSoft else CadColors.Surface,
        border = BorderStroke(
            if (selected) 1.4.dp else 1.dp,
            if (selected) CadColors.Gold else CadColors.Border,
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (selected) CadColors.Gold else CadColors.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(if (selected) CadColors.Gold else Color.Transparent)
                        .border(
                            1.4.dp,
                            if (selected) CadColors.Gold else CadColors.TextMuted,
                            CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(CadColors.OnGold),
                        )
                    }
                }
            }
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) CadColors.Gold else CadColors.TextPrimary,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = CadColors.TextSecondary,
                lineHeight = 14.sp,
            )
        }
    }
}

/** বাঁ পাশে পুরোনো কাগজের স্ক্যান এবং ডান পাশে ডার্ক CAD ভেক্টর আউটপুটের দৃশ্যমান প্রিভিউ */
@Composable
private fun ScanToCadHeroCanvas(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val splitX = w * 0.48f

        // বাঁ পাশ: পুরোনো মৌজা কাগজ
        clipRect(left = 0f, top = 0f, right = splitX, bottom = h) {
            drawRect(
                brush = Brush.linearGradient(
                    listOf(Color(0xFFDCC9A4), Color(0xFFC9B288)),
                ),
            )
            // সূক্ষ্ম কাগজের ভাঁজ/টোন
            drawRect(Color(0x185B4326), topLeft = Offset(0f, h * 0.48f), size = androidx.compose.ui.geometry.Size(w, 3f))
            drawRect(Color(0x125B4326), topLeft = Offset(w * 0.25f, 0f), size = androidx.compose.ui.geometry.Size(2f, h))
            drawHeroPlots(
                w = w,
                h = h,
                strokeColor = Color(0xCC2C2318),
                textColor = Color(0xCC2C2318),
                areaColor = Color.Transparent,
                strokePx = 2.6f,
                showArea = false,
            )
        }

        // ডান পাশ: ডার্ক CAD ভেক্টর
        clipRect(left = splitX, top = 0f, right = w, bottom = h) {
            drawRect(Color(0xFF05070B))
            // সূক্ষ্ম CAD গ্রিড
            val step = 28f
            var gx = splitX
            while (gx < w) {
                drawLine(Color(0x14FFFFFF), Offset(gx, 0f), Offset(gx, h), 1f)
                gx += step
            }
            var gy = 0f
            while (gy < h) {
                drawLine(Color(0x14FFFFFF), Offset(splitX, gy), Offset(w, gy), 1f)
                gy += step
            }
            drawHeroPlots(
                w = w,
                h = h,
                strokeColor = CadColors.Gold,
                textColor = Color(0xFFFFE58F),
                areaColor = CadColors.Emerald.copy(alpha = 0.85f),
                strokePx = 3f,
                showArea = true,
            )
        }

        // মাঝখানের বিভাজক রেখা ও বৃত্তাকার পয়েন্ট
        drawLine(
            color = CadColors.Gold,
            start = Offset(splitX, 0f),
            end = Offset(splitX, h),
            strokeWidth = 3f,
            cap = StrokeCap.Round,
        )
        drawCircle(CadColors.Gold, radius = 14f, center = Offset(splitX, h * 0.5f))
        drawCircle(CadColors.OnGold, radius = 6f, center = Offset(splitX, h * 0.5f))
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHeroPlots(
    w: Float,
    h: Float,
    strokeColor: Color,
    textColor: Color,
    areaColor: Color,
    strokePx: Float,
    showArea: Boolean,
) {
    val plots = listOf(
        Triple("৪১২", Offset(0.14f, 0.28f), listOf(Offset(0.02f, 0.08f), Offset(0.28f, 0.06f), Offset(0.30f, 0.45f), Offset(0.03f, 0.50f))),
        Triple("৪১৩", Offset(0.38f, 0.26f), listOf(Offset(0.28f, 0.06f), Offset(0.55f, 0.09f), Offset(0.52f, 0.48f), Offset(0.30f, 0.45f))),
        Triple("৪১৪", Offset(0.67f, 0.27f), listOf(Offset(0.55f, 0.09f), Offset(0.84f, 0.04f), Offset(0.86f, 0.44f), Offset(0.52f, 0.48f))),
        Triple("৪১৫", Offset(0.92f, 0.26f), listOf(Offset(0.84f, 0.04f), Offset(1.02f, 0.08f), Offset(1.02f, 0.46f), Offset(0.86f, 0.44f))),
        Triple("৪১৬", Offset(0.18f, 0.68f), listOf(Offset(0.03f, 0.50f), Offset(0.34f, 0.46f), Offset(0.36f, 0.90f), Offset(0.04f, 0.92f))),
        Triple("৪১৭", Offset(0.45f, 0.68f), listOf(Offset(0.34f, 0.46f), Offset(0.60f, 0.48f), Offset(0.58f, 0.92f), Offset(0.36f, 0.90f))),
        Triple("৪১৮", Offset(0.75f, 0.67f), listOf(Offset(0.60f, 0.48f), Offset(0.96f, 0.45f), Offset(0.94f, 0.90f), Offset(0.58f, 0.92f))),
    )
    val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = textColor.toArgb()
        textSize = h * 0.085f
        textAlign = android.graphics.Paint.Align.CENTER
        isFakeBoldText = true
    }
    val subPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = areaColor.toArgb()
        textSize = h * 0.055f
        textAlign = android.graphics.Paint.Align.CENTER
    }
    plots.forEachIndexed { idx, (dag, center, pts) ->
        val path = Path()
        pts.forEachIndexed { i, p ->
            val x = p.x * w
            val y = p.y * h
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, strokeColor, style = Stroke(width = strokePx))
        drawContext.canvas.nativeCanvas.drawText(dag, center.x * w, center.y * h, labelPaint)
        if (showArea && idx >= 2) {
            drawContext.canvas.nativeCanvas.drawText(
                listOf("১২.৪", "১৯.২", "৮.৭", "১৫.৩", "২৪.৮", "১৭.৫", "৩০.১")[idx] + " শতক",
                center.x * w,
                center.y * h + h * 0.075f,
                subPaint,
            )
        }
    }
}
