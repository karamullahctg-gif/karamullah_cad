package com.example.ui.autodag

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BodyInk
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.InfoBannerText
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapBlueSoftBg
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenBorder
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import com.example.ui.theme.SurveyNavyDark
import com.example.ui.theme.SurveyNavyLight
import java.util.Date

@Composable
internal fun AutoDagHomeScreen(
    state: AutoDagUiState,
    onBackToHub: () -> Unit,
    onPickPdf: () -> Unit,
    onPickImageOrTiff: () -> Unit,
    onPickAnyDocument: () -> Unit,
    onResumeActive: () -> Unit,
    onSearchChange: (String) -> Unit,
    onRefreshHistory: () -> Unit,
    onOpenHistory: (AutoDagHistoryEntry) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onOpenGuide: () -> Unit,
) {
    BackHandler(onBack = onBackToHub)

    val filteredHistory = remember(state.historyEntries, state.historySearchQuery) {
        val q = state.historySearchQuery.trim().lowercase()
        if (q.isEmpty()) state.historyEntries
        else state.historyEntries.filter { e ->
            e.title.lowercase().contains(q) ||
                e.mouzaName.lowercase().contains(q) ||
                e.ownerName.lowercase().contains(q) ||
                e.sourceDisplayName.lowercase().contains(q)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SoftCanvasTint)
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // SurveyNavy Hero Header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(listOf(SurveyNavyDark, SurveyNavy, SurveyNavyLight))
                )
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val step = 28.dp.toPx()
                val g = Color.White.copy(alpha = 0.05f)
                var x = 0f
                while (x < size.width) {
                    drawLine(g, Offset(x, 0f), Offset(x, size.height), 1f)
                    x += step
                }
                var y = 0f
                while (y < size.height) {
                    drawLine(g, Offset(0f, y), Offset(size.width, y), 1f)
                    y += step
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBackToHub,
                    modifier = Modifier.testTag("autodag_home_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "হোমে ফিরে যান",
                        tint = PureWhite,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "নকশায় অটো দাগ",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                            ),
                            color = PureWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Surface(
                            color = MapGreen,
                            shape = RoundedCornerShape(50),
                        ) {
                            Text(
                                text = "Auto",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                ),
                                color = PureWhite,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = "ছবি, PDF বা TIFF থেকে এক ট্যাপে দাগ ও শতক পরিমাপ",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = PureWhite.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onRefreshHistory,
                    modifier = Modifier.testTag("autodag_refresh_history"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "হিস্ট্রি রিফ্রেশ",
                        tint = PureWhite,
                    )
                }
                IconButton(
                    onClick = onBackToHub,
                    modifier = Modifier.testTag("autodag_home_icon_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Home,
                        contentDescription = "হোম ড্যাশবোর্ড",
                        tint = PureWhite,
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 720.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Search bar for saved maps & history
            item {
                OutlinedTextField(
                    value = state.historySearchQuery,
                    onValueChange = onSearchChange,
                    placeholder = {
                        Text(
                            text = "মালিক, মৌজা বা ফাইলের নাম খুঁজুন...",
                            fontSize = 13.5.sp,
                            color = MutedText,
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Filled.Search, contentDescription = null, tint = SurveyNavy)
                    },
                    trailingIcon = {
                        if (state.historySearchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Outlined.Close, contentDescription = "মুছুন", tint = MutedText)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = PureWhite,
                        unfocusedContainerColor = PureWhite,
                        focusedBorderColor = SurveyNavy,
                        unfocusedBorderColor = SubtleBorder,
                        focusedTextColor = BodyInk,
                        unfocusedTextColor = BodyInk,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("autodag_history_search"),
                )
            }

            // Emerald Hero Card: Load from Folder / Gallery (Image / PDF / TIFF)
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    shadowElevation = 3.dp,
                    border = BorderStroke(1.dp, MapGreenBorder),
                    color = PureWhite,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    listOf(MapGreenSoftBg, Color(0xFFF3FBF8), PureWhite)
                                )
                            )
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                color = MapGreen,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.size(50.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.AutoFixHigh,
                                        contentDescription = null,
                                        tint = PureWhite,
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "ফোল্ডার / গ্যালারি থেকে নকশা লোড",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.5.sp,
                                    ),
                                    color = SurveyNavy,
                                )
                                Text(
                                    text = "JPG, PNG, PDF বা উচ্চ-রেজুলেশন TIFF ফাইল সমর্থিত",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                    color = MutedText,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                color = MapGreen,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = onPickPdf)
                                    .testTag("autodag_pick_pdf_button"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = PureWhite, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("PDF নিন", color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                }
                            }
                            Surface(
                                color = SurveyNavy,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = onPickImageOrTiff)
                                    .testTag("autodag_pick_image_tiff_button"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Icon(Icons.Filled.Image, contentDescription = null, tint = PureWhite, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("ছবি / TIFF", color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                }
                            }
                        }

                        Surface(
                            color = PureWhite,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MapGreenBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onPickAnyDocument)
                                .testTag("autodag_pick_folder_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = MapGreen, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "ফাইল ম্যানেজার থেকে নকশা বাছাই করুন (PDF / TIFF / ছবি)",
                                    color = MapGreen,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // Resume active sheet card if one is currently loaded
            if (state.sourceBitmap != null) {
                item {
                    Surface(
                        color = MapBlueSoftBg,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MapBlue.copy(alpha = 0.3f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onResumeActive)
                            .testTag("autodag_resume_active_card"),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Filled.Description, contentDescription = null, tint = MapBlue, modifier = Modifier.size(22.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "চলমান নকশায় ফিরে যান: ${state.sessionTitle}",
                                    color = SurveyNavy,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${AutoDagFormatter.formatNumber(state.plots.size)}টি দাগ • মোট ${AutoDagFormatter.formatDecimal(state.totalDecimal)} শতক",
                                    color = MutedText,
                                    fontSize = 12.sp,
                                )
                            }
                            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MapBlue)
                        }
                    }
                }
            }

            // Loading indicator
            if (state.isLoading) {
                item {
                    Surface(
                        color = PureWhite,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, SubtleBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp, color = MapGreen)
                            Text("নকশা ফাইল লোড হচ্ছে, অনুগ্রহ করে অপেক্ষা করুন...", fontSize = 13.sp, color = BodyInk)
                        }
                    }
                }
            }

            // Error notice
            state.errorMessage?.let { err ->
                item {
                    Surface(
                        color = Color(0xFFFFEBEE),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MapRed.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(err, color = MapRed, fontSize = 12.5.sp, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            // Quick Guide / Tutorial Card
            item {
                Surface(
                    color = InfoBannerBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, InfoBannerBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenGuide)
                        .testTag("autodag_guide_card"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            color = SurveyNavy,
                            shape = CircleShape,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = PureWhite, modifier = Modifier.size(18.dp))
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "অটো নকশা পরিমাপ ব্যবহারের নির্দেশিকা",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                color = InfoBannerText,
                            )
                            Text(
                                text = "স্কেল সেট, ফিল্টার, বর্ডার থ্রেশহোল্ড ও দাগ বন্টন নিয়ম দেখুন",
                                fontSize = 12.sp,
                                color = MutedText,
                            )
                        }
                        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = SurveyNavy)
                    }
                }
            }

            // Saved history section header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Filled.History, contentDescription = null, tint = SurveyNavy, modifier = Modifier.size(19.dp))
                        Text(
                            text = "সংরক্ষিত দাগ ও পরিমাপ হিস্ট্রি",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                            ),
                            color = SurveyNavy,
                        )
                    }
                    Text(
                        text = "${AutoDagFormatter.formatNumber(filteredHistory.size)}টি",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MutedText,
                    )
                }
            }

            if (filteredHistory.isEmpty()) {
                item {
                    Surface(
                        color = PureWhite,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, SubtleBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 26.dp, horizontal = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Filled.History, contentDescription = null, tint = MutedText.copy(alpha = 0.6f), modifier = Modifier.size(34.dp))
                            Text(
                                text = "কোনো সংরক্ষিত ম্যাপ পাওয়া যায়নি",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = BodyInk,
                            )
                            Text(
                                text = "উপরের বাটন থেকে PDF, ছবি বা TIFF নকশা লোড করে দাগ চিহ্নিত ও সংরক্ষণ করুন।",
                                fontSize = 12.sp,
                                color = MutedText,
                            )
                        }
                    }
                }
            } else {
                items(filteredHistory, key = { it.id }) { entry ->
                    AutoDagHistoryCard(
                        entry = entry,
                        onOpen = { onOpenHistory(entry) },
                        onDelete = { onDeleteHistory(entry.id) },
                    )
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun AutoDagHistoryCard(
    entry: AutoDagHistoryEntry,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val dateLabel = remember(entry.timestampMillis) {
        DateFormat.format("dd MMM yyyy, hh:mm a", Date(entry.timestampMillis)).toString()
    }
    Surface(
        color = PureWhite,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpen),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                color = MapGreenSoftBg,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (entry.sourceMimeType == "application/pdf") Icons.Filled.PictureAsPdf else Icons.Filled.Image,
                        contentDescription = null,
                        tint = MapGreen,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = entry.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = BodyInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = buildList {
                    if (entry.mouzaName.isNotBlank()) add("মৌজা: ${entry.mouzaName}")
                    if (entry.ownerName.isNotBlank()) add("মালিক: ${entry.ownerName}")
                }.joinToString(" • ").ifBlank { entry.sourceDisplayName }
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = MutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${AutoDagFormatter.formatNumber(entry.plotCount)}টি দাগ • ${AutoDagFormatter.formatDecimal(entry.totalDecimal)} শতক • $dateLabel",
                    fontSize = 11.sp,
                    color = MapGreen,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = "হিস্ট্রি মুছুন",
                    tint = MutedText,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
