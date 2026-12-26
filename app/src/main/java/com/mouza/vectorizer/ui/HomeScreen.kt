package com.mouza.vectorizer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mouza.vectorizer.MainViewModel
import com.mouza.vectorizer.UiState
import com.mouza.vectorizer.core.PipelineConfig
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.ui.theme.CadColors
import java.util.Locale

/**
 * প্যান্টাগ্রাফের EmptyMapSlotCard-এর আদলে মৌজা নকশা ওপেন করার পরিষ্কার শুরুর স্ক্রিন।
 */
@Composable
fun HomeScreen(
    vm: MainViewModel,
    err: UiState.Error?,
    selectedScaleLabel: String,
    selectedPreset: PipelineConfig,
    onPick: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    val savedProjects by vm.savedProjects.collectAsState()
    val presetLabel = when {
        selectedPreset === PipelineConfig.HASIMPUR_SHEET_7 -> "হাশিমপুর-৭"
        selectedPreset === PipelineConfig.GENERAL -> "সাধারণ পাতা"
        else -> "CS/RS সিট"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CadColors.SoftCanvasTint),
    ) {
        // হালকা সার্ভে গ্রিড ব্যাকগ্রাউন্ড (প্যান্টাগ্রাফ ক্যানভাসের অনুভূতি)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 28.dp.toPx()
            val gridColor = Color(0xFFE3EAF4)
            var x = 0f
            while (x < size.width) {
                drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                y += step
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        ) {
            // ত্রুটি বার্তা (যদি থাকে)
            if (err != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = CadColors.CoralSoft,
                    border = BorderStroke(1.dp, CadColors.Coral.copy(alpha = 0.45f)),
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
                            color = CadColors.Coral,
                        )
                    }
                }
            }

            // প্যান্টাগ্রাফের মতো ভাসমান EmptyMapSlotCard
            Surface(
                color = CadColors.PureWhite,
                shape = RoundedCornerShape(22.dp),
                shadowElevation = 4.dp,
                border = BorderStroke(1.dp, CadColors.InfoBannerBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 440.dp),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        color = CadColors.InfoBannerBg,
                        shape = CircleShape,
                        modifier = Modifier.size(64.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.UploadFile,
                                contentDescription = null,
                                tint = CadColors.Navy,
                                modifier = Modifier.size(32.dp),
                            )
                        }
                    }

                    Text(
                        text = "মৌজা নকশা নির্বাচন করুন",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                        ),
                        color = CadColors.Navy,
                        textAlign = TextAlign.Center,
                    )

                    Text(
                        text = "সীমানা রেখা, প্লট ও বাংলা দাগ নম্বর স্বয়ংক্রিয়ভাবে বের করে মাপ ও CAD ফাইল তৈরি করতে PDF বা পরিষ্কার স্ক্যান ছবি দিন।",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
                        color = CadColors.TextSecondary,
                        textAlign = TextAlign.Center,
                    )

                    // বর্তমান স্কেল ও লেআউট সারাংশ ব্যাজ
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            color = CadColors.InfoBannerBg,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(0.8.dp, CadColors.InfoBannerBorder),
                        ) {
                            Text(
                                text = "স্কেল: $selectedScaleLabel",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                                color = CadColors.Navy,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                        Surface(
                            color = CadColors.EmeraldSoft,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(0.8.dp, CadColors.EmeraldBorder),
                        ) {
                            Text(
                                text = presetLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                                color = CadColors.Emerald,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }

                    Spacer(Modifier.height(2.dp))

                    // প্রধান বাটন: PDF / ছবি নিন
                    Button(
                        onClick = onPick,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CadColors.Navy,
                            contentColor = CadColors.PureWhite,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 13.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("pick_map_button"),
                    ) {
                        Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "PDF / ছবি নিন",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        )
                    }

                    if (savedProjects.isNotEmpty()) {
                        OutlinedButton(
                            onClick = onOpenHistory,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, CadColors.InfoBannerBorder),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CadColors.Navy),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 11.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("open_saved_projects_button"),
                        ) {
                            Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "আগের নকশা খুলুন (${BanglaDigits.toBn(savedProjects.size.toString())})",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                    }

                    Text(
                        text = "অফলাইন AI + OpenCV · DXF · PDF · SVG · CSV",
                        style = MaterialTheme.typography.labelSmall,
                        color = CadColors.TextMuted,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            // সাম্প্রতিক সেভ করা ২টি প্রজেক্ট (দ্রুত খোলার জন্য)
            if (savedProjects.isNotEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 440.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "সাম্প্রতিক নকশা",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = CadColors.TextSecondary,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    savedProjects.take(2).forEach { proj ->
                        Surface(
                            color = CadColors.PureWhite,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, CadColors.Border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { vm.loadProject(proj.id) }
                                .testTag("saved_project_${proj.id}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    color = CadColors.InfoBannerBg,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.size(38.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Outlined.Map, contentDescription = proj.name, tint = CadColors.Navy, modifier = Modifier.size(20.dp))
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        proj.name,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = CadColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${BanglaDigits.toBn(proj.plotCount.toString())}টি প্লট · ${BanglaDigits.toBn(String.format(Locale.US, "%,.1f", proj.totalDecimal))} শতক",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CadColors.Emerald,
                                    )
                                }
                                Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = CadColors.Navy)
                            }
                        }
                    }
                }
            }
        }
    }
}
