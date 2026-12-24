package com.example.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.toBengaliDigits
import com.example.ui.theme.BodyInk
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SurveyNavy

/**
 * Shared plot measurement detail bottom sheet used by Map-Noksha and Plot Planning
 * without creating a circular dependency between them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlotDetailBottomSheet(
    plot: MeasuredPlot,
    distanceUnit: DistanceUnit,
    onOpenPlanning: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val areaSqM = GeoAreaCalculator.polygonAreaSqMeters(plot.points)
    val perimM = GeoAreaCalculator.polygonPerimeterMeters(plot.points)
    val diagonals = GeoAreaCalculator.triangulateDiagonals(plot.points)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PureWhite,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "${plot.label} — বিস্তারিত পরিমাপ",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 18.sp),
                color = SurveyNavy,
            )
            Surface(color = MapGreenSoftBg, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        AreaUnit.DECIMAL.format(areaSqM),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = SurveyNavy,
                    )
                    Text(
                        "বর্গফুট: ${AreaUnit.SQ_FEET.format(areaSqM)} • কাঠা: ${AreaUnit.KATHA.format(areaSqM)}",
                        color = BodyInk,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "বিঘা: ${AreaUnit.BIGHA.format(areaSqM)} • একর: ${AreaUnit.ACRE.format(areaSqM)}",
                        color = BodyInk,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "মোট পরিসীমা: ${distanceUnit.format(perimM)}",
                        color = MapGreen,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }

            Text(
                "বাহুসমূহের দৈর্ঘ্য:",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = SurveyNavy,
            )
            plot.points.indices.forEach { i ->
                val a = plot.points[i]
                val b = plot.points[(i + 1) % plot.points.size]
                val m = GeoAreaCalculator.distanceMeters(a, b)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SoftCanvasTint, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("বাহু ${toBengaliDigits(i + 1)}", fontWeight = FontWeight.SemiBold, color = BodyInk)
                    Text(
                        DistanceUnit.formatMultiUnit(m),
                        fontWeight = FontWeight.Bold,
                        color = SurveyNavy,
                        fontSize = 12.5.sp,
                    )
                }
            }

            if (diagonals.isNotEmpty()) {
                Text(
                    "ত্রিভুজ কর্ণ (${toBengaliDigits(diagonals.size)}টি):",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = SurveyNavy,
                )
                diagonals.forEachIndexed { idx, (i1, i2) ->
                    val m = GeoAreaCalculator.distanceMeters(plot.points[i1], plot.points[i2])
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFEFF6FF), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("কর্ণ ${toBengaliDigits(idx + 1)}", fontWeight = FontWeight.SemiBold, color = SurveyNavy)
                        Text(distanceUnit.format(m), fontWeight = FontWeight.Bold, color = Color(0xFF0288D1))
                    }
                }
            }

            Button(
                onClick = { onDismiss(); onOpenPlanning() },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF7A00)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Text("প্লট প্ল্যানিং স্টুডিওতে খুলুন", fontWeight = FontWeight.Bold)
            }
        }
    }
}
