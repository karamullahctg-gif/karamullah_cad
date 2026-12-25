package com.mouza.vectorizer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.ui.theme.CadColors
import java.util.Locale

enum class ExportKind {
    ALL_ZIP,
    DXF,
    PDF_MEASURE,
    PDF_DAG_CHECK,
    SVG,
    CSV_PLOTS,
    CSV_DAGS,
}

/**
 * Area Expert-এর মতো পরিষ্কার প্রিন্ট ও এক্সপোর্ট মেনু বটম শিট।
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportSheet(
    plotCount: Int,
    totalDecimal: Double,
    dagCount: Int,
    onExport: (ExportKind) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = CadColors.Surface,
        contentColor = CadColors.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("এক্সপোর্ট ও রিপোর্ট", style = MaterialTheme.typography.titleLarge, color = CadColors.TextPrimary)

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = CadColors.GoldSoft,
                border = BorderStroke(0.8.dp, CadColors.Gold.copy(alpha = 0.45f)),
            ) {
                Text(
                    "${BanglaDigits.toBn(plotCount.toString())}টি প্লট · ${BanglaDigits.toBn(String.format(Locale.US, "%,.2f", totalDecimal))} শতক · ${BanglaDigits.toBn(dagCount.toString())}টি দাগ নম্বর",
                    modifier = Modifier.padding(14.dp),
                    color = CadColors.Gold,
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            ExportOptionRow(
                icon = Icons.Outlined.FolderZip,
                title = "সব ফরম্যাট একসাথে (ZIP)",
                subtitle = "DXF, SVG, PDF রিপোর্ট, CSV ও প্রশিক্ষণ ডেটা",
                accent = CadColors.Gold,
                highlighted = true,
                testTag = "export_all_zip",
                onClick = { onExport(ExportKind.ALL_ZIP); onDismiss() },
            )
            ExportOptionRow(
                icon = Icons.Outlined.Architecture,
                title = "DXF (AutoCAD ভেক্টর)",
                subtitle = "প্লট সীমানা, দাগ নম্বর ও মাপের লেয়ারসহ CAD ফাইল",
                accent = CadColors.Cyan,
                testTag = "export_dxf",
                onClick = { onExport(ExportKind.DXF); onDismiss() },
            )
            ExportOptionRow(
                icon = Icons.Outlined.PictureAsPdf,
                title = "PDF (প্লট ও বাহুর মাপ রিপোর্ট)",
                subtitle = "প্রতিটি প্লটের বাহু, কর্ণ ও শতকসহ প্রিন্ট-রেডি PDF",
                accent = CadColors.Emerald,
                testTag = "export_pdf_measure",
                onClick = { onExport(ExportKind.PDF_MEASURE); onDismiss() },
            )
            ExportOptionRow(
                icon = Icons.Outlined.FactCheck,
                title = "PDF (দাগ যাচাই ওভারলে)",
                subtitle = "ভেক্টর রেখার ওপর শনাক্তকৃত দাগ নম্বরসহ চেক শীট",
                accent = CadColors.Amber,
                testTag = "export_pdf_dag",
                onClick = { onExport(ExportKind.PDF_DAG_CHECK); onDismiss() },
            )
            ExportOptionRow(
                icon = Icons.Outlined.Polyline,
                title = "SVG (ভেক্টর ইমেজ)",
                subtitle = "ওয়েব, ডিজাইন ও যে কোনো জুমের জন্য পরিষ্কার ভেক্টর",
                accent = CadColors.Cyan,
                testTag = "export_svg",
                onClick = { onExport(ExportKind.SVG); onDismiss() },
            )
            ExportOptionRow(
                icon = Icons.Outlined.TableChart,
                title = "CSV (প্লট ও মাপের তালিকা)",
                subtitle = "Excel-এ খোলা যাবে (UTF-8 বাংলা সমর্থিত)",
                accent = CadColors.Emerald,
                testTag = "export_csv_plots",
                onClick = { onExport(ExportKind.CSV_PLOTS); onDismiss() },
            )
            ExportOptionRow(
                icon = Icons.Outlined.FormatListNumbered,
                title = "CSV (দাগ নম্বর তালিকা ও সারাংশ)",
                subtitle = "অনন্য দাগ নম্বর, একাধিকবার ও অনুপস্থিত দাগের তালিকা",
                accent = CadColors.TextPrimary,
                testTag = "export_csv_dags",
                onClick = { onExport(ExportKind.CSV_DAGS); onDismiss() },
            )

            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CadColors.Border),
            ) {
                Text("বন্ধ করুন", color = CadColors.TextSecondary)
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun ExportOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    highlighted: Boolean = false,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (highlighted) CadColors.SurfaceHighest else CadColors.SurfaceHigh,
        border = BorderStroke(
            if (highlighted) 1.2.dp else 0.8.dp,
            if (highlighted) CadColors.Gold.copy(alpha = 0.7f) else CadColors.Border,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = accent.copy(alpha = 0.16f),
            ) {
                Icon(
                    icon,
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.padding(9.dp).size(22.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = CadColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = CadColors.TextSecondary,
                )
            }
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = CadColors.TextMuted,
            )
        }
    }
}
