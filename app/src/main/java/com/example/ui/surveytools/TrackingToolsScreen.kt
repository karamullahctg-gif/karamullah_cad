package com.example.ui.surveytools

import androidx.compose.runtime.Composable

/**
 * Dispatcher for the 8 new ‘জরিপ ও ট্র্যাকিং টুলস’ tools.
 */
@Composable
fun TrackingToolsScreen(
    tool: SurveyToolId,
    onBack: () -> Unit,
) {
    when (tool) {
        SurveyToolId.SAT_LINE_MAP -> SatelliteLineMapScreen(tool, onBack)
        SurveyToolId.ANA_GONDA -> AnaGondaCalculatorScreen(tool, onBack)
        SurveyToolId.MUSLIM_FARAIZ -> MuslimFaraizScreen(tool, onBack)
        SurveyToolId.HINDU_DAYABHAG -> HinduDayabhagScreen(tool, onBack)
        SurveyToolId.SLOPE_ELEVATION -> SlopeElevationScreen(tool, onBack)
        SurveyToolId.LAND_SURVEY -> LandSurveyManagerScreen(tool, onBack)
        SurveyToolId.CS_BS_TRACKER -> CsBsTrackerScreen(tool, onBack)
        SurveyToolId.TOTAL_STATION_CAD -> TotalStationCadScreen(tool, onBack)
        else -> AnaGondaCalculatorScreen(tool, onBack)
    }
}
