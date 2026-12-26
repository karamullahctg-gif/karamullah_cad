package com.mouza.vectorizer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.mouza.vectorizer.ui.MouzaOpenDialog
import com.mouza.vectorizer.ui.PlotEditorScreen
import com.mouza.vectorizer.ui.PlotListScreen
import com.mouza.vectorizer.ui.ProcessingScreen
import com.mouza.vectorizer.ui.SavedProjectsSheet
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
                    App(vm = vm, onBackToHub = null) { startActivity(it) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(
    vm: MainViewModel,
    onBackToHub: (() -> Unit)? = null,
    launch: (android.content.Intent) -> Unit,
) {
    val state by vm.state.collectAsState()
    val scanPreview by vm.scanPreview.collectAsState()
    val docName by vm.docName.collectAsState()
    val scaleState by vm.scale.collectAsState()
    val needsScaleConfirmation by vm.needsScaleConfirmation.collectAsState()
    val savedProjects by vm.savedProjects.collectAsState()

    var selectedPreset by remember { mutableStateOf(vm.preset) }
    var pendingScaleFpi by remember { mutableDoubleStateOf(scaleState.feetPerMapInch.coerceAtLeast(1.0)) }
    var scalePickedInDialog by remember { mutableStateOf(false) }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            vm.preset = selectedPreset
            vm.setScale(pendingScaleFpi)
            vm.process(uri)
        }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            vm.preset = selectedPreset
            vm.setScale(pendingScaleFpi)
            vm.process(uri)
        }
    }

    var tab by remember { mutableIntStateOf(0) }
    var isFullScreen by remember { mutableStateOf(false) }
    var showOpenDialog by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showScaleSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }

    val isDone = state is UiState.Done
    val selId by vm.selected.collectAsState()

    // নকশা খোলার পপ-আপে স্কেল বেছে নিলে প্রসেসিং শেষে সরাসরি সেই স্কেল নিশ্চিত করা
    LaunchedEffect(isDone, needsScaleConfirmation) {
        if (isDone && needsScaleConfirmation && scalePickedInDialog) {
            vm.confirmScale(pendingScaleFpi)
            scalePickedInDialog = false
        }
    }

    val scaleBadge = remember(scaleState.feetPerMapInch) {
        val inches = 5280.0 / scaleState.feetPerMapInch.coerceAtLeast(1.0)
        if (kotlin.math.abs(inches - kotlin.math.round(inches)) < 0.15) {
            "${BanglaDigits.toBn(kotlin.math.round(inches).toInt().toString())}\""
        } else {
            "১″=${BanglaDigits.toBn(scaleState.feetPerMapInch.toInt().toString())}′"
        }
    }

    val canHandleBack = isFullScreen || selId != null || state is UiState.Working || isDone || state is UiState.Error
    val handleBack: () -> Unit = {
        when {
            isFullScreen -> isFullScreen = false
            selId != null -> vm.openPlot(null)
            state is UiState.Working -> vm.cancelProcess()
            isDone -> { tab = 0; vm.closeMap() }
            state is UiState.Error -> vm.closeMap()
            else -> onBackToHub?.invoke()
        }
    }

    BackHandler(enabled = canHandleBack) {
        handleBack()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CadColors.Bg),
    ) {
        // একটাই একীভূত SurveyNavy হেডার বার (প্যান্টাগ্রাফের আদলে)
        Surface(
            color = CadColors.Navy,
            shadowElevation = 3.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBackToHub != null || canHandleBack) {
                    IconButton(
                        onClick = handleBack,
                        modifier = Modifier.testTag("header_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "পিছনে যান",
                            tint = CadColors.PureWhite,
                        )
                    }
                } else {
                    Spacer(Modifier.width(12.dp))
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                ) {
                    Text(
                        text = if (isDone) docName else "মৌজা ডিজিটালাইজড",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.5.sp,
                        ),
                        color = CadColors.PureWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isDone) {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { showScaleSheet = true }
                                .testTag("top_scale_badge"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                "স্কেল: $scaleBadge = ১ মাইল",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                                color = CadColors.PureWhite.copy(alpha = 0.85f),
                                maxLines = 1,
                            )
                            Icon(
                                Icons.Outlined.ArrowDropDown,
                                contentDescription = "স্কেল বদলান",
                                tint = CadColors.PureWhite.copy(alpha = 0.85f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else {
                        Text(
                            text = "স্ক্যান নকশা → ডিজিটাল ভেক্টর ও মাপ",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                            color = CadColors.PureWhite.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (!isDone) {
                    IconButton(
                        onClick = { showHistorySheet = true },
                        modifier = Modifier.testTag("saved_projects_header_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = "সংরক্ষিত নকশা",
                            tint = CadColors.PureWhite,
                        )
                    }
                } else if (selId == null) {
                    if (!isFullScreen) {
                        IconButton(
                            onClick = { showOpenDialog = true },
                            modifier = Modifier.testTag("top_new_map_button"),
                        ) {
                            Icon(
                                Icons.Outlined.AddPhotoAlternate,
                                contentDescription = "নতুন নকশা",
                                tint = CadColors.PureWhite,
                            )
                        }
                        IconButton(
                            onClick = { showExportSheet = true },
                            modifier = Modifier.testTag("top_export_button"),
                        ) {
                            Icon(
                                Icons.Outlined.FileDownload,
                                contentDescription = "এক্সপোর্ট",
                                tint = CadColors.PureWhite,
                            )
                        }
                        Surface(
                            color = CadColors.PureWhite.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CadColors.PureWhite.copy(alpha = 0.42f)),
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { isFullScreen = true }
                                .testTag("fullscreen_toggle_button"),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Fullscreen,
                                    contentDescription = "মেনু লুকান",
                                    tint = CadColors.PureWhite,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    } else {
                        Surface(
                            color = CadColors.PureWhite,
                            shape = RoundedCornerShape(50),
                            shadowElevation = 2.dp,
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable { isFullScreen = false }
                                .testTag("fullscreen_toggle_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Tune,
                                    contentDescription = "মেনু ও এডিট চালু করুন",
                                    tint = CadColors.Navy,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "মেনু ও এডিট",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                    ),
                                    color = CadColors.Navy,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        // মূল কনটেন্ট
        when (val s = state) {
            is UiState.Idle, is UiState.Error -> {
                val activeScaleLabel = remember(pendingScaleFpi) {
                    val inches = 5280.0 / pendingScaleFpi.coerceAtLeast(1.0)
                    if (kotlin.math.abs(inches - kotlin.math.round(inches)) < 0.15) {
                        "${BanglaDigits.toBn(kotlin.math.round(inches).toInt().toString())}\""
                    } else {
                        "১″=${BanglaDigits.toBn(pendingScaleFpi.toInt().toString())}′"
                    }
                }
                HomeScreen(
                    vm = vm,
                    err = s as? UiState.Error,
                    selectedScaleLabel = activeScaleLabel,
                    selectedPreset = selectedPreset,
                    onPick = { showOpenDialog = true },
                    onOpenHistory = { showHistorySheet = true },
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

                // প্যান্টাগ্রাফের মতো গোলাকার সেগমেন্টেড ট্যাব বার (ফুল-স্ক্রিন মোডে লুকিয়ে যাবে)
                AnimatedVisibility(
                    visible = !isFullScreen,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Surface(
                        color = CadColors.PureWhite,
                        shadowElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                        ) {
                            Surface(
                                color = CadColors.SegmentedTrackBg,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(3.dp),
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val tabs = listOf("① নকশা", "② প্লট", "③ দাগ", "④ মডেল")
                                    tabs.forEachIndexed { idx, title ->
                                        val selected = tab == idx
                                        val bg by animateColorAsState(
                                            targetValue = if (selected) CadColors.Navy else Color.Transparent,
                                            animationSpec = tween(160),
                                            label = "mouza_tab_bg_$idx",
                                        )
                                        val fg by animateColorAsState(
                                            targetValue = if (selected) CadColors.PureWhite else CadColors.TextSecondary,
                                            animationSpec = tween(160),
                                            label = "mouza_tab_fg_$idx",
                                        )
                                        Surface(
                                            color = bg,
                                            shape = RoundedCornerShape(11.dp),
                                            shadowElevation = if (selected) 2.dp else 0.dp,
                                            modifier = Modifier
                                                .weight(1f)
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(11.dp))
                                                .clickable { tab = idx }
                                                .testTag("tab_$idx"),
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 9.dp),
                                            ) {
                                                Text(
                                                    text = title,
                                                    fontSize = 11.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                    color = fg,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Box(Modifier.weight(1f)) {
                    when (tab) {
                        0 -> CadMapCanvas(
                            vm = vm,
                            result = s.result,
                            isFullScreen = isFullScreen,
                            onOpenReview = { tab = 2 },
                            onExportClick = { showExportSheet = true },
                        )
                        1 -> PlotListScreen(vm)
                        2 -> DagListScreen(vm)
                        else -> ModelScreen(vm, launch)
                    }
                }
            }
        }
    }

    if (showOpenDialog) {
        MouzaOpenDialog(
            selectedScaleFpi = pendingScaleFpi,
            selectedPreset = selectedPreset,
            onSelectScaleFpi = { pendingScaleFpi = it },
            onSelectPreset = { selectedPreset = it; vm.preset = it },
            onDismiss = { showOpenDialog = false },
            onPickPdf = {
                scalePickedInDialog = true
                pdfPicker.launch(arrayOf("application/pdf"))
            },
            onPickImage = {
                scalePickedInDialog = true
                imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
        )
    }

    if (showHistorySheet) {
        SavedProjectsSheet(
            projects = savedProjects,
            onOpenProject = { vm.loadProject(it) },
            onDeleteProject = { vm.deleteProject(it) },
            onDismiss = { showHistorySheet = false },
        )
    }

    if (isDone && needsScaleConfirmation && !scalePickedInDialog) {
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
