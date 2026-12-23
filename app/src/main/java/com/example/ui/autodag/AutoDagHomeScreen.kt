package com.example.ui.autodag

import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BodyInk
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import java.util.Date

/**
 * Pantagraph-style empty canvas overlay displayed directly inside the Auto Dag workspace
 * before a Mouza sheet (PDF / TIFF / image) is loaded.
 */
@Composable
internal fun AutoDagEmptyCanvasOverlay(
    isLoading: Boolean,
    errorMessage: String?,
    historyCount: Int,
    onPickAnyDocument: () -> Unit,
    onPickPdf: () -> Unit,
    onPickImageOrTiff: () -> Unit,
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PureWhite),
        contentAlignment = Alignment.Center,
    ) {
        // Subtle Pantagraph-style drafting crosshair background
        Canvas(modifier = Modifier.fillMaxSize()) {
            val crossColor = Color(0xFFD4A017).copy(alpha = 0.72f)
            val strokePx = 2.8.dp.toPx()
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            drawLine(crossColor, Offset(cx, 0f), Offset(cx, size.height), strokeWidth = strokePx)
            drawLine(crossColor, Offset(0f, cy), Offset(size.width, cy), strokeWidth = strokePx)
        }

        Surface(
            color = PureWhite,
            shape = RoundedCornerShape(22.dp),
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, InfoBannerBorder),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 380.dp)
                .padding(horizontal = 24.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    color = InfoBannerBg,
                    shape = CircleShape,
                    modifier = Modifier.size(58.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(26.dp),
                                strokeWidth = 2.5.dp,
                                color = SurveyNavy,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.UploadFile,
                                contentDescription = null,
                                tint = SurveyNavy,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                }

                Text(
                    text = if (isLoading) "নকশা লোড হচ্ছে..." else "মৌজা নকশা নির্বাচন করুন",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                    ),
                    color = SurveyNavy,
                    textAlign = TextAlign.Center,
                )

                Text(
                    text = if (isLoading) {
                        "অনুগ্রহ করে কিছুক্ষণ অপেক্ষা করুন, ফাইল প্রস্তুত হচ্ছে।"
                    } else {
                        "শুরু করতে আপনার মৌজা নকশা (PDF, TIFF বা পরিষ্কার ছবি) আপলোড করুন।"
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
                    color = MutedText,
                    textAlign = TextAlign.Center,
                )

                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        color = Color(0xFFFFEBEE),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MapRed.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = errorMessage,
                            color = MapRed,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }

                Button(
                    onClick = onPickAnyDocument,
                    enabled = !isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 48.dp)
                        .testTag("autodag_empty_pick_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.UploadFile,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "PDF / ছবি নিন",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        color = SoftCanvasTint,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, SubtleBorder),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !isLoading, onClick = onPickPdf)
                            .testTag("autodag_pick_pdf_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = MapGreen, modifier = Modifier.size(15.dp))
                            Text("PDF", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = BodyInk)
                        }
                    }

                    Surface(
                        color = SoftCanvasTint,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, SubtleBorder),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !isLoading, onClick = onPickImageOrTiff)
                            .testTag("autodag_pick_image_tiff_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Filled.Image, contentDescription = null, tint = SurveyNavy, modifier = Modifier.size(15.dp))
                            Text("ছবি / TIFF", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = BodyInk)
                        }
                    }
                }

                if (historyCount > 0) {
                    TextButton(
                        onClick = onOpenHistory,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("autodag_empty_history_link"),
                    ) {
                        Icon(Icons.Filled.History, contentDescription = null, tint = MapGreen, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "সংরক্ষিত হিস্ট্রি দেখুন (${AutoDagFormatter.formatNumber(historyCount)}টি)",
                            color = MapGreen,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Searchable bottom sheet containing saved Auto Dag sessions & history,
 * opened directly from the top History icon (matching Pantagraph workflow).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AutoDagHistorySheet(
    entries: List<AutoDagHistoryEntry>,
    searchQuery: String,
    areaUnit: AutoDagAreaUnit,
    onSearchChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenEntry: (AutoDagHistoryEntry) -> Unit,
    onDeleteEntry: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val filteredHistory = remember(entries, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) entries
        else entries.filter { e ->
            e.title.lowercase().contains(q) ||
                e.mouzaName.lowercase().contains(q) ||
                e.ownerName.lowercase().contains(q) ||
                e.sourceDisplayName.lowercase().contains(q)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PureWhite,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = InfoBannerBg,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.History, contentDescription = null, tint = SurveyNavy, modifier = Modifier.size(21.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "সংরক্ষিত দাগ ও হিস্ট্রি",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = SurveyNavy,
                    )
                    Text(
                        text = "${AutoDagFormatter.formatNumber(filteredHistory.size)}টি সংরক্ষিত নকশা",
                        fontSize = 11.5.sp,
                        color = MutedText,
                    )
                }
                IconButton(
                    onClick = {
                        onRefresh()
                        Toast.makeText(context, "হিস্ট্রি হালনাগাদ হয়েছে", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.testTag("autodag_refresh_history"),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "হিস্ট্রি রিফ্রেশ", tint = SurveyNavy)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "বন্ধ করুন", tint = MutedText)
                }
            }

            OutlinedTextField(
                value = searchQuery,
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
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Outlined.Close, contentDescription = "মুছুন", tint = MutedText)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = SoftCanvasTint,
                    unfocusedContainerColor = SoftCanvasTint,
                    focusedBorderColor = SurveyNavy,
                    unfocusedBorderColor = SubtleBorder,
                    focusedTextColor = BodyInk,
                    unfocusedTextColor = BodyInk,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("autodag_history_search"),
            )

            HorizontalDivider(color = SubtleBorder)

            if (filteredHistory.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp, horizontal = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = null,
                        tint = MutedText.copy(alpha = 0.55f),
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        text = "কোনো সংরক্ষিত নকশা পাওয়া যায়নি",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = BodyInk,
                    )
                    Text(
                        text = "নকশা লোড করে দাগ চিহ্নিত করার পর মেনু থেকে হিস্ট্রিতে সংরক্ষণ করতে পারবেন।",
                        fontSize = 12.sp,
                        color = MutedText,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    items(filteredHistory, key = { it.id }) { entry ->
                        AutoDagHistoryCard(
                            entry = entry,
                            areaUnit = areaUnit,
                            onOpen = { onOpenEntry(entry) },
                            onDelete = { onDeleteEntry(entry.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoDagHistoryCard(
    entry: AutoDagHistoryEntry,
    areaUnit: AutoDagAreaUnit,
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
                    text = "${AutoDagFormatter.formatNumber(entry.plotCount)}টি দাগ • ${AutoDagFormatter.formatArea(entry.totalDecimal * 435.6, areaUnit)} • $dateLabel",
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
