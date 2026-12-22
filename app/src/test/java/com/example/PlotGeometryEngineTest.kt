package com.example

import com.example.ui.planning.PlanningPlot
import com.example.ui.planning.PlanningPoint
import com.example.ui.planning.PlotGeometryEngine
import com.example.ui.planning.RoadOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlotGeometryEngineTest {

    private fun rectanglePlot(w: Double = 100.0, h: Double = 40.0, reversed: Boolean = false): PlanningPlot {
        val pts = listOf(
            PlanningPoint(0.0, 0.0),
            PlanningPoint(w, 0.0),
            PlanningPoint(w, h),
            PlanningPoint(0.0, h),
        )
        return PlanningPlot(
            id = "rect",
            label = "Rect",
            points = if (reversed) pts.reversed() else pts,
        )
    }

    @Test
    fun middleRoad_threeEqualParts_producesEqualPlotAreas() {
        val plot = rectanglePlot(100.0, 40.0)
        val res = PlotGeometryEngine.subdividePlotDetailed(
            plot = plot,
            refEdgeIndex = 1, // vertical edge (100,0)->(100,40), cuts along X
            weights = listOf(1.0, 1.0, 1.0),
            customNames = listOf("P1", "P2", "P3"),
            roadOption = RoadOption.MIDDLE,
            roadWidthFt = 10.0,
        )
        val parcels = res.pieces.filterNot { it.isRoad }
        val roads = res.pieces.filter { it.isRoad }
        assertEquals(3, parcels.size)
        assertEquals(1, roads.size)
        assertEquals(0.0, res.errorSqFt, 0.05)

        val expectedEach = (4000.0 - res.roadAreaSqFt) / 3.0
        parcels.forEach { p ->
            assertEquals(expectedEach, PlotGeometryEngine.areaSqFeet(p.points), 0.1)
        }
    }

    @Test
    fun middleRoad_unequalWeights25_75_matchesRequestedRatio() {
        val plot = rectanglePlot(100.0, 40.0)
        val res = PlotGeometryEngine.subdividePlotDetailed(
            plot = plot,
            refEdgeIndex = 1,
            weights = listOf(25.0, 75.0),
            customNames = listOf("P1", "P2"),
            roadOption = RoadOption.MIDDLE,
            roadWidthFt = 8.0,
        )
        val parcels = res.pieces.filterNot { it.isRoad }
        assertEquals(2, parcels.size)
        assertEquals(0.0, res.errorSqFt, 0.05)

        val net = res.originalAreaSqFt - res.roadAreaSqFt
        val a1 = PlotGeometryEngine.areaSqFeet(parcels[0].points)
        val a2 = PlotGeometryEngine.areaSqFeet(parcels[1].points)
        assertEquals(net * 0.25, a1, 0.1)
        assertEquals(net * 0.75, a2, 0.1)
    }

    @Test
    fun middleRoad_threeUnequalWeights_10_10_80_matchesRequestedRatio() {
        val plot = rectanglePlot(100.0, 40.0)
        val res = PlotGeometryEngine.subdividePlotDetailed(
            plot = plot,
            refEdgeIndex = 1,
            weights = listOf(10.0, 10.0, 80.0),
            customNames = listOf("P1", "P2", "P3"),
            roadOption = RoadOption.MIDDLE,
            roadWidthFt = 10.0,
        )
        val parcels = res.pieces.filterNot { it.isRoad }
        assertEquals(3, parcels.size)
        assertEquals(0.0, res.errorSqFt, 0.05)

        val net = res.originalAreaSqFt - res.roadAreaSqFt
        assertEquals(net * 0.10, PlotGeometryEngine.areaSqFeet(parcels[0].points), 0.1)
        assertEquals(net * 0.10, PlotGeometryEngine.areaSqFeet(parcels[1].points), 0.1)
        assertEquals(net * 0.80, PlotGeometryEngine.areaSqFeet(parcels[2].points), 0.1)
    }

    @Test
    fun middleRoad_taperedTriangle_balancesLeftAndRightExactly() {
        val tri = PlanningPlot(
            id = "tri",
            label = "Triangle",
            points = listOf(
                PlanningPoint(0.0, 0.0),
                PlanningPoint(80.0, 0.0),
                PlanningPoint(40.0, 60.0),
            ),
        )
        val res = PlotGeometryEngine.subdividePlotDetailed(
            plot = tri,
            refEdgeIndex = 0, // parallel to wide base
            weights = listOf(1.0, 1.0),
            customNames = listOf("BaseSide", "ApexSide"),
            roadOption = RoadOption.MIDDLE,
            roadWidthFt = 8.0,
        )
        val parcels = res.pieces.filterNot { it.isRoad }
        val roads = res.pieces.filter { it.isRoad }
        assertEquals(2, parcels.size)
        assertEquals(1, roads.size)
        assertEquals(0.0, res.errorSqFt, 0.1)

        val a1 = PlotGeometryEngine.areaSqFeet(parcels[0].points)
        val a2 = PlotGeometryEngine.areaSqFeet(parcels[1].points)
        assertEquals(a1, a2, 0.1)
    }

    @Test
    fun middleRoad_heavilyTaperedPlot_neverOverlapsAndPreservesRoad() {
        // Wide lump on left (x: 0..5, y: 0..100 -> area 500) + narrow tail (x: 5..100 -> area ~475)
        val skewed = PlanningPlot(
            id = "skewed",
            label = "Skewed",
            points = listOf(
                PlanningPoint(0.0, 0.0),
                PlanningPoint(100.0, 45.0),
                PlanningPoint(100.0, 55.0),
                PlanningPoint(0.0, 100.0),
            ),
        )
        val res = PlotGeometryEngine.subdividePlotDetailed(
            plot = skewed,
            refEdgeIndex = 3, // left vertical edge (x=0)
            weights = listOf(1.0, 1.0),
            customNames = listOf("L", "R"),
            roadOption = RoadOption.MIDDLE,
            roadWidthFt = 6.0,
        )
        val parcels = res.pieces.filterNot { it.isRoad }
        val roads = res.pieces.filter { it.isRoad }
        assertEquals(2, parcels.size)
        assertEquals(1, roads.size)
        assertTrue("Road must have positive area", res.roadAreaSqFt > 100.0)
        assertEquals(0.0, res.errorSqFt, 0.1)
        assertEquals(
            PlotGeometryEngine.areaSqFeet(parcels[0].points),
            PlotGeometryEngine.areaSqFeet(parcels[1].points),
            0.1,
        )
    }

    @Test
    fun thinPlot_doesNotCrashWhenSpanIsSmall() {
        val thin = rectanglePlot(w = 40.0, h = 4.0)
        val res = PlotGeometryEngine.subdividePlotDetailed(
            plot = thin,
            refEdgeIndex = 0, // span = 4.0 ft (< 5.7 ft threshold that previously threw!)
            weights = listOf(1.0, 1.0),
            customNames = listOf("A", "B"),
            roadOption = RoadOption.SIDE,
            roadWidthFt = 8.0,
        )
        assertEquals(0.0, res.errorSqFt, 0.1)
        assertNotNull(res.warningBn)
        assertTrue(res.pieces.size >= 2)
    }

    @Test
    fun reversedWinding_matchesSelectedReferenceEdgeAxis() {
        val ccw = rectanglePlot(w = 100.0, h = 40.0, reversed = false)
        val cw = rectanglePlot(w = 100.0, h = 40.0, reversed = true)
        // Edge 0 of cw is (0,0)->(0,40) (vertical, length 40)
        // Edge 3 of ccw is (0,40)->(0,0) (same physical vertical edge, length 40)
        val resCcw = PlotGeometryEngine.subdividePlotDetailed(
            plot = ccw,
            refEdgeIndex = 3,
            weights = listOf(1.0, 1.0),
            customNames = listOf("A", "B"),
            roadOption = RoadOption.SIDE,
            roadWidthFt = 10.0,
        )
        val resCw = PlotGeometryEngine.subdividePlotDetailed(
            plot = cw,
            refEdgeIndex = 0,
            weights = listOf(1.0, 1.0),
            customNames = listOf("A", "B"),
            roadOption = RoadOption.SIDE,
            roadWidthFt = 10.0,
        )
        // Road area should be identical (10 * 40 = 400 sq ft, NOT 10 * 100 = 1000 sq ft!)
        assertEquals(400.0, resCcw.roadAreaSqFt, 0.1)
        assertEquals(400.0, resCw.roadAreaSqFt, 0.1)
    }

    @Test
    fun selfIntersectingBowtie_isRejectedSafely() {
        val bowtie = PlanningPlot(
            id = "bowtie",
            label = "Bowtie",
            points = listOf(
                PlanningPoint(0.0, 0.0),
                PlanningPoint(40.0, 40.0),
                PlanningPoint(40.0, 0.0),
                PlanningPoint(0.0, 40.0),
            ),
        )
        val res = PlotGeometryEngine.subdividePlotDetailed(
            plot = bowtie,
            refEdgeIndex = null,
            weights = listOf(1.0, 1.0),
            customNames = listOf("A", "B"),
            roadOption = RoadOption.NONE,
        )
        assertEquals(1, res.pieces.size)
        assertEquals("bowtie", res.pieces.first().id)
        assertNotNull(res.warningBn)
    }

    @Test
    fun estimateSubdivisionAreas_matchesActualSubdivisionResult() {
        val plot = rectanglePlot(100.0, 50.0)
        val weights = listOf(20.0, 30.0, 50.0)
        val est = PlotGeometryEngine.estimateSubdivisionAreas(
            plot = plot,
            refEdgeIndex = 1,
            weights = weights,
            roadOption = RoadOption.MIDDLE,
            roadWidthFt = 12.0,
        )
        val res = PlotGeometryEngine.subdividePlotDetailed(
            plot = plot,
            refEdgeIndex = 1,
            weights = weights,
            customNames = listOf("A", "B", "C"),
            roadOption = RoadOption.MIDDLE,
            roadWidthFt = 12.0,
        )
        assertEquals(res.roadAreaSqFt, est.roadAreaSqFt, 0.01)
        assertEquals(res.originalAreaSqFt - res.roadAreaSqFt, est.netPlotAreaSqFt, 0.01)
    }
}
