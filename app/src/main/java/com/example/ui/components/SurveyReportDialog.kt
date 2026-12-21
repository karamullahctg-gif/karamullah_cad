package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.GeneratedReportResult
import com.example.data.ReportViewScope
import com.example.data.SurveyReportMetadata
import com.example.ui.theme.MapGreen
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SurveyNavy

@Composable
fun SurveyReportPreviewDialog(
    scope: ReportViewScope,
    hasCropRegion: Boolean,
    metadata: SurveyReportMetadata,
    reportResult: GeneratedReportResult?,
    isGenerating: Boolean,
    onScopeChange: (ReportViewScope) -> Unit,
    onSaveMetadata: (SurveyReportMetadata) -> Unit,
    onDownloadClick: () -> Unit,
    onWhatsAppShareClick: () -> Unit,
    onPrintClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    var showEditDialog by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF162436)),
        ) {
            // Top Navy Action Bar
            Surface(
                color = SurveyNavy,
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("report_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "বন্ধ করুন",
                            tint = PureWhite,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "প্যান্টাগ্রাফ প্রতিবেদন (A4)",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.5.sp,
                            ),
                            color = PureWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = scope.badgeBn,
                            style = MaterialTheme.typography.bodySmall,
                            color = PureWhite.copy(alpha = 0.78f),
                            maxLines = 1,
                        )
                    }
                    IconButton(
                        onClick = { showEditDialog = true },
                        modifier = Modifier.testTag("report_edit_meta_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.EditNote,
                            contentDescription = "তথ্য সম্পাদনা করুন",
                            tint = PureWhite,
                        )
                    }
                    IconButton(
                        onClick = onPrintClick,
                        enabled = reportResult != null && !isGenerating,
                        modifier = Modifier.testTag("report_print_top_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Print,
                            contentDescription = "প্রিন্ট করুন",
                            tint = if (reportResult != null) PureWhite else PureWhite.copy(alpha = 0.4f),
                        )
                    }
                }
            }

            // View Scope Switcher Chips (Cropped / On-Screen Zoom / Full Map)
            Surface(
                color = Color(0xFF1F334D),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val scopes = buildList {
                        if (hasCropRegion) add(ReportViewScope.CROPPED)
                        add(ReportViewScope.VISIBLE_ZOOM)
                        add(ReportViewScope.FULL_MAP)
                    }
                    scopes.forEach { item ->
                        val active = scope == item
                        Surface(
                            color = if (active) Color(0xFFD98200) else Color(0xFF2D4463),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (active) Color(0xFFF5A623) else Color(0xFF426085),
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onScopeChange(item) }
                                .testTag("report_scope_${item.name}"),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
                            ) {
                                Text(
                                    text = item.labelBn,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 11.5.sp,
                                    ),
                                    color = PureWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // Live A4 Report Preview Canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                if (isGenerating || reportResult == null) {
                    Surface(
                        color = PureWhite,
                        shape = RoundedCornerShape(12.dp),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(595f / 842f),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            CircularProgressIndicator(color = SurveyNavy)
                            Spacer(modifier = Modifier.size(12.dp))
                            Text(
                                text = "A4 প্রতিবেদন তৈরি হচ্ছে...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SurveyNavy,
                            )
                        }
                    }
                } else {
                    Surface(
                        color = PureWhite,
                        shape = RoundedCornerShape(8.dp),
                        shadowElevation = 8.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Image(
                            bitmap = reportResult.previewBitmap.asImageBitmap(),
                            contentDescription = "A4 সার্ভে প্রতিবেদন প্রিভিউ",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // Bottom Sticky Output Bar: Download / Print / WhatsApp PDF
            Surface(
                color = SurveyNavy,
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = onDownloadClick,
                        enabled = reportResult != null && !isGenerating,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF284870),
                            contentColor = PureWhite,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("report_download_button"),
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("ডাউনলোড", maxLines = 1, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onPrintClick,
                        enabled = reportResult != null && !isGenerating,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF284870),
                            contentColor = PureWhite,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(0.9f)
                            .testTag("report_print_button"),
                    ) {
                        Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("প্রিন্ট", maxLines = 1, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onWhatsAppShareClick,
                        enabled = reportResult != null && !isGenerating,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MapGreen,
                            contentColor = PureWhite,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1.1f)
                            .testTag("report_whatsapp_button"),
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("WhatsApp", maxLines = 1, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showEditDialog) {
        EditReportMetadataDialog(
            initial = metadata,
            onSave = {
                showEditDialog = false
                onSaveMetadata(it)
            },
            onDismiss = { showEditDialog = false },
        )
    }
}

@Composable
private fun EditReportMetadataDialog(
    initial: SurveyReportMetadata,
    onSave: (SurveyReportMetadata) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(initial.headerTitle) }
    var mouza by remember { mutableStateOf(initial.mouza) }
    var jlNo by remember { mutableStateOf(initial.jlNo) }
    var upazila by remember { mutableStateOf(initial.upazila) }
    var district by remember { mutableStateOf(initial.district) }
    var remarks by remember { mutableStateOf(initial.remarks) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "প্রতিবেদনের তথ্য সম্পাদনা",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = SurveyNavy,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("শিরোনাম") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = mouza,
                    onValueChange = { mouza = it },
                    label = { Text("মৌজা") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = jlNo,
                    onValueChange = { jlNo = it },
                    label = { Text("জে এল নং") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = upazila,
                    onValueChange = { upazila = it },
                    label = { Text("উপজেলা / থানা") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = district,
                    onValueChange = { district = it },
                    label = { Text("জেলা") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = remarks,
                    onValueChange = { remarks = it },
                    label = { Text("সার্ভেয়ারের মন্তব্য") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        SurveyReportMetadata(
                            headerTitle = title.trim(),
                            mouza = mouza.trim(),
                            jlNo = jlNo.trim(),
                            upazila = upazila.trim(),
                            district = district.trim(),
                            remarks = remarks.trim(),
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
            ) {
                Text("সংরক্ষণ করুন")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("বাতিল")
            }
        },
    )
}
