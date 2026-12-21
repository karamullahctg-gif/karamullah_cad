package com.example.ui.hub

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Architecture
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.outlined.Info
import com.example.ui.components.AppUserGuideSheet
import com.example.ui.components.GuideTool
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.BodyInk
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.InfoBannerText
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapBlueBorder
import com.example.ui.theme.MapBlueSoftBg
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenBorder
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MapRed
import com.example.ui.theme.MapRedBorder
import com.example.ui.theme.MapRedSoftBg
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import com.example.ui.theme.SurveyNavyDark
import com.example.ui.theme.SurveyNavyLight
import kotlinx.coroutines.delay

@Composable
fun HomeDashboardScreen(
    onOpenPantograph: () -> Unit,
    onOpenMapNoksha: () -> Unit,
    onOpenPlotPlanning: () -> Unit,
) {
    var visible by remember { mutableStateOf(false) }
    var showGuideSheet by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(40)
        visible = true
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SoftCanvasTint)
            .verticalScroll(scrollState)
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Survey-themed Hero Header with subtle grid & parcel contour art
        HubHeroHeader()

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 840.dp)
                .padding(horizontal = 16.dp, vertical = 18.dp),
        ) {
            val isWide = maxWidth >= 620.dp

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Section Title Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.hub_section_tools),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                        ),
                        color = SurveyNavy,
                    )
                    Surface(
                        color = InfoBannerBg,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, InfoBannerBorder),
                    ) {
                        Text(
                            text = "৩টি স্বতন্ত্র টুল",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                            ),
                            color = InfoBannerText,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }

                // Tool Cards: side-by-side on medium/tablet, stacked on phone
                AnimatedVisibility(
                    visible = visible,
                    enter = fadeIn() + slideInVertically(
                        initialOffsetY = { it / 6 },
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    ),
                ) {
                    if (isWide) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                PantographToolCard(
                                    onClick = onOpenPantograph,
                                    modifier = Modifier.weight(1f),
                                )
                                MapNokshaToolCard(
                                    onClick = onOpenMapNoksha,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            PlotPlanningToolCard(
                                onClick = onOpenPlotPlanning,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            PantographToolCard(
                                onClick = onOpenPantograph,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            MapNokshaToolCard(
                                onClick = onOpenMapNoksha,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            PlotPlanningToolCard(
                                onClick = onOpenPlotPlanning,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                // Compact architecture / workflow info note + full task-by-task guide button
                Surface(
                    color = PureWhite,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, SubtleBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                color = InfoBannerBg,
                                shape = CircleShape,
                                modifier = Modifier.size(34.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.Info,
                                        contentDescription = null,
                                        tint = SurveyNavy,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = "কোন টুল কখন ব্যবহার করবেন?",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                    ),
                                    color = BodyInk,
                                )
                                Text(
                                    text = "দুটি মৌজা নকশা (CS/RS ও BS) মেলাতে ‘প্যান্টাগ্রাফ’, স্যাটেলাইট ম্যাপের ওপর নকশা বসিয়ে দাগ মাপতে ‘গুগল ম্যাপে নকশা’, এবং জমির অটো ভাগবণ্টন, রাস্তা তৈরি ও PDF রিপোর্টের জন্য ‘প্লট প্ল্যানিং’ স্টুডিও ব্যবহার করুন।",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 12.5.sp,
                                        lineHeight = 18.sp,
                                    ),
                                    color = MutedText,
                                )
                            }
                        }

                        Surface(
                            color = InfoBannerBg,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, InfoBannerBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showGuideSheet = true }
                                .testTag("hub_open_guide_button"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                    contentDescription = null,
                                    tint = SurveyNavy,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "বিস্তারিত ব্যবহার নির্দেশিকা (কাজ অনুযায়ী)",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                    ),
                                    color = SurveyNavy,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    if (showGuideSheet) {
        AppUserGuideSheet(
            initialTool = GuideTool.PANTOGRAPH,
            onDismiss = { showGuideSheet = false },
        )
    }
}

@Composable
private fun HubHeroHeader() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(SurveyNavyDark, SurveyNavy, SurveyNavyLight),
                )
            ),
    ) {
        // Decorative cartographic grid + topographic rings on canvas
        Canvas(modifier = Modifier.matchParentSize()) {
            val step = 34.dp.toPx()
            val gridColor = Color.White.copy(alpha = 0.06f)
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
            // Compass contour circles top-right
            val center = Offset(size.width * 0.9f, size.height * 0.35f)
            drawCircle(
                color = Color.White.copy(alpha = 0.08f),
                radius = 96.dp.toPx(),
                center = center,
                style = Stroke(width = 1.5f),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.06f),
                radius = 64.dp.toPx(),
                center = center,
                style = Stroke(
                    width = 1.2f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                ),
            )
            drawCircle(
                color = MapRed.copy(alpha = 0.25f),
                radius = 5.dp.toPx(),
                center = center,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 840.dp)
                .align(Alignment.Center)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 20.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = PureWhite.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.28f)),
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Layers,
                            contentDescription = null,
                            tint = PureWhite,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 26.sp,
                            lineHeight = 30.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = PureWhite,
                    )
                    Text(
                        text = stringResource(R.string.hub_subtitle),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.5.sp,
                        ),
                        color = PureWhite.copy(alpha = 0.82f),
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeroStatusPill(
                    icon = Icons.Filled.CheckCircle,
                    text = "প্যান্টাগ্রাফ প্রস্তুত",
                    tint = Color(0xFF6EF2BE),
                )
                HeroStatusPill(
                    icon = Icons.Filled.SatelliteAlt,
                    text = "স্যাটেলাইট ম্যাপ প্রস্তুত",
                    tint = Color(0xFF8CCBFF),
                )
            }
        }
    }
}

@Composable
private fun HeroStatusPill(
    icon: ImageVector,
    text: String,
    tint: Color,
) {
    Surface(
        color = Color.White.copy(alpha = 0.12f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp,
                ),
                color = PureWhite,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PantographToolCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = PureWhite,
        shape = RoundedCornerShape(22.dp),
        shadowElevation = 3.dp,
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .testTag("hub_card_pantograph"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Illustration banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFFEDF4FF), Color(0xFFFFF1F4)),
                        )
                    ),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // Subtle grid
                    val step = 20.dp.toPx()
                    val gColor = SurveyNavy.copy(alpha = 0.06f)
                    var x = 0f
                    while (x < size.width) {
                        drawLine(gColor, Offset(x, 0f), Offset(x, size.height), 1f)
                        x += step
                    }
                    var y = 0f
                    while (y < size.height) {
                        drawLine(gColor, Offset(0f, y), Offset(size.width, y), 1f)
                        y += step
                    }

                    // Sheet 1 (Red mouza lines)
                    val cx = size.width * 0.68f
                    val cy = size.height * 0.52f
                    rotate(degrees = -9f, pivot = Offset(cx, cy)) {
                        drawRoundRect(
                            color = MapRed.copy(alpha = 0.14f),
                            topLeft = Offset(cx - 56.dp.toPx(), cy - 34.dp.toPx()),
                            size = Size(92.dp.toPx(), 64.dp.toPx()),
                            cornerRadius = CornerRadius(6.dp.toPx()),
                        )
                        drawRoundRect(
                            color = MapRed.copy(alpha = 0.85f),
                            topLeft = Offset(cx - 56.dp.toPx(), cy - 34.dp.toPx()),
                            size = Size(92.dp.toPx(), 64.dp.toPx()),
                            cornerRadius = CornerRadius(6.dp.toPx()),
                            style = Stroke(width = 2.dp.toPx()),
                        )
                        drawLine(
                            MapRed.copy(alpha = 0.6f),
                            Offset(cx - 10.dp.toPx(), cy - 34.dp.toPx()),
                            Offset(cx - 10.dp.toPx(), cy + 30.dp.toPx()),
                            strokeWidth = 1.5.dp.toPx(),
                        )
                    }
                    // Sheet 2 (Blue mouza lines superimposed)
                    rotate(degrees = 6f, pivot = Offset(cx + 12.dp.toPx(), cy + 4.dp.toPx())) {
                        drawRoundRect(
                            color = MapBlue.copy(alpha = 0.12f),
                            topLeft = Offset(cx - 32.dp.toPx(), cy - 28.dp.toPx()),
                            size = Size(92.dp.toPx(), 64.dp.toPx()),
                            cornerRadius = CornerRadius(6.dp.toPx()),
                        )
                        drawRoundRect(
                            color = MapBlue.copy(alpha = 0.9f),
                            topLeft = Offset(cx - 32.dp.toPx(), cy - 28.dp.toPx()),
                            size = Size(92.dp.toPx(), 64.dp.toPx()),
                            cornerRadius = CornerRadius(6.dp.toPx()),
                            style = Stroke(width = 2.dp.toPx()),
                        )
                        drawLine(
                            MapBlue.copy(alpha = 0.65f),
                            Offset(cx - 32.dp.toPx(), cy + 4.dp.toPx()),
                            Offset(cx + 60.dp.toPx(), cy + 4.dp.toPx()),
                            strokeWidth = 1.5.dp.toPx(),
                        )
                    }
                    // Alignment pins
                    drawCircle(MapRed, radius = 4.5.dp.toPx(), center = Offset(cx - 30.dp.toPx(), cy - 18.dp.toPx()))
                    drawCircle(PureWhite, radius = 2.dp.toPx(), center = Offset(cx - 30.dp.toPx(), cy - 18.dp.toPx()))
                    drawCircle(MapBlue, radius = 4.5.dp.toPx(), center = Offset(cx + 34.dp.toPx(), cy + 16.dp.toPx()))
                    drawCircle(PureWhite, radius = 2.dp.toPx(), center = Offset(cx + 34.dp.toPx(), cy + 16.dp.toPx()))
                }

                // Icon badge top-left
                Surface(
                    color = SurveyNavy,
                    shape = RoundedCornerShape(14.dp),
                    shadowElevation = 3.dp,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 16.dp)
                        .size(54.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Architecture,
                            contentDescription = stringResource(R.string.hub_tool_pantograph_title),
                            tint = PureWhite,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.hub_tool_pantograph_title),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = SurveyNavy,
                    )
                    Surface(
                        color = MapRedSoftBg,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, MapRedBorder),
                    ) {
                        Text(
                            text = "CS / RS / BS",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp,
                            ),
                            color = MapRed,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.hub_tool_pantograph_desc),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.5.sp,
                        lineHeight = 19.5.sp,
                    ),
                    color = MutedText,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FeatureChip(
                        icon = Icons.Filled.Layers,
                        label = "২/৪/৫+ পয়েন্ট",
                        bg = InfoBannerBg,
                        border = InfoBannerBorder,
                        fg = InfoBannerText,
                    )
                    FeatureChip(
                        icon = Icons.Filled.PictureAsPdf,
                        label = "A4 PDF রিপোর্ট",
                        bg = MapBlueSoftBg,
                        border = MapBlueBorder,
                        fg = MapBlue,
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Surface(
                    color = SurveyNavy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.hub_tool_pantograph_cta),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp,
                            ),
                            color = PureWhite,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = PureWhite,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapNokshaToolCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = PureWhite,
        shape = RoundedCornerShape(22.dp),
        shadowElevation = 3.dp,
        border = BorderStroke(1.2.dp, MapGreenBorder),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .testTag("hub_card_map_noksha"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Satellite + Mouza overlay illustration banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFFE6F7F1), Color(0xFFE6F3FF)),
                        )
                    ),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // Simulated map roads / rivers
                    val roadColor = Color.White.copy(alpha = 0.85f)
                    val path = Path().apply {
                        moveTo(size.width * 0.25f, size.height)
                        cubicTo(
                            size.width * 0.45f, size.height * 0.6f,
                            size.width * 0.6f, size.height * 0.8f,
                            size.width, size.height * 0.25f,
                        )
                    }
                    drawPath(path, color = MapBlue.copy(alpha = 0.22f), style = Stroke(width = 16.dp.toPx(), cap = StrokeCap.Round))
                    drawPath(path, color = roadColor, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round))

                    // Semi-transparent parcel overlay floating on map
                    val cx = size.width * 0.7f
                    val cy = size.height * 0.52f
                    rotate(degrees = 11f, pivot = Offset(cx, cy)) {
                        drawRoundRect(
                            color = MapGreen.copy(alpha = 0.16f),
                            topLeft = Offset(cx - 50.dp.toPx(), cy - 30.dp.toPx()),
                            size = Size(98.dp.toPx(), 60.dp.toPx()),
                            cornerRadius = CornerRadius(6.dp.toPx()),
                        )
                        drawRoundRect(
                            color = MapGreen,
                            topLeft = Offset(cx - 50.dp.toPx(), cy - 30.dp.toPx()),
                            size = Size(98.dp.toPx(), 60.dp.toPx()),
                            cornerRadius = CornerRadius(6.dp.toPx()),
                            style = Stroke(
                                width = 2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 7f)),
                            ),
                        )
                        // Plot boundary dividers
                        drawLine(
                            MapRed.copy(alpha = 0.8f),
                            Offset(cx - 18.dp.toPx(), cy - 30.dp.toPx()),
                            Offset(cx - 10.dp.toPx(), cy + 30.dp.toPx()),
                            strokeWidth = 1.6.dp.toPx(),
                        )
                        drawLine(
                            MapRed.copy(alpha = 0.8f),
                            Offset(cx - 50.dp.toPx(), cy + 2.dp.toPx()),
                            Offset(cx + 48.dp.toPx(), cy - 4.dp.toPx()),
                            strokeWidth = 1.6.dp.toPx(),
                        )
                    }
                    // Pulsing GPS dot
                    drawCircle(MapBlue.copy(alpha = 0.22f), radius = 14.dp.toPx(), center = Offset(cx - 4.dp.toPx(), cy + 2.dp.toPx()))
                    drawCircle(PureWhite, radius = 6.5.dp.toPx(), center = Offset(cx - 4.dp.toPx(), cy + 2.dp.toPx()))
                    drawCircle(MapBlue, radius = 4.5.dp.toPx(), center = Offset(cx - 4.dp.toPx(), cy + 2.dp.toPx()))
                }

                // Icon badge
                Surface(
                    color = MapGreen,
                    shape = RoundedCornerShape(14.dp),
                    shadowElevation = 3.dp,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 16.dp)
                        .size(54.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Map,
                            contentDescription = stringResource(R.string.hub_tool_map_title),
                            tint = PureWhite,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }

                // "নতুন" pill top-right
                Surface(
                    color = MapGreen,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp),
                ) {
                    Text(
                        text = "নতুন",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.5.sp,
                        ),
                        color = PureWhite,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.hub_tool_map_title),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = SurveyNavy,
                )

                Text(
                    text = stringResource(R.string.hub_tool_map_desc),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.5.sp,
                        lineHeight = 19.5.sp,
                    ),
                    color = MutedText,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FeatureChip(
                        icon = Icons.Filled.SatelliteAlt,
                        label = "স্যাটেলাইট ভিউ",
                        bg = MapGreenSoftBg,
                        border = MapGreenBorder,
                        fg = MapGreen,
                    )
                    FeatureChip(
                        icon = Icons.Filled.MyLocation,
                        label = "GPS লোকেশন",
                        bg = MapBlueSoftBg,
                        border = MapBlueBorder,
                        fg = MapBlue,
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Surface(
                    color = MapGreen,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.hub_tool_map_cta),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp,
                            ),
                            color = PureWhite,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = PureWhite,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FeatureChip(
    icon: ImageVector,
    label: String,
    bg: Color,
    border: Color,
    fg: Color,
) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, border),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                ),
                color = fg,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlotPlanningToolCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val planningOrange = Color(0xFFFF7A00)
    val planningOrangeSoft = Color(0xFFFFF4EA)
    val planningOrangeBorder = Color(0xFFFFCAA0)

    Surface(
        color = PureWhite,
        shape = RoundedCornerShape(22.dp),
        shadowElevation = 3.dp,
        border = BorderStroke(1.2.dp, planningOrangeBorder),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .testTag("hub_card_plot_planning"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Blueprint grid + subdivided plot illustration banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFFFFF7EF), Color(0xFFEAF3FF)),
                        )
                    ),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val step = 18.dp.toPx()
                    val gColor = SurveyNavy.copy(alpha = 0.08f)
                    var x = 0f
                    while (x < size.width) {
                        drawLine(gColor, Offset(x, 0f), Offset(x, size.height), 1f)
                        x += step
                    }
                    var y = 0f
                    while (y < size.height) {
                        drawLine(gColor, Offset(0f, y), Offset(size.width, y), 1f)
                        y += step
                    }

                    // Subdivided plot schematic with road strip
                    val cx = size.width * 0.69f
                    val cy = size.height * 0.52f
                    val plotW = 108.dp.toPx()
                    val plotH = 66.dp.toPx()
                    val left = cx - plotW / 2f
                    val top = cy - plotH / 2f

                    // Plot 1 (green)
                    drawRoundRect(
                        color = MapGreen.copy(alpha = 0.2f),
                        topLeft = Offset(left, top),
                        size = Size(plotW * 0.44f, plotH),
                        cornerRadius = CornerRadius(4.dp.toPx()),
                    )
                    drawRoundRect(
                        color = MapGreen,
                        topLeft = Offset(left, top),
                        size = Size(plotW * 0.44f, plotH),
                        cornerRadius = CornerRadius(4.dp.toPx()),
                        style = Stroke(width = 1.8.dp.toPx()),
                    )
                    // Center road strip
                    drawRect(
                        color = Color(0xFF94A3B8).copy(alpha = 0.35f),
                        topLeft = Offset(left + plotW * 0.44f, top),
                        size = Size(plotW * 0.12f, plotH),
                    )
                    // Plot 2 (orange)
                    drawRoundRect(
                        color = planningOrange.copy(alpha = 0.18f),
                        topLeft = Offset(left + plotW * 0.56f, top),
                        size = Size(plotW * 0.44f, plotH * 0.48f),
                        cornerRadius = CornerRadius(4.dp.toPx()),
                    )
                    drawRoundRect(
                        color = planningOrange,
                        topLeft = Offset(left + plotW * 0.56f, top),
                        size = Size(plotW * 0.44f, plotH * 0.48f),
                        cornerRadius = CornerRadius(4.dp.toPx()),
                        style = Stroke(width = 1.8.dp.toPx()),
                    )
                    // Plot 3 (blue)
                    drawRoundRect(
                        color = MapBlue.copy(alpha = 0.16f),
                        topLeft = Offset(left + plotW * 0.56f, top + plotH * 0.52f),
                        size = Size(plotW * 0.44f, plotH * 0.48f),
                        cornerRadius = CornerRadius(4.dp.toPx()),
                    )
                    drawRoundRect(
                        color = MapBlue,
                        topLeft = Offset(left + plotW * 0.56f, top + plotH * 0.52f),
                        size = Size(plotW * 0.44f, plotH * 0.48f),
                        cornerRadius = CornerRadius(4.dp.toPx()),
                        style = Stroke(width = 1.8.dp.toPx()),
                    )
                    // Dashed triangulation diagonal in Plot 1
                    drawLine(
                        color = Color(0xFF0288D1).copy(alpha = 0.75f),
                        start = Offset(left + 2.dp.toPx(), top + 2.dp.toPx()),
                        end = Offset(left + plotW * 0.44f - 2.dp.toPx(), top + plotH - 2.dp.toPx()),
                        strokeWidth = 1.4.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 5f)),
                    )
                }

                // Icon badge
                Surface(
                    color = planningOrange,
                    shape = RoundedCornerShape(14.dp),
                    shadowElevation = 3.dp,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 16.dp)
                        .size(54.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.GridView,
                            contentDescription = "প্লট প্ল্যানিং স্টুডিও",
                            tint = PureWhite,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }

                // "নতুন • অফলাইন" badge
                Surface(
                    color = planningOrange,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp),
                ) {
                    Text(
                        text = "নতুন • অফলাইন",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.5.sp,
                        ),
                        color = PureWhite,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "প্লট প্ল্যানিং স্টুডিও",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = SurveyNavy,
                )

                Text(
                    text = "যেকোনো জমি বা দাগকে সমান বা নির্দিষ্ট মাপে স্মার্ট অটো ভাগবণ্টন, রাস্তা তৈরি, ত্রিভুজ কর্ণ বিশ্লেষণ, মাপের তালিকা ও A4 PDF প্রিন্ট রিপোর্ট তৈরি করুন সম্পূর্ণ অফলাইনে।",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.5.sp,
                        lineHeight = 19.5.sp,
                    ),
                    color = MutedText,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FeatureChip(
                        icon = Icons.Filled.AutoAwesome,
                        label = "অটো ভাগবণ্টন",
                        bg = planningOrangeSoft,
                        border = planningOrangeBorder,
                        fg = Color(0xFFC25900),
                    )
                    FeatureChip(
                        icon = Icons.Filled.PictureAsPdf,
                        label = "PDF প্রিন্ট",
                        bg = MapBlueSoftBg,
                        border = MapBlueBorder,
                        fg = MapBlue,
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Surface(
                    color = planningOrange,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = "প্লট প্ল্যানিং চালু করুন",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp,
                            ),
                            color = PureWhite,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = PureWhite,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

