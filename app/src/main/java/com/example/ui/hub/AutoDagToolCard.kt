package com.example.ui.hub

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapBlueBorder
import com.example.ui.theme.MapBlueSoftBg
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapPurple
import com.example.ui.theme.MapPurpleBorder
import com.example.ui.theme.MapPurpleSoftBg
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SurveyNavy

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AutoDagToolCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = PureWhite,
        shape = RoundedCornerShape(22.dp),
        shadowElevation = 3.dp,
        border = BorderStroke(1.2.dp, MapPurpleBorder),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .testTag("hub_card_auto_dag"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFFF6ECFC), Color(0xFFE8F4FF)),
                        )
                    ),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val step = 18.dp.toPx()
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

                    // Auto-filled polygon schematic
                    val cx = size.width * 0.70f
                    val cy = size.height * 0.52f
                    val poly = Path().apply {
                        moveTo(cx - 48.dp.toPx(), cy - 26.dp.toPx())
                        lineTo(cx + 12.dp.toPx(), cy - 32.dp.toPx())
                        lineTo(cx + 50.dp.toPx(), cy + 6.dp.toPx())
                        lineTo(cx + 18.dp.toPx(), cy + 32.dp.toPx())
                        lineTo(cx - 38.dp.toPx(), cy + 24.dp.toPx())
                        close()
                    }
                    drawPath(poly, color = MapGreen.copy(alpha = 0.22f))
                    drawPath(poly, color = MapGreen, style = Stroke(width = 2.2.dp.toPx()))
                    // Neighbor plot
                    val poly2 = Path().apply {
                        moveTo(cx + 12.dp.toPx(), cy - 32.dp.toPx())
                        lineTo(cx + 68.dp.toPx(), cy - 22.dp.toPx())
                        lineTo(cx + 62.dp.toPx(), cy + 16.dp.toPx())
                        lineTo(cx + 50.dp.toPx(), cy + 6.dp.toPx())
                        close()
                    }
                    drawPath(poly2, color = MapPurple.copy(alpha = 0.20f))
                    drawPath(poly2, color = MapPurple, style = Stroke(width = 2.dp.toPx()))
                    // Vertices
                    listOf(
                        Offset(cx - 48.dp.toPx(), cy - 26.dp.toPx()),
                        Offset(cx + 12.dp.toPx(), cy - 32.dp.toPx()),
                        Offset(cx + 50.dp.toPx(), cy + 6.dp.toPx()),
                        Offset(cx + 18.dp.toPx(), cy + 32.dp.toPx()),
                        Offset(cx - 38.dp.toPx(), cy + 24.dp.toPx()),
                    ).forEach { pt ->
                        drawCircle(MapGreen, radius = 4.dp.toPx(), center = pt)
                        drawCircle(PureWhite, radius = 2.dp.toPx(), center = pt)
                    }
                }

                Surface(
                    color = MapPurple,
                    shape = RoundedCornerShape(14.dp),
                    shadowElevation = 3.dp,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 16.dp)
                        .size(54.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.AutoFixHigh,
                            contentDescription = stringResource(R.string.hub_tool_autodag_title),
                            tint = PureWhite,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }

                Surface(
                    color = MapPurple,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp),
                ) {
                    Text(
                        text = "নতুন • অটো",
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
                    text = stringResource(R.string.hub_tool_autodag_title),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = SurveyNavy,
                )

                Text(
                    text = stringResource(R.string.hub_tool_autodag_desc),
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
                        icon = Icons.Filled.Straighten,
                        label = "ছবি / PDF / TIFF",
                        bg = MapPurpleSoftBg,
                        border = MapPurpleBorder,
                        fg = MapPurple,
                    )
                    FeatureChip(
                        icon = Icons.Filled.PictureAsPdf,
                        label = "অটো শতক রিপোর্ট",
                        bg = MapBlueSoftBg,
                        border = MapBlueBorder,
                        fg = MapBlue,
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Surface(
                    color = MapPurple,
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
                            text = stringResource(R.string.hub_tool_autodag_cta),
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
