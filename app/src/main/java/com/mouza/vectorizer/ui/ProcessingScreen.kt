package com.mouza.vectorizer.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.ui.theme.CadColors

@Composable
fun ProcessingScreen(
    message: String,
    progress: Float,
    scanBitmap: Bitmap?,
    docName: String,
    onCancel: () -> Unit,
) {
    val pct = (progress.coerceIn(0f, 1f) * 100f).toInt()
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0.02f, 1f),
        animationSpec = tween(durationMillis = 280),
        label = "proc_progress",
    )

    val inf = rememberInfiniteTransition(label = "scan_box")
    val sweep by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "tile_sweep",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CadColors.Bg),
    ) {
        // ব্যাকগ্রাউন্ডে মূল নকশা ও অ্যানিমেটেড স্ক্যানিং গ্রিড বক্স
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 220.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (scanBitmap != null) {
                val img = remember(scanBitmap) { scanBitmap.asImageBitmap() }
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CadColors.Surface),
                    contentAlignment = Alignment.Center,
                ) {
                    val ratio = scanBitmap.width.toFloat() / scanBitmap.height.coerceAtLeast(1)
                    val boxW = maxWidth
                    val boxH = maxHeight
                    val fitW = if (boxW / boxH > ratio) boxH * ratio else boxW
                    val fitH = if (boxW / boxH > ratio) boxH else boxW / ratio

                    Box(modifier = Modifier.size(fitW, fitH)) {
                        Image(
                            bitmap = img,
                            contentDescription = "স্ক্যান করা নকশা",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize(),
                        )
                        // সূক্ষ্ম ডার্ক ওভারলে যাতে হলুদ স্ক্যান বক্স ফুটে ওঠে
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0x38000000)),
                        )
                        ScanTileOverlay(
                            sweep = sweep,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            } else {
                // ছবি খোলার সময় ডার্ক গ্রিড ও স্ক্যানার
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(18.dp),
                    color = CadColors.Surface,
                    border = BorderStroke(1.dp, CadColors.Border),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        ScanTileOverlay(sweep = sweep, modifier = Modifier.fillMaxSize())
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                Icons.Outlined.GridView,
                                contentDescription = null,
                                tint = CadColors.Gold.copy(alpha = 0.85f),
                                modifier = Modifier.size(48.dp),
                            )
                            Text(
                                "নকশা প্রস্তুত হচ্ছে…",
                                color = CadColors.TextPrimary,
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }
                }
            }
        }

        // নিচে প্রগ্রেস কার্ড
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp),
            shape = RoundedCornerShape(22.dp),
            color = CadColors.Surface.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, CadColors.Border),
            tonalElevation = 8.dp,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            docName,
                            color = CadColors.TextPrimary,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            message,
                            color = CadColors.TextSecondary,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = CadColors.GoldSoft,
                        border = BorderStroke(0.6.dp, CadColors.Gold.copy(alpha = 0.5f)),
                    ) {
                        Text(
                            "${BanglaDigits.toBn(pct.toString())}%",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            color = CadColors.Gold,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                // কাস্টম গোল্ড প্রগ্রেস বার
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(CadColors.SurfaceHighest),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedProgress)
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(CadColors.GoldDark, CadColors.Gold, Color(0xFFFFE58F)),
                                ),
                            ),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "অফলাইনে প্রসেস হচ্ছে",
                        color = CadColors.TextMuted,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    TextButton(
                        onClick = onCancel,
                        modifier = Modifier.testTag("cancel_processing_button"),
                    ) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = "বাতিল",
                            tint = CadColors.Coral,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("বাতিল", color = CadColors.Coral)
                    }
                }
            }
        }
    }
}

/** মূল নকশার ওপর ধাপে ধাপে হলুদ টাইল স্ক্যান বক্সের অ্যানিমেশন */
@Composable
private fun ScanTileOverlay(sweep: Float, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cols = 4
        val rows = 4
        val total = cols * rows
        val activeFloat = sweep * total
        val activeIdx = activeFloat.toInt().coerceIn(0, total - 1)
        val cellW = size.width / cols
        val cellH = size.height / rows

        // সব টাইলসের হালকা গ্রিড ও পেরিয়ে আসা টাইলসের সূক্ষ্ম হাইলাইট
        for (idx in 0 until total) {
            val r = idx / cols
            val c = idx % cols
            val x = c * cellW
            val y = r * cellH
            if (idx < activeIdx) {
                drawRect(
                    color = CadColors.Gold.copy(alpha = 0.08f),
                    topLeft = Offset(x, y),
                    size = Size(cellW, cellH),
                )
            }
            drawRect(
                color = CadColors.Gold.copy(alpha = 0.16f),
                topLeft = Offset(x, y),
                size = Size(cellW, cellH),
                style = Stroke(width = 1f),
            )
        }

        // বর্তমান সক্রিয় হলুদ স্ক্যান বক্স
        val ar = activeIdx / cols
        val ac = activeIdx % cols
        val ax = ac * cellW
        val ay = ar * cellH
        drawRect(
            color = CadColors.Gold.copy(alpha = 0.22f),
            topLeft = Offset(ax, ay),
            size = Size(cellW, cellH),
        )
        drawRect(
            color = CadColors.Gold,
            topLeft = Offset(ax, ay),
            size = Size(cellW, cellH),
            style = Stroke(width = 4f),
        )

        // কোণার ব্র্যাকেট মার্ক
        val br = minOf(cellW, cellH) * 0.22f
        val bp = 6f
        // top-left
        drawLine(Color(0xFFFFE58F), Offset(ax, ay), Offset(ax + br, ay), bp, StrokeCap.Round)
        drawLine(Color(0xFFFFE58F), Offset(ax, ay), Offset(ax, ay + br), bp, StrokeCap.Round)
        // top-right
        drawLine(Color(0xFFFFE58F), Offset(ax + cellW - br, ay), Offset(ax + cellW, ay), bp, StrokeCap.Round)
        drawLine(Color(0xFFFFE58F), Offset(ax + cellW, ay), Offset(ax + cellW, ay + br), bp, StrokeCap.Round)
        // bottom-left
        drawLine(Color(0xFFFFE58F), Offset(ax, ay + cellH - br), Offset(ax, ay + cellH), bp, StrokeCap.Round)
        drawLine(Color(0xFFFFE58F), Offset(ax, ay + cellH), Offset(ax + br, ay + cellH), bp, StrokeCap.Round)
        // bottom-right
        drawLine(Color(0xFFFFE58F), Offset(ax + cellW - br, ay + cellH), Offset(ax + cellW, ay + cellH), bp, StrokeCap.Round)
        drawLine(Color(0xFFFFE58F), Offset(ax + cellW, ay + cellH - br), Offset(ax + cellW, ay + cellH), bp, StrokeCap.Round)
    }
}
