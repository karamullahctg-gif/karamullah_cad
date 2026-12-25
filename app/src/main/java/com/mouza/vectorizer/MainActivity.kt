package com.mouza.vectorizer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mouza.vectorizer.core.PlotMeasure
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.ui.CadMapCanvas
import com.mouza.vectorizer.ui.DagListScreen
import com.mouza.vectorizer.ui.ExportSheet
import com.mouza.vectorizer.ui.HomeScreen
import com.mouza.vectorizer.ui.ModelScreen
import com.mouza.vectorizer.ui.PlotEditorScreen
import com.mouza.vectorizer.ui.PlotListScreen
import com.mouza.vectorizer.ui.ProcessingScreen
import com.mouza.vectorizer.ui.ScaleGateDialog
import com.mouza.vectorizer.ui.ScaleSettingsSheet
import com.mouza.vectorizer.ui.theme.CadColors
import com.mouza.vectorizer.ui.theme.RobiCadTheme
import org.opencv.android.OpenCVLoader

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        check(OpenCVLoader.initLocal()) { "OpenCV লোড হয়নি" }
        setContent {
            RobiCadTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = CadColors.Bg,
                ) {
                    App(vm) { startActivity(it) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(vm: MainViewModel, launch: (android.content.Intent) -> Unit) {
    val state by vm.state.collectAsState()
    val scanPreview by vm.scanPreview.collectAsState()
    val docName by vm.docName.collectAsState()
    val scaleState by vm.scale.collectAsState()
    val needsScaleConfirmation by vm.needsScaleConfirmation.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.process(uri)
    }
    var tab by remember { mutableIntStateOf(0) }
    var showScaleSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }

    val scaleBadge = remember(scaleState.feetPerMapInch) {
        val inches = 5280.0 / scaleState.feetPerMapInch.coerceAtLeast(1.0)
        if (kotlin.math.abs(inches - kotlin.math.round(inches)) < 0.15) {
            "${BanglaDigits.toBn(kotlin.math.round(inches).toInt().toString())}\" = ১ মাইল"
        } else {
            "১″ = ${BanglaDigits.toBn(scaleState.feetPerMapInch.toInt().toString())}′"
        }
    }

    val isDone = state is UiState.Done

    Scaffold(
        containerColor = CadColors.Bg,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = CadColors.Surface,
                    titleContentColor = CadColors.TextPrimary,
                ),
                title = {
                    if (isDone) {
                        Column {
                            Text(
                                docName,
                                style = MaterialTheme.typography.titleMedium,
                                color = CadColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { showScaleSheet = true }
                                    .testTag("top_scale_badge"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    "স্কেল: $scaleBadge",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CadColors.Gold,
                                )
                                Icon(
                                    Icons.Outlined.ArrowDropDown,
                                    contentDescription = "স্কেল বদলান",
                                    tint = CadColors.Gold,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = CadColors.GoldSoft,
                                border = BorderStroke(0.6.dp, CadColors.Gold.copy(alpha = 0.55f)),
                            ) {
                                Icon(
                                    Icons.Outlined.Architecture,
                                    contentDescription = null,
                                    tint = CadColors.Gold,
                                    modifier = Modifier.padding(6.dp).size(18.dp),
                                )
                            }
                            Column {
                                Text(
                                    "robi_cad",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = CadColors.TextPrimary,
                                )
                                Text(
                                    "মৌজা নকশা → ডিজিটাল ভেক্টর",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CadColors.TextSecondary,
                                )
                            }
                        }
                    }
                },
                actions = {
                    if (isDone) {
                        IconButton(
                            onClick = { picker.launch(arrayOf("image/*", "application/pdf")) },
                            modifier = Modifier.testTag("top_new_map_button"),
                        ) {
                            Icon(
                                Icons.Outlined.AddPhotoAlternate,
                                contentDescription = "নতুন নকশা",
                                tint = CadColors.TextPrimary,
                            )
                        }
                        IconButton(
                            onClick = { showExportSheet = true },
                            modifier = Modifier.testTag("top_export_button"),
                        ) {
                            Icon(
                                Icons.Outlined.FileDownload,
                                contentDescription = "এক্সপোর্ট",
                                tint = CadColors.Gold,
                            )
                        }
                    }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().background(CadColors.Bg)) {
            when (val s = state) {
                is UiState.Idle, is UiState.Error -> {
                    HomeScreen(
                        vm = vm,
                        err = s as? UiState.Error,
                        onPick = { picker.launch(arrayOf("image/*", "application/pdf")) },
                    )
                }
                is UiState.Working -> {
                    ProcessingScreen(
                        message = s.msg,
                        progress = s.p,
                        scanBitmap = scanPreview,
                        docName = docName,
                        onCancel = { vm.cancelProcess() },
                    )
                }
                is UiState.Done -> {
                    val selId by vm.selected.collectAsState()
                    val plots by vm.plots.collectAsState()
                    val orderedPlots = remember(plots) { plots.sortedBy { it.id } }
                    val selIdx = selId?.let { id -> orderedPlots.indexOfFirst { it.id == id } } ?: -1
                    val selPlot = if (selIdx >= 0) orderedPlots[selIdx] else null
                    if (selPlot != null) {
                        BackHandler { vm.openPlot(null) }
                        PlotEditorScreen(
                            vm = vm,
                            original = selPlot,
                            currentIndex = selIdx,
                            totalCount = orderedPlots.size,
                            onSaveNext = if (selIdx < orderedPlots.lastIndex) ({ vm.openPlot(orderedPlots[selIdx + 1].id) }) else null,
                            onClose = { vm.openPlot(null) },
                        )
                        return@Column
                    }
                    TabRow(
                        selectedTabIndex = tab,
                        containerColor = CadColors.Surface,
                        contentColor = CadColors.Gold,
                        indicator = { tabPositions ->
                            if (tab < tabPositions.size) {
                                TabRowDefaults.SecondaryIndicator(
                                    modifier = Modifier.tabIndicatorOffset(tabPositions[tab]),
                                    color = CadColors.Gold,
                                    height = 2.5.dp,
                                )
                            }
                        },
                        divider = { HorizontalDivider(color = CadColors.Border, thickness = 0.8.dp) },
                    ) {
                        val tabs = listOf("নকশা", "প্লট ও মাপ", "দাগ তালিকা", "মডেল")
                        tabs.forEachIndexed { idx, title ->
                            Tab(
                                selected = tab == idx,
                                onClick = { tab = idx },
                                modifier = Modifier.testTag("tab_$idx"),
                                text = {
                                    Text(
                                        title,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        fontWeight = if (tab == idx) FontWeight.Bold else FontWeight.Medium,
                                        color = if (tab == idx) CadColors.Gold else CadColors.TextSecondary,
                                    )
                                },
                            )
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        when (tab) {
                            0 -> CadMapCanvas(
                                vm = vm,
                                result = s.result,
                                onOpenReview = { tab = 2 },
                            )
                            1 -> PlotListScreen(vm)
                            2 -> DagListScreen(vm)
                            else -> ModelScreen(vm, launch)
                        }
                    }
                }
            }
        }
    }

    if (isDone && needsScaleConfirmation) {
        ScaleGateDialog(
            docName = docName,
            onConfirm = { fpi -> vm.confirmScale(fpi) },
        )
    }

    if (showScaleSheet && isDone && !needsScaleConfirmation) {
        ScaleSettingsSheet(
            vm = vm,
            onDismiss = { showScaleSheet = false },
        )
    }

    if (showExportSheet && isDone) {
        val plots by vm.plots.collectAsState()
        val dags by vm.dags.collectAsState()
        val ftPerPx = scaleState.ftPerPx(vm.mmPerPx)
        val totalDec = remember(plots, ftPerPx) {
            plots.sumOf { PlotMeasure.shoelacePx(it.pts) * ftPerPx * ftPerPx / 435.6 }
        }
        ExportSheet(
            plotCount = plots.size,
            totalDecimal = totalDec,
            dagCount = dags.count { it.value.isNotEmpty() },
            onExport = { kind -> vm.exportSingle(kind, launch) },
            onDismiss = { showExportSheet = false },
        )
    }
}
