package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import com.example.ui.pantograph.PantographScreen
import com.example.ui.autodag.AutoDagScreen
import com.example.ui.digitize.MapDigitizeScreen
import com.example.ui.hub.HomeDashboardScreen
import com.example.ui.mapnoksha.MapNokshaScreen
import com.example.ui.common.MeasuredPlot
import com.example.ui.planning.PlotPlanningScreen
import com.example.ui.surveytools.DivisionToolsScreen
import com.example.ui.surveytools.ShapeToolsScreen
import com.example.ui.surveytools.SurveyToolCategory
import com.example.ui.surveytools.SurveyToolId
import com.example.ui.surveytools.TrackingToolsScreen
import com.example.ui.theme.PantographTheme
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SurveyNavy
import com.mouza.vectorizer.ui.MouzaVectorScreen

private enum class AppDestination {
    HUB,
    PANTOGRAPH,
    MAP_NOKSHA,
    PLOT_PLANNING,
    AUTO_DAG,
    MAP_DIGITIZE,
    MOUZA_VECTOR,
    SURVEY_TOOL,
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(SurveyNavy.toArgb()),
            navigationBarStyle = SystemBarStyle.light(PureWhite.toArgb(), PureWhite.toArgb()),
        )
        setContent {
            PantographTheme {
                var currentDestination by rememberSaveable { mutableStateOf(AppDestination.HUB) }
                var planningReturnTo by rememberSaveable { mutableStateOf(AppDestination.HUB) }
                var pendingPlanningPlot by remember { mutableStateOf<MeasuredPlot?>(null) }
                var activeSurveyToolId by rememberSaveable { mutableStateOf(SurveyToolId.QUAD.id) }

                Crossfade(
                    targetState = currentDestination,
                    animationSpec = tween(durationMillis = 200),
                    label = "hub_destination_transition",
                ) { destination ->
                    when (destination) {
                        AppDestination.HUB -> HomeDashboardScreen(
                            onOpenPantograph = { currentDestination = AppDestination.PANTOGRAPH },
                            onOpenMapNoksha = { currentDestination = AppDestination.MAP_NOKSHA },
                            onOpenPlotPlanning = {
                                pendingPlanningPlot = null
                                planningReturnTo = AppDestination.HUB
                                currentDestination = AppDestination.PLOT_PLANNING
                            },
                            onOpenAutoDag = { currentDestination = AppDestination.AUTO_DAG },
                            onOpenMapDigitize = { currentDestination = AppDestination.MAP_DIGITIZE },
                            onOpenMouzaVector = { currentDestination = AppDestination.MOUZA_VECTOR },
                            onOpenSurveyTool = { tool ->
                                activeSurveyToolId = tool.id
                                currentDestination = AppDestination.SURVEY_TOOL
                            },
                        )
                        AppDestination.PANTOGRAPH -> PantographScreen(
                            onBackToHub = { currentDestination = AppDestination.HUB },
                        )
                        AppDestination.MAP_NOKSHA -> MapNokshaScreen(
                            onBackToHub = { currentDestination = AppDestination.HUB },
                            onOpenPlanning = { plot ->
                                pendingPlanningPlot = plot
                                planningReturnTo = AppDestination.MAP_NOKSHA
                                currentDestination = AppDestination.PLOT_PLANNING
                            },
                        )
                        AppDestination.PLOT_PLANNING -> {
                            val returnLabel = when (planningReturnTo) {
                                AppDestination.AUTO_DAG -> "অটো দাগে ফিরুন"
                                AppDestination.MAP_DIGITIZE -> "ডিজিটালাইজডে ফিরুন"
                                AppDestination.MAP_NOKSHA -> "নকশায় ফিরুন"
                                else -> null
                            }
                            PlotPlanningScreen(
                                importedPlot = pendingPlanningPlot,
                                onConsumeImportedPlot = { pendingPlanningPlot = null },
                                returnLabelBn = returnLabel,
                                onBack = { currentDestination = planningReturnTo },
                            )
                        }
                        AppDestination.AUTO_DAG -> AutoDagScreen(
                            onBackToHub = { currentDestination = AppDestination.HUB },
                            onOpenPlanning = { plot ->
                                pendingPlanningPlot = plot
                                planningReturnTo = AppDestination.AUTO_DAG
                                currentDestination = AppDestination.PLOT_PLANNING
                            },
                        )
                        AppDestination.MAP_DIGITIZE -> MapDigitizeScreen(
                            onBackToHub = { currentDestination = AppDestination.HUB },
                            onOpenPlanning = { plot ->
                                pendingPlanningPlot = plot
                                planningReturnTo = AppDestination.MAP_DIGITIZE
                                currentDestination = AppDestination.PLOT_PLANNING
                            },
                        )
                        AppDestination.MOUZA_VECTOR -> MouzaVectorScreen(
                            onBackToHub = { currentDestination = AppDestination.HUB },
                        )
                        AppDestination.SURVEY_TOOL -> {
                            val tool = SurveyToolId.fromId(activeSurveyToolId) ?: SurveyToolId.QUAD
                            when (tool.category) {
                                SurveyToolCategory.SHAPE_AREA -> ShapeToolsScreen(
                                    tool = tool,
                                    onBack = { currentDestination = AppDestination.HUB },
                                )
                                SurveyToolCategory.LAND_DIVISION -> DivisionToolsScreen(
                                    tool = tool,
                                    onBack = { currentDestination = AppDestination.HUB },
                                )
                                SurveyToolCategory.SURVEY_TRACKING -> TrackingToolsScreen(
                                    tool = tool,
                                    onBack = { currentDestination = AppDestination.HUB },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
