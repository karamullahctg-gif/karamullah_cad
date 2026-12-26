package com.example.ui.hub

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

private data class StandaloneToolSpec(
    val titleBn: String,
    val subtitleBn: String,
    @DrawableRes val imageRes: Int,
    val testTag: String,
    val onClick: () -> Unit,
)

/**
 * Clean 2-column grid of the 6 flagship standalone survey tools styled identically
 * to the শেপ ও ক্ষেত্রফল & জমি বন্টন 3D isometric cards below.
 */
@Composable
internal fun StandaloneToolGrid(
    onOpenPantograph: () -> Unit,
    onOpenMapNoksha: () -> Unit,
    onOpenAutoDag: () -> Unit,
    onOpenPlotPlanning: () -> Unit,
    onOpenMapDigitize: () -> Unit,
    onOpenMouzaVector: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val tools = listOf(
        StandaloneToolSpec(
            titleBn = "প্যান্টাগ্রাফ",
            subtitleBn = "CS/RS ও BS নকশা মিলান",
            imageRes = R.drawable.img_tool_pantograph,
            testTag = "hub_card_pantograph",
            onClick = onOpenPantograph,
        ),
        StandaloneToolSpec(
            titleBn = "গুগল ম্যাপে নকশা",
            subtitleBn = "স্যাটেলাইট ম্যাপে দাগ পরিমাপ",
            imageRes = R.drawable.img_tool_map_noksha,
            testTag = "hub_card_map_noksha",
            onClick = onOpenMapNoksha,
        ),
        StandaloneToolSpec(
            titleBn = "নকশায় অটো দাগ",
            subtitleBn = "এক ট্যাপে দাগ ও ক্ষেত্রফল",
            imageRes = R.drawable.img_tool_auto_dag,
            testTag = "hub_card_auto_dag",
            onClick = onOpenAutoDag,
        ),
        StandaloneToolSpec(
            titleBn = "প্লট প্ল্যানিং",
            subtitleBn = "রাস্তা ও প্লট ভাগবণ্টন",
            imageRes = R.drawable.img_tool_plot_planning,
            testTag = "hub_card_plot_planning",
            onClick = onOpenPlotPlanning,
        ),
        StandaloneToolSpec(
            titleBn = "নকশা ডিজিটালাইজড",
            subtitleBn = "পুরো নকশা থেকে CAD ও DXF",
            imageRes = R.drawable.img_tool_map_digitize,
            testTag = "hub_card_map_digitize",
            onClick = onOpenMapDigitize,
        ),
        StandaloneToolSpec(
            titleBn = "মৌজা ডিজিটালাইজড",
            subtitleBn = "AI বাংলা দাগ নম্বর ও ভেক্টর",
            imageRes = R.drawable.img_tool_mouza_vector,
            testTag = "hub_card_mouza_vector",
            onClick = onOpenMouzaVector,
        ),
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        tools.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rowItems.forEach { item ->
                    StandaloneIsometricCard(
                        item = item,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
                repeat(2 - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun StandaloneIsometricCard(
    item: StandaloneToolSpec,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = PureWhite,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, SubtleBorder),
        shadowElevation = 2.dp,
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = item.onClick)
            .testTag(item.testTag),
    ) {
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
                    painter = painterResource(id = item.imageRes),
                    contentDescription = item.titleBn,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Text(
                text = item.titleBn,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = SurveyNavy,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.subtitleBn,
                fontSize = 11.5.sp,
                color = MutedText,
                lineHeight = 15.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
