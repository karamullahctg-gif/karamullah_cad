package com.example.ui.digitize

import android.text.format.DateFormat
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
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.example.model.toBengaliDigits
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
 * Light Pantagraph-style empty canvas card shown directly inside the Map Digitize
 * workspace before a Mouza sheet (PDF / JPG / PNG / TIFF) is loaded.
 */
@Composable
internal fun MapDigitizeEmptyCanvasOverlay(
    isLoadingFile: Boolean,
    errorMessage: String?,
    historyCount: Int,
    onPickFile: () -> Unit,
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PureWhite),
        contentAlignment = Alignment.Center,
    ) {
        // Matching Pantagraph / Auto Dag golden drafting crosshair lines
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
                        if (isLoadingFile) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(26.dp),
                                strokeWidth = 2.5.dp,
                                color = SurveyNavy,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.GridOn,
                                contentDescription = null,
                                tint = SurveyNavy,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                }

                Text(
                    text = if (isLoadingFile) "নকশা খোলা হচ্ছে..." else "মৌজা নকশা নির্বাচন করুন",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                    ),
                    color = SurveyNavy,
                    textAlign = TextAlign.Center,
                )

                Text(
                    text = if (isLoadingFile) {
                        "অনুগ্রহ করে কিছুক্ষণ অপেক্ষা করুন, ফাইল প্রস্তুত হচ্ছে।"
                    } else {
                        "হাতে আঁকা ছাড়াই পুরো মৌজা নকশা ডিজিটাল CAD/DXF ও PDF বানাতে নকশা (PDF বা পরিষ্কার ছবি) আপলোড করুন।"
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
                    color = MutedText,
                    textAlign = TextAlign.Center,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("PDF", "JPG", "PNG", "TIFF").forEach { fmt ->
                        Surface(
                            color = SoftCanvasTint,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, SubtleBorder),
                        ) {
                            Text(
                                text = fmt,
                                color = SurveyNavy,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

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
                    onClick = onPickFile,
                    enabled = !isLoadingFile,
                    colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 48.dp)
                        .testTag("digitize_open_file_card"),
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("PDF / ছবি নিন", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }

                if (historyCount > 0) {
                    TextButton(
                        onClick = onOpenHistory,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("digitize_empty_history_link"),
                    ) {
                        Icon(Icons.Filled.History, contentDescription = null, tint = MapGreen, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "সংরক্ষিত হিস্ট্রি দেখুন (${toBengaliDigits(historyCount)}টি)",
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
 * Light searchable bottom sheet containing saved Map Digitize sessions, opened
 * directly from the top History icon (unified with Pantagraph & Auto Dag).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MapDigitizeHistorySheet(
    entries: List<DigitizeHistoryEntry>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onOpenHistory: (DigitizeHistoryEntry) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pendingDeleteEntry by remember { mutableStateOf<DigitizeHistoryEntry?>(null) }

    val filtered = remember(entries, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) entries
        else entries.filter { it.fileName.lowercase().contains(q) }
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
                        text = "সংরক্ষিত ডিজিটালাইজেশন",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = SurveyNavy,
                    )
                    Text(
                        text = "${toBengaliDigits(filtered.size)}টি সংরক্ষিত নকশা",
                        fontSize = 11.5.sp,
                        color = MutedText,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "বন্ধ করুন", tint = MutedText)
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("ফাইলের নাম খুঁজুন...", fontSize = 13.5.sp, color = MutedText) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = SurveyNavy) },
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
                    .testTag("digitize_history_search"),
            )

            HorizontalDivider(color = SubtleBorder)

            if (filtered.isEmpty()) {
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
                        text = "কোনো সংরক্ষিত সেশন পাওয়া যায়নি",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = BodyInk,
                    )
                    Text(
                        text = "নকশা ডিজিটালাইজড করার পর উপরের সেভ আইকনে ট্যাপ করে সংরক্ষণ করুন।",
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
                    items(filtered, key = { it.id }) { entry ->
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
                                .clickable { onOpenHistory(entry) },
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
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
                                            imageVector = if (entry.isPdf) Icons.Filled.PictureAsPdf else Icons.Filled.Image,
                                            contentDescription = null,
                                            tint = MapGreen,
                                            modifier = Modifier.size(21.dp),
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = entry.fileName.substringBeforeLast('.'),
                                        color = BodyInk,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${toBengaliDigits(entry.plotCount)}টি প্লট • ${MapDigitizeFormatter.formatDecimal(entry.totalDecimal)} শতক",
                                        color = MapGreen,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.5.sp,
                                    )
                                    Text(
                                        text = dateLabel,
                                        color = MutedText,
                                        fontSize = 10.5.sp,
                                    )
                                }
                                IconButton(onClick = { pendingDeleteEntry = entry }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "সেশন মুছুন", tint = MutedText)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDeleteEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDeleteEntry = null },
            containerColor = PureWhite,
            title = { Text("সংরক্ষিত সেশন মুছবেন?", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
            text = {
                Text(
                    "“${entry.fileName.substringBeforeLast('.')}” (${toBengaliDigits(entry.plotCount)}টি প্লট) তালিকা ও ক্যাশ ফাইল থেকে স্থায়ীভাবে মুছে যাবে।",
                    fontSize = 13.sp,
                    color = BodyInk,
                )
            },
            dismissButton = { TextButton(onClick = { pendingDeleteEntry = null }) { Text("বাতিল") } },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteHistory(entry.id)
                        pendingDeleteEntry = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MapRed),
                ) { Text("মুছুন") }
            },
        )
    }
}

@Composable
internal fun MapDigitizeBetaDialog(
    onAcceptAndPick: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var checked by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PureWhite,
        icon = {
            Icon(
                imageVector = Icons.Filled.WarningAmber,
                contentDescription = null,
                tint = Color(0xFFD97706),
            )
        },
        title = {
            Text("পরীক্ষামূলক ফিচার (Beta)", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = SurveyNavy)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "পুরো মৌজা নকশার স্বয়ংক্রিয় ডিজিটালাইজেশন ছবির পরিচ্ছন্নতার ওপর নির্ভর করে। চূড়ান্ত হিসাব বা DXF ব্যবহারের আগে মূল স্ক্যানের সাথে মিলিয়ে অবশ্যই যাচাই করে নিন।",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = BodyInk,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { checked = !checked },
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = { checked = it },
                        colors = CheckboxDefaults.colors(checkedColor = SurveyNavy),
                    )
                    Text("আর দেখাবেন না", fontSize = 13.sp, color = BodyInk)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("বাতিল") } },
        confirmButton = {
            Button(
                onClick = { onAcceptAndPick(checked) },
                colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                modifier = Modifier.testTag("digitize_beta_confirm"),
            ) {
                Text("বুঝেছি, নকশা খুলুন")
            }
        },
    )
}
