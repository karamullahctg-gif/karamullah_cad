package com.example.ui.digitize

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

import com.example.model.toBengaliDigits

@Composable
internal fun MapDigitizeLandingScreen(
    isLoadingFile: Boolean,
    hasPreviousSession: Boolean,
    showBetaDialog: Boolean,
    historyEntries: List<DigitizeHistoryEntry>,
    onBack: () -> Unit,
    onPickFile: () -> Unit,
    onResumeWorkspace: () -> Unit,
    onOpenHistory: (DigitizeHistoryEntry) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onAcceptBetaAndPick: (Boolean) -> Unit,
    onDismissBeta: () -> Unit,
) {
    val bgTop = Color(0xFF0B1120)
    val bgBottom = Color(0xFF111827)
    val gold = Color(0xFFFACC15)
    val cardBg = Color(0xFF162033)
    val border = Color(0xFF283548)
    var pendingDeleteEntry by remember { mutableStateOf<DigitizeHistoryEntry?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(bgTop, bgBottom)))
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .windowInsetsPadding(WindowInsets.statusBars)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("digitize_landing_back"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "ফিরে যান",
                        tint = Color.White,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "নকশা ডিজিটালাইজড",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "স্ক্যান নকশা → CAD ভেক্টর • DXF • PDF",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.5.sp,
                    )
                }
                Surface(
                    color = gold.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, gold.copy(alpha = 0.5f)),
                ) {
                    Text(
                        text = "CAD স্টুডিও",
                        color = gold,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            // Hero split artwork card (matching the app's crisp isometric visual identity)
            Surface(
                color = cardBg,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 10f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_tool_map_digitize),
                            contentDescription = "স্ক্যান নকশা থেকে ডিজিটাল নকশা",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        // Subtle bottom gradient labels
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color(0xCC0B1120))
                                    )
                                )
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "স্ক্যান করা নকশা",
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = gold,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "ডিজিটাল CAD নকশা",
                                color = gold,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    Text(
                        text = "স্ক্যান নকশা থেকে সম্পূর্ণ ডিজিটাল নকশা",
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "হাতে একটি একটি দাগ আঁকতে হবে না। পুরো PDF বা ছবিকে ওভারল্যাপিং টাইলে স্ক্যান করে সব প্লটের সীমানা, ক্ষেত্রফল ও বাহুর মাপ স্বয়ংক্রিয়ভাবে বের করুন; তারপর দাগ নম্বর দিন, এডিট করুন এবং DXF বা A4/A3 PDF এক্সপোর্ট করুন।",
                        color = Color(0xFFCBD5E1),
                        fontSize = 12.5.sp,
                        lineHeight = 19.sp,
                    )
                }
            }

            // Open file CTA card
            Surface(
                color = cardBg,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.2.dp, gold.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(enabled = !isLoadingFile, onClick = onPickFile)
                    .testTag("digitize_open_file_card"),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Surface(
                        color = gold,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.size(50.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isLoadingFile) {
                                CircularProgressIndicator(
                                    color = bgTop,
                                    strokeWidth = 2.6.dp,
                                    modifier = Modifier.size(22.dp),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.FolderOpen,
                                    contentDescription = "ফাইল খুলুন",
                                    tint = bgTop,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = if (isLoadingFile) "নকশা খোলা হচ্ছে..." else "ফোন থেকে মৌজা নকশা খুলুন",
                            color = Color.White,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("PDF", "JPG", "PNG", "TIFF").forEach { fmt ->
                                Surface(
                                    color = Color(0xFF0F172A),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, Color(0xFF334155)),
                                ) {
                                    Text(
                                        text = fmt,
                                        color = gold,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = gold,
                    )
                }
            }

            if (hasPreviousSession) {
                Button(
                    onClick = onResumeWorkspace,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1E293B),
                        contentColor = Color.White,
                    ),
                    border = BorderStroke(1.dp, border),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("digitize_resume_session"),
                ) {
                    Text("আগের ডিজিটালাইজড নকশায় ফিরে যান", fontWeight = FontWeight.Bold)
                }
            }

            // Key capabilities strip
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CapabilityRow(
                    icon = Icons.Filled.GridOn,
                    title = "ওভারল্যাপিং স্মার্ট টাইল স্ক্যান",
                    desc = "বড় নকশাকে ভাগ করে দাগ ও ঝাপসা আইল নির্ভুলভাবে জোড়া দেয়।",
                    accent = gold,
                )
                CapabilityRow(
                    icon = Icons.Filled.AutoAwesome,
                    title = "Auto নম্বর ও ক্রপ প্রিভিউ রিভিউ",
                    desc = "সন্দেহজনক প্লটে লাল (?) চিহ্ন দেয় ও আসল দাগ নম্বরের জুম ছবি দেখায়।",
                    accent = Color(0xFF38BDF8),
                )
                CapabilityRow(
                    icon = Icons.Filled.PictureAsPdf,
                    title = "DXF (AutoCAD), SVG, PNG ও A4/A3 PDF",
                    desc = "সম্পূর্ণ নকশা অথবা শুধু নির্বাচিত দাগ এক ক্লিকেই ডাউনলোড ও শেয়ার করুন।",
                    accent = Color(0xFF34D399),
                )
            }

            if (historyEntries.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Filled.History, contentDescription = null, tint = gold, modifier = Modifier.size(18.dp))
                        Text("সংরক্ষিত ডিজিটালাইজেশন (${toBengaliDigits(historyEntries.size)})", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                    historyEntries.forEach { entry ->
                        Surface(
                            color = Color(0xFF162033),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onOpenHistory(entry) },
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.fileName.substringBeforeLast('.'), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, maxLines = 1)
                                    Text(
                                        "${toBengaliDigits(entry.plotCount)}টি প্লট • ${MapDigitizeFormatter.formatDecimal(entry.totalDecimal)} শতক",
                                        color = gold,
                                        fontSize = 11.5.sp,
                                    )
                                }
                                IconButton(onClick = { pendingDeleteEntry = entry }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "সেশন মুছুন", tint = Color(0xFFFCA5A5))
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "ভালো ফলাফলের জন্য পরিষ্কার স্ক্যান নকশা (৩০০–৪০০ DPI) ব্যবহার করুন। এই মাপ নকশার স্কেল অনুযায়ী — মাঠ পর্যায়ের আইনি জরিপের আগে অবশ্যই যাচাই করুন।",
                color = Color(0xFF64748B),
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    pendingDeleteEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDeleteEntry = null },
            containerColor = Color(0xFFF8FAFC),
            title = { Text("সংরক্ষিত সেশন মুছবেন?", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
            text = {
                Text(
                    "“${entry.fileName.substringBeforeLast('.')}” (${toBengaliDigits(entry.plotCount)}টি প্লট) তালিকা ও ক্যাশ ফাইল থেকে স্থায়ীভাবে মুছে যাবে।",
                    fontSize = 13.sp,
                    color = Color(0xFF334155),
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteEntry = null }) { Text("বাতিল") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteHistory(entry.id)
                        pendingDeleteEntry = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                ) { Text("মুছুন") }
            },
        )
    }

    if (showBetaDialog) {
        var checked by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = onDismissBeta,
            containerColor = Color(0xFFF8FAFC),
            icon = {
                Icon(
                    imageVector = Icons.Filled.WarningAmber,
                    contentDescription = null,
                    tint = Color(0xFFD97706),
                )
            },
            title = {
                Text("পরীক্ষামূলক ফিচার (Beta)", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "পুরো মৌজা নকশার স্বয়ংক্রিয় ডিজিটালাইজেশন ছবির পরিচ্ছন্নতার ওপর নির্ভর করে। চূড়ান্ত হিসাব বা DXF ব্যবহারের আগে মূল স্ক্যানের সাথে মিলিয়ে অবশ্যই যাচাই করে নিন।",
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = Color(0xFF334155),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { checked = !checked },
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { checked = it },
                            colors = CheckboxDefaults.colors(checkedColor = Color(0xFF0A2447)),
                        )
                        Text("আর দেখাবেন না", fontSize = 13.sp, color = Color(0xFF0F172A))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissBeta) { Text("বাতিল") }
            },
            confirmButton = {
                Button(
                    onClick = { onAcceptBetaAndPick(checked) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0F172A)),
                    modifier = Modifier.testTag("digitize_beta_confirm"),
                ) {
                    Text("বুঝেছি, নকশা খুলুন")
                }
            },
        )
    }
}

@Composable
private fun CapabilityRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    desc: String,
    accent: Color,
) {
    Surface(
        color = Color(0xFF131C2E),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color(0xFF1F2B3F)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                color = accent.copy(alpha = 0.14f),
                shape = CircleShape,
                modifier = Modifier.size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(desc, color = Color(0xFF94A3B8), fontSize = 11.5.sp, lineHeight = 16.sp)
            }
        }
    }
}
