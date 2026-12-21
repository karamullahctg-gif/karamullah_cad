package com.example.ui.planning

import android.graphics.Color
import com.example.model.toBengaliDigits
import java.util.UUID

data class PlanningPoint(val x: Double, val y: Double)

data class PlanningPlot(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val subLabel: String = "",
    val colorArgb: Int = Color.parseColor("#CCF2E3"),
    val strokeArgb: Int = Color.parseColor("#1D3B3A"),
    val points: List<PlanningPoint>,
    val isRoad: Boolean = false,
)

data class PlanningNote(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val x: Double,
    val y: Double,
)

data class SavedPlanningProject(
    val id: String,
    val name: String,
    val timestampMillis: Long,
    val plotCount: Int,
    val totalDecimal: Double,
    val payloadJson: String,
)

enum class PlanningTab(val labelBn: String) {
    CANVAS("ক্যানভাস ও ড্রয়িং"),
    TABLE("প্লটের মাপ ও তালিকা"),
}

enum class PlanningTool {
    MOVE,
    MOVE_WHOLE_PLOT,
    DRAW_PLOT,
    DRAW_ROAD,
    TAPE_MEASURE,
    SPLIT_TWO_POINT,
    DIRECT_CUT,
    ADD_VERTEX,
}

enum class PlanningTableFilter(val labelBn: String) {
    ALL("সব"),
    PLOTS_ONLY("শুধু প্লট"),
    ROADS_ONLY("শুধু রাস্তা"),
}

enum class PlanningUnit(val labelBn: String, val shortBn: String) {
    FEET("ফুট", "'"),
    KORI("কড়ি", " কড়ি"),
    METER("মিটার", " মি.");

    fun format(feet: Double): String = when (this) {
        FEET -> "${toBengaliDigits("%.1f".format(feet))}'"
        KORI -> "${toBengaliDigits("%.1f".format(feet * 1.5151515))} কড়ি"
        METER -> "${toBengaliDigits("%.1f".format(feet * 0.3048))} মি."
    }

    fun formatValueOnly(feet: Double): String = when (this) {
        FEET -> toBengaliDigits("%.1f".format(feet))
        KORI -> toBengaliDigits("%.1f".format(feet * 1.5151515))
        METER -> toBengaliDigits("%.1f".format(feet * 0.3048))
    }

    fun next(): PlanningUnit {
        val all = entries
        return all[(all.indexOf(this) + 1) % all.size]
    }
}

enum class PlanningAreaUnit(val labelBn: String, val sqFeetDivisor: Double, val decimals: Int) {
    DECIMAL("শতক", 435.6, 3),
    SQ_FEET("বর্গফুট", 1.0, 1),
    KATHA("কাঠা", 720.0, 3),
    BIGHA("বিঘা", 14400.0, 3),
    ACRE("একর", 43560.0, 4);

    fun format(sqFeet: Double): String {
        val v = sqFeet / sqFeetDivisor
        return "${toBengaliDigits("%.${decimals}f".format(v))} $labelBn"
    }
}

enum class DivisionMode(val labelBn: String) {
    EQUAL("সমানভাবে"),
    BY_AREA("পরিমাণ দিয়ে"),
    BY_PERCENT("পার্সেন্ট দিয়ে"),
}

enum class RoadOption(val labelBn: String) {
    NONE("রাস্তা ছাড়া"),
    SIDE("পাশে রাস্তা"),
    MIDDLE("মাঝে রাস্তা"),
}

enum class PlotTemplate(val titleBn: String, val subtitleBn: String) {
    RECTANGLE("আয়তাকার প্লট", "৩০ × ৪০ ফুট সাধারণ প্লট"),
    SQUARE("বর্গাকার প্লট", "৩০ × ৩০ ফুট নিখুঁত চতুর্ভুজ"),
    ROAD("রাস্তা / প্যাসেজ", "১০ ফুট চওড়া × ৫০ ফুট"),
    L_SHAPE("L-আকৃতির প্লট", "কোণ বিশিষ্ট ৬-বাহু লেআউট"),
    TRIANGLE("ত্রিভুজাকার প্লট", "৩-কোণা জমি বা প্লট"),
    PENTAGON("বহুভুজ প্লট", "৫-বাহু বিশিষ্ট জটিল সীমানা"),
}

val PLANNING_FILL_PALETTE = listOf(
    Color.parseColor("#C8F0DF") to Color.parseColor("#1B4D3E"),
    Color.parseColor("#DCEBFF") to Color.parseColor("#1B3F72"),
    Color.parseColor("#FFE8CC") to Color.parseColor("#7A4100"),
    Color.parseColor("#EEDBFF") to Color.parseColor("#4D1E75"),
    Color.parseColor("#FFF4C2") to Color.parseColor("#6E5400"),
    Color.parseColor("#FFDCE4") to Color.parseColor("#781D34"),
)

val ROAD_WIDTH_PRESETS_FT = listOf(6.0, 8.0, 10.0, 12.0, 16.0)
val ROAD_FILL_COLOR = Color.parseColor("#E2E8F0")
val ROAD_STROKE_COLOR = Color.parseColor("#475569")

data class PlanningPrintOptions(
    val projectTitle: String = "প্লট প্ল্যানিং ও ভাগবণ্টন রিপোর্ট",
    val mouzaName: String = "",
    val jlNo: String = "",
    val surveyorNote: String = "",
    val showDiagonals: Boolean = false,
    val showAngles: Boolean = false,
    val selectedOnly: Boolean = false,
)

data class PlotPlanningUiState(
    val projectName: String = "নতুন প্ল্যানিং প্রজেক্ট",
    val activeTab: PlanningTab = PlanningTab.CANVAS,
    val activeTool: PlanningTool = PlanningTool.MOVE,
    val tableFilter: PlanningTableFilter = PlanningTableFilter.ALL,
    val tableSearchQuery: String = "",
    val unit: PlanningUnit = PlanningUnit.FEET,
    val northAngleDeg: Float = 0f,
    val showGrid: Boolean = true,
    val showDiagonals: Boolean = false,
    val showAngles: Boolean = false,
    val showBearings: Boolean = false,
    val snapEnabled: Boolean = true,
    val defaultRoadWidthFt: Double = 8.0,
    val plots: List<PlanningPlot> = listOf(defaultSamplePlot()),
    val originalPlots: List<PlanningPlot> = listOf(defaultSamplePlot()),
    val selectedPlotIndex: Int = 0,
    val selectedTableIds: Set<String> = emptySet(),
    val notes: List<PlanningNote> = emptyList(),
    val drawingPoints: List<PlanningPoint> = emptyList(),
    val tapePoints: List<PlanningPoint> = emptyList(),
    val splitPoints: List<PlanningPoint> = emptyList(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val showSubdivideSheet: Boolean = false,
    val showAddTemplateSheet: Boolean = false,
    val showDesignBySidesDialog: Boolean = false,
    val showAddNoteDialog: Boolean = false,
    val showPlotEditDialog: Boolean = false,
    val showProjectsSheet: Boolean = false,
    val showPrintDialog: Boolean = false,
    val showConfirmClearDialog: Boolean = false,
    val showConfirmResetDialog: Boolean = false,
    val showOverflowMenu: Boolean = false,
    val pendingNotePosition: PlanningPoint? = null,
    val savedProjects: List<SavedPlanningProject> = emptyList(),
    val printOptions: PlanningPrintOptions = PlanningPrintOptions(),
    val statusMessage: String? = null,
    val cameraResetVersion: Int = 0,
) {
    val selectedPlot: PlanningPlot?
        get() = plots.getOrNull(selectedPlotIndex) ?: plots.firstOrNull()
    val totalAreaSqFeet: Double
        get() = plots.filterNot { it.isRoad }.sumOf { PlotGeometryEngine.areaSqFeet(it.points) }
    val totalRoadAreaSqFeet: Double
        get() = plots.filter { it.isRoad }.sumOf { PlotGeometryEngine.areaSqFeet(it.points) }
    val nonRoadPlotCount: Int
        get() = plots.count { !it.isRoad }
    val roadCount: Int
        get() = plots.count { it.isRoad }
    val tapeDistanceFeet: Double
        get() = PlotGeometryEngine.polylineLength(tapePoints)
    val hasAnySelfIntersection: Boolean
        get() = plots.any { PlotGeometryEngine.hasSelfIntersection(it.points) }

    companion object {
        fun defaultSamplePlot(): PlanningPlot = PlanningPlot(
            id = "plot_default_1",
            label = "দাগ ১",
            subLabel = "দাগ: দাগ ১",
            colorArgb = PLANNING_FILL_PALETTE[0].first,
            strokeArgb = PLANNING_FILL_PALETTE[0].second,
            points = listOf(
                PlanningPoint(-18.0, -18.0),
                PlanningPoint(14.0, -8.0),
                PlanningPoint(21.0, -1.0),
                PlanningPoint(15.0, 5.0),
                PlanningPoint(9.0, 4.5),
                PlanningPoint(-1.5, 19.5),
                PlanningPoint(-24.0, 2.0),
            ),
        )
    }
}
