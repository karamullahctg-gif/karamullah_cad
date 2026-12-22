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
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.outlined.Info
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.AppUserGuideSheet
import com.example.ui.components.GuideTool
import com.example.ui.surveytools.HomeSurveyToolSections
import com.example.ui.surveytools.SurveyToolId
import com.example.ui.theme.BodyInk
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.InfoBannerText
import com.example.ui.theme.MapRed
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
    onOpenAutoDag: () -> Unit = {},
    onOpenSurveyTool: (SurveyToolId) -> Unit = {},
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
                            text = "৪টি স্বতন্ত্র টুল",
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                PlotPlanningToolCard(
                                    onClick = onOpenPlotPlanning,
                                    modifier = Modifier.weight(1f),
                                )
                                AutoDagToolCard(
                                    onClick = onOpenAutoDag,
                                    modifier = Modifier.weight(1f),
                                )
                            }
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
                            AutoDagToolCard(
                                onClick = onOpenAutoDag,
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
                                    text = "দুটি মৌজা নকশা (CS/RS ও BS) মেলাতে ‘প্যান্টাগ্রাফ’, স্যাটেলাইট ম্যাপের ওপর নকশা বসিয়ে দাগ মাপতে ‘গুগল ম্যাপে নকশা’, স্ক্যান নকশায় এক ট্যাপে দাগ শনাক্ত করতে ‘নকশায় অটো দাগ’, এবং জমির অটো ভাগবণ্টন, রাস্তা তৈরি ও PDF রিপোর্টের জন্য ‘প্লট প্ল্যানিং’ স্টুডিও ব্যবহার করুন।",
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

                // New Bottom Sections: Pinned Tools + শেপ ও ক্ষেত্রফল (5) + জমি বন্টন (4)
                HomeSurveyToolSections(
                    isWide = isWide,
                    onOpenTool = onOpenSurveyTool,
                )

                Spacer(modifier = Modifier.height(12.dp))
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
