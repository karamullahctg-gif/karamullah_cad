package com.example.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SurveyNavy
import kotlin.math.roundToInt

/**
 * Shared draggable Before/After divider handle + side labels comparing the raw original
 * scanned Mouza sheet (left) against the cleaned/HD/vectorized digital map (right).
 */
@Composable
fun CompareDividerOverlay(
    splitFraction: Float,
    onSplitChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val gold = Color(0xFFFACC15)
    val latestSplit by rememberUpdatedState(splitFraction)
    val latestOnSplitChange by rememberUpdatedState(onSplitChange)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val totalW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val clamped = latestSplit.coerceIn(0.08f, 0.92f)
        val splitX = totalW * clamped
        val handleSizePx = with(density) { 48.dp.toPx() }

        Box(
            modifier = Modifier
                .offset { IntOffset((splitX - 1.5f).roundToInt(), 0) }
                .fillMaxHeight()
                .width(3.dp)
                .background(gold),
        )

        Surface(
            color = SurveyNavy.copy(alpha = 0.86f),
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 10.dp, top = 10.dp),
        ) {
            Text(
                text = "মূল স্ক্যান",
                color = PureWhite,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Surface(
            color = SurveyNavy.copy(alpha = 0.86f),
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 10.dp, top = 10.dp),
        ) {
            Text(
                text = "ডিজিটাল নকশা",
                color = gold,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }

        Surface(
            color = gold,
            shape = CircleShape,
            shadowElevation = 6.dp,
            border = BorderStroke(2.dp, SurveyNavy),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset((splitX - handleSizePx * 0.5f).roundToInt(), 0) }
                .size(48.dp)
                .testTag("autodag_compare_handle")
                .pointerInput(totalW) {
                    detectHorizontalDragGestures { change, dragAmount ->
                        change.consume()
                        latestOnSplitChange((latestSplit + dragAmount / totalW).coerceIn(0.08f, 0.92f))
                    }
                },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.CompareArrows,
                    contentDescription = "আগে-পরে স্লাইডার সরান",
                    tint = SurveyNavy,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}
