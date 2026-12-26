package com.mouza.vectorizer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mouza.vectorizer.MainViewModel
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.ui.theme.CadColors
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Area Expert-এর মতো স্কেল প্রিসেট (৪", ৮", ১৬", ৩২", ৪৮", ৬৪" = ১ মাইল) ও কাস্টম স্কেল ডায়ালগ।
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ScaleSettingsSheet(
    vm: MainViewModel,
    onDismiss: () -> Unit,
) {
    val scaleState by vm.scale.collectAsState()
    val scanBmp by vm.scanPreview.collectAsState()
    var showTwoPoint by remember { mutableStateOf(false) }
    var feetPerInch by remember(scaleState.feetPerMapInch) { mutableStateOf(scaleState.feetPerMapInch) }
    var customRatio by remember(scaleState.feetPerMapInch) {
        mutableStateOf((scaleState.feetPerMapInch * 12.0).roundToInt().toString())
    }

    val presets = remember {
        listOf(
            "৪″ = ১ মাইল" to 1320.0,
            "৮″ = ১ মাইল" to 660.0,
            "১৬″ = ১ মাইল" to 330.0,
            "৩২″ = ১ মাইল" to 165.0,
            "৪৮″ = ১ মাইল" to 110.0,
            "৬৪″ = ১ মাইল" to 82.5,
        )
    }
    val ratio = (feetPerInch * 12.0).roundToInt()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = CadColors.Surface,
        contentColor = CadColors.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("নকশার স্কেল", style = MaterialTheme.typography.titleLarge, color = CadColors.TextPrimary)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = CadColors.GoldSoft,
                border = BorderStroke(0.8.dp, CadColors.Gold.copy(alpha = 0.5f)),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "এখন: ১ : ${BanglaDigits.toBn(ratio.toString())}  (১″ = ${BanglaDigits.toBn(String.format(Locale.US, "%.1f", feetPerInch))} ফুট)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = CadColors.Gold,
                    )
                    if (kotlin.math.abs(scaleState.calibration - 1.0) > 0.001) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "ক্যালিব্রেশন গুণক: ×${BanglaDigits.toBn(String.format(Locale.US, "%.4f", scaleState.calibration))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = CadColors.Emerald,
                            )
                            TextButton(onClick = { vm.resetCalibration() }) {
                                Text("রিসেট", color = CadColors.Coral)
                            }
                        }
                    }
                }
            }

            Text("মৌজা নকশার প্রচলিত স্কেল", style = MaterialTheme.typography.labelLarge, color = CadColors.TextSecondary)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                presets.forEach { (label, fpi) ->
                    val selected = kotlin.math.abs(feetPerInch - fpi) < 0.5
                    FilterChip(
                        selected = selected,
                        onClick = {
                            feetPerInch = fpi
                            customRatio = (fpi * 12.0).roundToInt().toString()
                        },
                        label = {
                            Text(
                                label,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CadColors.GoldSoft,
                            selectedLabelColor = CadColors.Gold,
                            containerColor = CadColors.SurfaceHigh,
                            labelColor = CadColors.TextPrimary,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = CadColors.Border,
                            selectedBorderColor = CadColors.Gold,
                        ),
                    )
                }
            }

            OutlinedTextField(
                value = customRatio,
                onValueChange = { txt ->
                    customRatio = txt
                    val parsed = BanglaDigits.toEn(txt).toDoubleOrNull()
                    if (parsed != null && parsed >= 100.0) {
                        feetPerInch = parsed / 12.0
                    }
                },
                label = { Text("নিজের স্কেল ফ্যাক্টর (যেমন 3960)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth().testTag("scale_ratio_input"),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CadColors.Gold,
                    unfocusedBorderColor = CadColors.Border,
                    focusedLabelColor = CadColors.Gold,
                ),
            )

            Text(
                "টিপস: কোনো একটি প্লটের বাহুর মাঠের আসল মাপ জানা থাকলে প্লট এডিটর বা নিচের ২-বিন্দু ক্যালিব্রেশন দিয়ে নিখুঁত স্কেল ঠিক করুন।",
                style = MaterialTheme.typography.bodySmall,
                color = CadColors.TextSecondary,
            )

            if (scanBmp != null && vm.workWidth() > 0) {
                OutlinedButton(
                    onClick = { showTwoPoint = true },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_two_point_scale_button"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CadColors.Navy.copy(alpha = 0.45f)),
                ) {
                    Icon(Icons.Outlined.Straighten, contentDescription = null, tint = CadColors.Navy, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("স্ক্যানে ২ বিন্দু ধরে স্কেল মেলান", color = CadColors.Navy, fontWeight = FontWeight.SemiBold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CadColors.Border),
                ) {
                    Text("বাতিল", color = CadColors.TextSecondary)
                }
                Button(
                    onClick = {
                        vm.setScale(feetPerInch)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1.3f).height(50.dp).testTag("scale_apply_button"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("সেট করুন", fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
    if (showTwoPoint) {
        TwoPointScaleDialog(vm = vm, onDismiss = { showTwoPoint = false })
    }
}

/**
 * নতুন মৌজা নকশা ওপেন হলে বাধ্যতামূলক স্কেল নির্বাচন উইন্ডো।
 * কোনো স্কেল নির্বাচন না করা পর্যন্ত এটি বন্ধ করা বা নকশায় প্রবেশ করা যাবে না।
 */
@Composable
fun ScaleGateDialog(
    docName: String,
    onConfirm: (Double) -> Unit,
) {
    var selectedFpi by remember { mutableStateOf<Double?>(null) }
    var customRatio by remember { mutableStateOf("") }

    val presets = remember {
        listOf(
            Triple("১৬″ = ১ মাইল", "CS / RS (সবচেয়ে বেশি)", 330.0),
            Triple("৩২″ = ১ মাইল", "বিস্তারিত নকশা", 165.0),
            Triple("৬৪″ = ১ মাইল", "শহর / ছোট দাগ", 82.5),
            Triple("৮″ = ১ মাইল", "বড় মৌজা", 660.0),
            Triple("৪৮″ = ১ মাইল", "বিশেষ নকশা", 110.0),
            Triple("৪″ = ১ মাইল", "খুব বড় এলাকা", 1320.0),
        )
    }

    Dialog(
        onDismissRequest = { /* স্কেল সিলেক্ট না করে বন্ধ করা যাবে না */ },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(22.dp),
            color = CadColors.Surface,
            border = BorderStroke(1.dp, CadColors.Gold.copy(alpha = 0.55f)),
            shadowElevation = 12.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CadColors.GoldSoft,
                        border = BorderStroke(0.8.dp, CadColors.Gold.copy(alpha = 0.6f)),
                    ) {
                        Icon(
                            Icons.Outlined.Straighten,
                            contentDescription = null,
                            tint = CadColors.Gold,
                            modifier = Modifier.padding(10.dp).size(24.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "নকশার স্কেল নির্বাচন করুন",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = CadColors.TextPrimary,
                        )
                        Text(
                            docName,
                            style = MaterialTheme.typography.labelSmall,
                            color = CadColors.Gold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Text(
                    "সঠিক শতাংশ ও বাহুর মাপ পেতে আগে এই নকশার স্কেল বাছাই করুন। স্কেল নিশ্চিত না করে ভেতরে প্রবেশ করা যাবে না।",
                    style = MaterialTheme.typography.bodySmall,
                    color = CadColors.TextSecondary,
                )

                // ২-কলামের বড় প্রিসেট গ্রিড
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.chunked(2).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowItems.forEach { (title, sub, fpi) ->
                                val selected = selectedFpi != null && kotlin.math.abs(selectedFpi!! - fpi) < 0.5
                                val ratio = (fpi * 12.0).roundToInt()
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            selectedFpi = fpi
                                            customRatio = ratio.toString()
                                        }
                                        .testTag("gate_scale_${ratio}"),
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) CadColors.GoldSoft else CadColors.SurfaceHigh,
                                    border = BorderStroke(
                                        width = if (selected) 1.5.dp else 0.8.dp,
                                        color = if (selected) CadColors.Gold else CadColors.Border,
                                    ),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                title,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = if (selected) CadColors.Gold else CadColors.TextPrimary,
                                                maxLines = 1,
                                            )
                                            if (selected) {
                                                Icon(
                                                    Icons.Outlined.CheckCircle,
                                                    contentDescription = "নির্বাচিত",
                                                    tint = CadColors.Gold,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                        Text(
                                            "১ : ${BanglaDigits.toBn(ratio.toString())} · $sub",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) CadColors.TextPrimary else CadColors.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = customRatio,
                    onValueChange = { txt ->
                        customRatio = txt
                        val parsed = BanglaDigits.toEn(txt).toDoubleOrNull()
                        selectedFpi = if (parsed != null && parsed >= 100.0) parsed / 12.0 else null
                    },
                    label = { Text("অথবা নিজের স্কেল ফ্যাক্টর (যেমন 3960)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("gate_scale_custom_input"),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CadColors.Gold,
                        unfocusedBorderColor = CadColors.Border,
                        focusedLabelColor = CadColors.Gold,
                    ),
                )

                Button(
                    onClick = { selectedFpi?.let(onConfirm) },
                    enabled = selectedFpi != null,
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("gate_scale_confirm"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CadColors.Gold,
                        contentColor = CadColors.OnGold,
                        disabledContainerColor = CadColors.SurfaceHighest,
                        disabledContentColor = CadColors.TextMuted,
                    ),
                ) {
                    Text(
                        if (selectedFpi == null) "আগে একটি স্কেল বাছাই করুন"
                        else "নিশ্চিত করে প্রবেশ করুন",
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
