package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.model.toBengaliDigits
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import kotlin.math.roundToInt

/**
 * Compact live opacity crossfade bar positioned right above the bottom toolbar on the
 * Pantograph superimpose screen.
 *
 *  - Dragging left (0%) reveals only Map 1.
 *  - Center (50%) renders BOTH Map 1 and Map 2 at full vivid 100% ink clarity.
 *  - Dragging right (100%) reveals only Map 2.
 *  - Tapping "নকশা ১", "নকশা ২", or the percentage chip snaps instantly to 0% / 100% / 50%.
 */
@Composable
fun CrossfadeOpacityBar(
    balance: Float,
    map1Color: Color,
    map2Color: Color,
    onBalanceChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pct = (balance.coerceIn(0f, 1f) * 100f).roundToInt()

    Surface(
        color = PureWhite,
        modifier = modifier
            .fillMaxWidth()
            .zIndex(4f),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SubtleBorder)
                    .padding(top = 1.dp)
                    .align(Alignment.TopCenter)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onBalanceChange(0f) }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("crossfade_map1_button"),
                ) {
                    Text(
                        text = "নকশা ১",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                        ),
                        color = map1Color,
                        maxLines = 1,
                    )
                }

                Slider(
                    value = balance.coerceIn(0f, 1f),
                    onValueChange = onBalanceChange,
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = SurveyNavy,
                        activeTrackColor = map2Color,
                        inactiveTrackColor = map1Color.copy(alpha = 0.42f),
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("crossfade_opacity_slider"),
                )

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onBalanceChange(1f) }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("crossfade_map2_button"),
                ) {
                    Text(
                        text = "নকশা ২",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                        ),
                        color = map2Color,
                        maxLines = 1,
                    )
                }

                Surface(
                    color = if (pct == 50) SurveyNavy else InfoBannerBg,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        if (pct == 50) SurveyNavy else InfoBannerBorder,
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onBalanceChange(0.5f) }
                        .testTag("crossfade_reset_pill"),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .widthIn(min = 44.dp)
                            .padding(horizontal = 7.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = "${toBengaliDigits(pct)}%",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                            ),
                            color = if (pct == 50) PureWhite else SurveyNavy,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
