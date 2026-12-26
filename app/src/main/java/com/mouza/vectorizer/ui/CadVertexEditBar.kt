package com.mouza.vectorizer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.LinearScale
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.ui.theme.CadColors

/**
 * মূল ম্যাপ ক্যানভাসে সম্পূর্ণ নকশা কোণা এডিটের ভাসমান নিচের টুলবার।
 */
@Composable
fun CadVertexEditBar(
    hasSelection: Boolean,
    selectedPlotLabel: String,
    sharedCount: Int,
    canDelete: Boolean,
    snapOn: Boolean,
    onToggleSnap: () -> Unit,
    onInsertCorner: () -> Unit,
    onDeleteCorner: () -> Unit,
    onNudge: (Float, Float) -> Unit,
    onClearSelection: () -> Unit,
    chainMode: Boolean = false,
    chainCount: Int = 0,
    onToggleChainMode: () -> Unit = {},
    onAddChainEdge: () -> Unit = {},
    onDeleteChainEdge: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 10.dp),
        shape = RoundedCornerShape(16.dp),
        color = CadColors.Surface.copy(alpha = 0.96f),
        border = BorderStroke(
            width = 1.dp,
            color = if (hasSelection) CadColors.Cyan.copy(alpha = 0.7f) else CadColors.Border,
        ),
        shadowElevation = 8.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (!hasSelection) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        if (chainCount > 0) "${BanglaDigits.toBn(chainCount.toString())}টি বিন্দু বাছা" else "কোণা বা বাহু ট্যাপ করুন",
                        modifier = Modifier.weight(1f),
                        color = if (chainCount > 0) CadColors.Cyan else CadColors.TextSecondary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (chainCount > 0) FontWeight.Bold else FontWeight.Normal,
                    )
                    FilterChip(
                        selected = chainMode,
                        onClick = onToggleChainMode,
                        label = { Text(if (chainCount >= 2) "${BanglaDigits.toBn(chainCount.toString())} বিন্দু" else "+ বিন্দু", style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = { Icon(Icons.Outlined.LinearScale, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CadColors.Cyan.copy(alpha = 0.2f),
                            selectedLabelColor = CadColors.Cyan,
                            selectedLeadingIconColor = CadColors.Cyan,
                            containerColor = CadColors.SurfaceHigh,
                            labelColor = CadColors.TextSecondary,
                        ),
                        modifier = Modifier.testTag("full_edit_chain_toggle"),
                    )
                    FilterChip(
                        selected = snapOn,
                        onClick = onToggleSnap,
                        label = { Text("স্ন্যাপ", style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CadColors.GoldSoft,
                            selectedLabelColor = CadColors.Gold,
                            containerColor = CadColors.SurfaceHigh,
                            labelColor = CadColors.TextSecondary,
                        ),
                        modifier = Modifier.testTag("full_edit_snap_toggle"),
                    )
                    IconButton(onClick = onClearSelection, modifier = Modifier.testTag("full_edit_close_button")) {
                        Icon(Icons.Outlined.Close, contentDescription = "বন্ধ করুন", tint = CadColors.TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }
                if (chainCount >= 2) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = onAddChainEdge,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(containerColor = CadColors.Cyan.copy(alpha = 0.18f), contentColor = CadColors.Cyan),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("full_edit_add_chain_edge"),
                        ) {
                            Icon(Icons.Outlined.AddCircleOutline, contentDescription = "বাহু যোগ", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("বাহু যোগ", maxLines = 1, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                        FilledTonalButton(
                            onClick = onDeleteChainEdge,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(containerColor = CadColors.Coral.copy(alpha = 0.18f), contentColor = CadColors.Coral),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("full_edit_delete_chain_edge"),
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "বাহু মোছা", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("বাহু মোছা", maxLines = 1, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            selectedPlotLabel,
                            color = CadColors.Cyan,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        if (sharedCount > 1) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = CadColors.Emerald.copy(alpha = 0.18f),
                                border = BorderStroke(0.6.dp, CadColors.Emerald.copy(alpha = 0.6f)),
                            ) {
                                Text(
                                    "${BanglaDigits.toBn(sharedCount.toString())}টি প্লটে যুক্ত",
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    color = CadColors.Emerald,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                    FilterChip(
                        selected = chainMode,
                        onClick = onToggleChainMode,
                        label = { Text(if (chainCount >= 2) "${BanglaDigits.toBn(chainCount.toString())} বিন্দু" else "+ বিন্দু", style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = { Icon(Icons.Outlined.LinearScale, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CadColors.Cyan.copy(alpha = 0.2f),
                            selectedLabelColor = CadColors.Cyan,
                            selectedLeadingIconColor = CadColors.Cyan,
                            containerColor = CadColors.SurfaceHigh,
                            labelColor = CadColors.TextSecondary,
                        ),
                        modifier = Modifier.testTag("full_edit_chain_toggle"),
                    )
                    FilterChip(
                        selected = snapOn,
                        onClick = onToggleSnap,
                        label = { Text("স্ন্যাপ", style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CadColors.GoldSoft,
                            selectedLabelColor = CadColors.Gold,
                            containerColor = CadColors.SurfaceHigh,
                            labelColor = CadColors.TextSecondary,
                        ),
                        modifier = Modifier.testTag("full_edit_snap_toggle_sel"),
                    )
                    IconButton(onClick = onClearSelection, modifier = Modifier.testTag("full_edit_close_button")) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = "বন্ধ করুন",
                            tint = CadColors.TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                if (chainCount >= 2) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = onAddChainEdge,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = CadColors.Cyan.copy(alpha = 0.18f),
                                contentColor = CadColors.Cyan,
                            ),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("full_edit_add_chain_edge"),
                        ) {
                            Icon(Icons.Outlined.AddCircleOutline, contentDescription = "বাহু যোগ", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("বাহু যোগ", maxLines = 1, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                        FilledTonalButton(
                            onClick = onDeleteChainEdge,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = CadColors.Coral.copy(alpha = 0.18f),
                                contentColor = CadColors.Coral,
                            ),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("full_edit_delete_chain_edge"),
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "বাহু মোছা", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("বাহু মোছা", maxLines = 1, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = onInsertCorner,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = CadColors.Cyan.copy(alpha = 0.16f),
                                contentColor = CadColors.Cyan,
                            ),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("full_edit_add_corner"),
                        ) {
                            Icon(Icons.Outlined.AddCircleOutline, contentDescription = "কোণা যোগ", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("কোণা যোগ", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                        }
                        FilledTonalButton(
                            onClick = onDeleteCorner,
                            enabled = canDelete,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = CadColors.Coral.copy(alpha = 0.16f),
                                contentColor = CadColors.Coral,
                            ),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("full_edit_delete_corner"),
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "কোণা বাদ", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("কোণা বাদ", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                // সূক্ষ্ম সরানো (০.৫ পিক্সেল করে)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "সূক্ষ্ম:",
                        style = MaterialTheme.typography.labelSmall,
                        color = CadColors.TextMuted,
                    )
                    val st = 0.5f
                    OutlinedButton(
                        onClick = { onNudge(-st, 0f) },
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) { Text("←") }
                    OutlinedButton(
                        onClick = { onNudge(0f, -st) },
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) { Text("↑") }
                    OutlinedButton(
                        onClick = { onNudge(0f, st) },
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) { Text("↓") }
                    OutlinedButton(
                        onClick = { onNudge(st, 0f) },
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) { Text("→") }
                }
            }
        }
    }
}
