package com.mouza.vectorizer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mouza.vectorizer.ui.theme.CadColors

/** উপরের বাম পাশের টোস্ট / মোড হিন্ট পিল (প্যান্টাগ্রাফের ActiveMapBadgePill-এর আদলে)। */
@Composable
internal fun BoxScope.CadTopHintPill(
    hintMsg: String,
    isToast: Boolean,
) {
    Surface(
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(start = 10.dp, top = 10.dp, end = 68.dp),
        shape = RoundedCornerShape(50),
        shadowElevation = 3.dp,
        color = if (isToast) CadColors.Navy else CadColors.PureWhite.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, if (isToast) CadColors.Navy else CadColors.InfoBannerBorder),
    ) {
        Text(
            hintMsg,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            color = if (isToast) CadColors.PureWhite else CadColors.Navy,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** ডান-উপরের ভাসমান স্কয়ার বাটন স্ট্যাক (Undo / Redo / Zoom + / Zoom − / Fit / Settings)। */
@Composable
internal fun BoxScope.CadFloatingButtonStack(
    canUndo: Boolean,
    canRedo: Boolean,
    showFitButton: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onFit: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(end = 10.dp, top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (canUndo) {
            MapFloatingSquareButton(
                icon = Icons.AutoMirrored.Filled.Undo,
                contentDescription = "আনডু",
                tint = CadColors.PureWhite,
                containerColor = CadColors.Navy,
                onClick = onUndo,
                testTag = "canvas_undo_button",
            )
        }
        if (canRedo) {
            MapFloatingSquareButton(
                icon = Icons.AutoMirrored.Filled.Redo,
                contentDescription = "রিডু",
                tint = CadColors.Navy,
                containerColor = CadColors.PureWhite,
                onClick = onRedo,
                testTag = "canvas_redo_button",
            )
        }
        MapFloatingSquareButton(
            icon = Icons.Filled.Add,
            contentDescription = "জুম ইন",
            onClick = onZoomIn,
            testTag = "canvas_zoom_in",
        )
        MapFloatingSquareButton(
            icon = Icons.Filled.Remove,
            contentDescription = "জুম আউট",
            onClick = onZoomOut,
            testTag = "canvas_zoom_out",
        )
        if (showFitButton) {
            MapFloatingSquareButton(
                icon = Icons.Filled.FitScreen,
                contentDescription = "পুরো নকশা দেখুন",
                onClick = onFit,
                testTag = "canvas_reset_zoom",
            )
        }
        MapFloatingSquareButton(
            icon = Icons.Outlined.Palette,
            contentDescription = "ক্যানভাস সেটিংস",
            tint = CadColors.Navy,
            onClick = onOpenSettings,
            testTag = "canvas_settings_button",
        )
    }
}

/** প্যান্টাগ্রাফের MapControlSquareButton-এর আদলে ডান-উপরের ভাসমান কন্ট্রোল বাটন (48dp টার্গেট)। */
@Composable
internal fun MapFloatingSquareButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color = CadColors.Navy,
    containerColor: Color = CadColors.PureWhite.copy(alpha = 0.95f),
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(12.dp),
        shadowElevation = 3.dp,
        border = BorderStroke(1.dp, if (containerColor == CadColors.Navy) CadColors.Navy else CadColors.Border),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(21.dp),
            )
        }
    }
}
