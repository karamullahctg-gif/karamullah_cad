package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.toBengaliDigits
import com.example.ui.theme.BodyInk
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SegmentedTrackBg
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppUserGuideSheet(
    initialTool: GuideTool,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTool by remember(initialTool) { mutableStateOf(initialTool) }
    val topics = remember(selectedTool) { guideTopicsFor(selectedTool) }

    // First task card starts expanded so users immediately see crisp step-by-step format
    var expandedIds by remember(selectedTool) {
        mutableStateOf(topics.firstOrNull()?.let { setOf(it.id) } ?: emptySet())
    }
    val allExpanded = topics.isNotEmpty() && expandedIds.size == topics.size

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PureWhite,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(InfoBannerBg),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.MenuBook,
                        contentDescription = null,
                        tint = SurveyNavy,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "সহজ ব্যবহার নির্দেশিকা",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                        ),
                        color = SurveyNavy,
                    )
                    Text(
                        text = "প্রত্যেকটি কাজের আলাদা ও ধাপে ধাপে নিয়ম",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                        color = MutedText,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("guide_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "নির্দেশিকা বন্ধ করুন",
                        tint = MutedText,
                    )
                }
            }

            // Tool switcher pills
            Surface(
                color = SegmentedTrackBg,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    GuideTool.entries.forEach { tool ->
                        val selected = selectedTool == tool
                        val bg by animateColorAsState(
                            targetValue = if (selected) tool.accentColor else Color.Transparent,
                            animationSpec = tween(160),
                            label = "guide_tab_bg_${tool.name}",
                        )
                        val fg by animateColorAsState(
                            targetValue = if (selected) PureWhite else BodyInk,
                            animationSpec = tween(160),
                            label = "guide_tab_fg_${tool.name}",
                        )
                        Surface(
                            color = bg,
                            shape = RoundedCornerShape(12.dp),
                            shadowElevation = if (selected) 2.dp else 0.dp,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { selectedTool = tool }
                                .testTag("guide_tab_${tool.name.lowercase()}"),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 9.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(
                                    imageVector = tool.icon,
                                    contentDescription = null,
                                    tint = fg,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = tool.labelBn,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                        fontSize = 11.5.sp,
                                    ),
                                    color = fg,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // Active tool summary + Expand/Collapse all action
            Surface(
                color = SoftCanvasTint,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, SubtleBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "${selectedTool.labelBn} (${toBengaliDigits(topics.size)}টি আলাদা কাজ)",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                            ),
                            color = selectedTool.accentColor,
                        )
                        Text(
                            text = selectedTool.subtitleBn,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 11.8.sp,
                                lineHeight = 16.sp,
                            ),
                            color = MutedText,
                        )
                    }
                    Surface(
                        color = PureWhite,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, SubtleBorder),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                expandedIds = if (allExpanded) {
                                    emptySet()
                                } else {
                                    topics.map { it.id }.toSet()
                                }
                            }
                            .testTag("guide_toggle_all_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = if (allExpanded) Icons.Filled.UnfoldLess else Icons.Filled.UnfoldMore,
                                contentDescription = if (allExpanded) "সব বন্ধ করুন" else "সব খুলুন",
                                tint = SurveyNavy,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = if (allExpanded) "বন্ধ" else "সব খুলুন",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                ),
                                color = SurveyNavy,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Scrollable list of expandable task-by-task cards
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                topics.forEach { topic ->
                    val isExpanded = topic.id in expandedIds
                    GuideTaskAccordionCard(
                        topic = topic,
                        isExpanded = isExpanded,
                        onToggle = {
                            expandedIds = if (isExpanded) {
                                expandedIds - topic.id
                            } else {
                                expandedIds + topic.id
                            }
                        },
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
            }

            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = selectedTool.accentColor),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("guide_understood_button"),
            ) {
                Text(
                    text = "বুঝেছি, কাজে ফিরুন",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                    ),
                    color = PureWhite,
                )
            }
        }
    }
}

@Composable
private fun GuideTaskAccordionCard(
    topic: GuideTaskTopic,
    isExpanded: Boolean,
    onToggle: () -> Unit,
) {
    val borderColor by animateColorAsState(
        targetValue = if (isExpanded) topic.borderColor else SubtleBorder,
        animationSpec = tween(160),
        label = "guide_card_border_${topic.id}",
    )
    val headerBg by animateColorAsState(
        targetValue = if (isExpanded) topic.softBg.copy(alpha = 0.65f) else PureWhite,
        animationSpec = tween(160),
        label = "guide_card_bg_${topic.id}",
    )

    Surface(
        color = PureWhite,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(if (isExpanded) 1.3.dp else 1.dp, borderColor),
        shadowElevation = if (isExpanded) 2.dp else 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("guide_topic_${topic.id}"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Accordion header row (always >= 48.dp touch target)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(headerBg)
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 13.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(topic.softBg),
                ) {
                    Icon(
                        imageVector = topic.icon,
                        contentDescription = null,
                        tint = topic.accentColor,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = topic.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                        ),
                        color = SurveyNavy,
                    )
                    Text(
                        text = topic.whenToUse,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.8.sp,
                            lineHeight = 16.sp,
                        ),
                        color = MutedText,
                        maxLines = if (isExpanded) 3 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (isExpanded) "বিস্তারিত বন্ধ করুন" else "বিস্তারিত দেখুন",
                    tint = topic.accentColor,
                    modifier = Modifier.size(22.dp),
                )
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = fadeIn(tween(150)) + expandVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                ),
                exit = fadeOut(tween(120)) + shrinkVertically(tween(150)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    HorizontalDivider(color = topic.borderColor.copy(alpha = 0.65f))

                    topic.steps.forEachIndexed { index, stepText ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(topic.accentColor),
                            ) {
                                Text(
                                    text = toBengaliDigits(index + 1),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                    ),
                                    color = PureWhite,
                                )
                            }
                            Text(
                                text = stepText,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                ),
                                color = BodyInk,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    if (!topic.tip.isNullOrBlank()) {
                        Surface(
                            color = InfoBannerBg,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, InfoBannerBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lightbulb,
                                    contentDescription = null,
                                    tint = SurveyNavy,
                                    modifier = Modifier
                                        .padding(top = 1.dp)
                                        .size(16.dp),
                                )
                                Text(
                                    text = "টিপস: ${topic.tip}",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 12.2.sp,
                                        lineHeight = 17.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = SurveyNavy,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
