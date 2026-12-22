package com.example.ui.surveytools

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.InfoBannerText
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

/**
 * Home dashboard sections placed below the primary 4 survey tools:
 * - Pinned Tools strip (visible whenever user pins any Shape or Division tool)
 * - শেপ ও ক্ষেত্রফল (5 tools) with 3D isometric illustrations & pin toggle
 * - জমি বন্টন (4 tools) with 3D isometric illustrations & pin toggle
 */
@Composable
fun HomeSurveyToolSections(
    isWide: Boolean,
    onOpenTool: (SurveyToolId) -> Unit,
) {
    val context = LocalContext.current
    val repo = remember { SurveyToolsRepository(context) }
    var pinnedIds by remember { mutableStateOf(repo.loadPinnedIds()) }
    val pinnedTools = remember(pinnedIds) { SurveyToolId.entries.filter { it.id in pinnedIds } }
    val columns = if (isWide) 3 else 2

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        if (pinnedTools.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeaderRow(title = "পিন করা টুলস", badge = "${SurveyMathEngine.bnNum(pinnedTools.size)}টি")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    pinnedTools.forEach { tool ->
                        PinnedToolChip(
                            tool = tool,
                            onOpen = { onOpenTool(tool) },
                            onUnpin = { pinnedIds = repo.togglePin(tool.id) },
                        )
                    }
                }
            }
        }

        // Shape & Area (5 tools)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeaderRow(title = "শেপ ও ক্ষেত্রফল", badge = "৫টি টুল")
            ToolGrid(
                tools = SurveyToolId.shapeTools,
                columns = columns,
                pinnedIds = pinnedIds,
                onOpenTool = onOpenTool,
                onTogglePin = { id -> pinnedIds = repo.togglePin(id) },
            )
        }

        // Land Division (4 tools)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeaderRow(title = "জমি বন্টন", badge = "৪টি টুল")
            ToolGrid(
                tools = SurveyToolId.divisionTools,
                columns = columns,
                pinnedIds = pinnedIds,
                onOpenTool = onOpenTool,
                onTogglePin = { id -> pinnedIds = repo.togglePin(id) },
            )
        }

        // Survey & Tracking Tools (8 tools) — 2×4 equal-height isometric grid at the very bottom
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeaderRow(title = "জরিপ ও ট্র্যাকিং টুলস", badge = "৮টি টুল")
            ToolGrid(
                tools = SurveyToolId.trackingTools,
                columns = if (isWide) 4 else 2,
                pinnedIds = pinnedIds,
                onOpenTool = onOpenTool,
                onTogglePin = { id -> pinnedIds = repo.togglePin(id) },
            )
        }
    }
}

@Composable
private fun SectionHeaderRow(title: String, badge: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = SurveyNavy,
        )
        Surface(
            color = InfoBannerBg,
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, InfoBannerBorder),
        ) {
            Text(
                text = badge,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                color = InfoBannerText,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun ToolGrid(
    tools: List<SurveyToolId>,
    columns: Int,
    pinnedIds: Set<String>,
    onOpenTool: (SurveyToolId) -> Unit,
    onTogglePin: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tools.chunked(columns).forEach { rowTools ->
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rowTools.forEach { tool ->
                    IsometricSurveyToolCard(
                        tool = tool,
                        isPinned = tool.id in pinnedIds,
                        onClick = { onOpenTool(tool) },
                        onTogglePin = { onTogglePin(tool.id) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
                repeat(columns - rowTools.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun IsometricSurveyToolCard(
    tool: SurveyToolId,
    isPinned: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = PureWhite,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, if (isPinned) MapGreen.copy(alpha = 0.55f) else SubtleBorder),
        shadowElevation = 2.dp,
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("hub_survey_tool_${tool.id}"),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(4f / 3f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(PureWhite),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(id = tool.imageRes),
                        contentDescription = tool.titleBn,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    text = tool.titleBn,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp,
                    color = SurveyNavy,
                    maxLines = 2,
                    lineHeight = 18.sp,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = tool.subtitleBn,
                    fontSize = 11.5.sp,
                    color = MutedText,
                    lineHeight = 15.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Optional top-left NEW / HOT badge
            tool.badgeBn?.let { badge ->
                val isHot = badge.equals("HOT", ignoreCase = true)
                val bg = if (isHot) Color(0xFFFFF3E0) else MapGreenSoftBg
                val fg = if (isHot) Color(0xFFD84315) else MapGreen
                val bd = if (isHot) Color(0xFFFFB74D) else MapGreen.copy(alpha = 0.45f)
                Surface(
                    color = bg,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, bd),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 10.dp, top = 10.dp),
                ) {
                    Text(
                        text = badge,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 9.5.sp,
                        letterSpacing = 0.4.sp,
                        color = fg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            // Top-right 48dp accessible circular pin button
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable(onClick = onTogglePin)
                    .padding(8.dp)
                    .testTag("hub_pin_tool_${tool.id}"),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    color = if (isPinned) MapGreenSoftBg else SoftCanvasTint,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, if (isPinned) MapGreen.copy(alpha = 0.5f) else SubtleBorder),
                    modifier = Modifier.size(30.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (isPinned) "আনপিন করুন" else "পিন করুন",
                            tint = if (isPinned) MapGreen else MutedText,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PinnedToolChip(
    tool: SurveyToolId,
    onOpen: () -> Unit,
    onUnpin: () -> Unit,
) {
    Surface(
        color = PureWhite,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MapGreen.copy(alpha = 0.45f)),
        shadowElevation = 2.dp,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpen),
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Image(
                painter = painterResource(id = tool.imageRes),
                contentDescription = tool.titleBn,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)),
            )
            Column {
                Text(tool.titleBn, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = SurveyNavy, maxLines = 1)
                Text(tool.category.labelBn, fontSize = 10.sp, color = MutedText, maxLines = 1)
            }
            Spacer(Modifier.width(2.dp))
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable(onClick = onUnpin)
                    .padding(6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.PushPin, contentDescription = "আনপিন", tint = MapGreen, modifier = Modifier.size(16.dp))
            }
        }
    }
}
