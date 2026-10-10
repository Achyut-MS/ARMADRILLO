package org.armadillo.mobile.feature.map

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.armadillo.mobile.core.math.ScreenPoint
import org.armadillo.mobile.core.math.ViewportState
import org.armadillo.mobile.core.model.*
import org.armadillo.mobile.core.session.AppState
import org.armadillo.mobile.core.session.SessionRepository
import org.armadillo.mobile.core.transport.ReplayTransportClient
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.system.measureTimeMillis

@OptIn(ExperimentalCoroutinesApi::class)
class MapRendererTest {

    private fun loadGoldenSessionFile(name: String): String {
        val candidates = listOf(
            File("../../Mapping/golden_sessions/$name"),
            File("../Mapping/golden_sessions/$name"),
            File("Mapping/golden_sessions/$name"),
            File("../../../Mapping/golden_sessions/$name")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: throw IllegalArgumentException("Could not find golden session $name")
        return file.readText(Charsets.UTF_8)
    }

    @Test
    fun testGenerateRenderModelComponents() {
        val viewport = ViewportState(
            centerWorldXm = 0.0,
            centerWorldYm = 0.0,
            scalePxPerM = 50f,
            canvasWidthPx = 1000f,
            canvasHeightPx = 800f
        )

        val appState = AppState(
            latestState = StatePacket(
                sequence = 10,
                timestamp_ms = 1720000001000,
                position = PositionM(2.0, 1.0),
                heading_deg = 90.0,
                distance_m = 2.5,
                anchor_id = "LM-01",
                drift_since_anchor_m = 0.15
            ),
            pathPoints = listOf(
                PositionM(0.0, 0.0),
                PositionM(1.0, 0.0),
                PositionM(2.0, 1.0)
            ),
            landmarks = listOf(
                LandmarkAppliedEvent(
                    id = "LM-01",
                    name = "Tee Joint",
                    x_m = 2.0,
                    y_m = 1.0,
                    correction_m = 0.045
                )
            ),
            hazards = listOf(
                HazardData(hazardClass = "crack", confidence = 0.92, x_m = 1.0, y_m = 0.0),
                HazardData(hazardClass = "mutant_slug", confidence = 0.77, x_m = 1.5, y_m = 0.5)
            )
        )

        val model = MapRenderer.generateRenderModel(appState, viewport, isStale = false, positionAgeSec = 0.2)

        // 1. Path Polyline
        assertEquals(3, model.pathPolyline.size)

        // 2. Start Marker
        assertNotNull(model.startMarker)
        assertEquals(500f, model.startMarker!!.center.x, 1e-3f)
        assertEquals(400f, model.startMarker!!.center.y, 1e-3f)

        // 3. Robot Marker
        assertNotNull(model.robotMarker)
        val expectedRobotScreen = viewport.worldToScreen(2.0, 1.0)
        assertEquals(expectedRobotScreen.x, model.robotMarker!!.screenPosition.x, 1e-3f)
        assertEquals(expectedRobotScreen.y, model.robotMarker!!.screenPosition.y, 1e-3f)
        assertEquals(270f, model.robotMarker!!.headingDeg, 1e-3f) // 90 deg CCW in world -> 270 deg CW on screen (pointing up)
        assertFalse(model.robotMarker!!.isStale)
        assertEquals(MapColor.RobotVibrant, model.robotMarker!!.fillColor)
        assertEquals(4, model.robotMarker!!.polygonVertices.size)

        // 4. Landmarks
        assertEquals(1, model.landmarkMarkers.size)
        assertEquals("LM-01", model.landmarkMarkers[0].id)
        assertTrue(model.landmarkMarkers[0].labelText.contains("0.045"))

        // 5. Hazards
        assertEquals(2, model.hazardMarkers.size)
        // Known hazard
        val crackHz = model.hazardMarkers.first { it.hazardClass == "crack" }
        assertTrue(crackHz.isKnownClass)
        assertEquals(MapColor.HazardAlert, crackHz.color)
        assertTrue(crackHz.labelText.contains("CRACK (92%)"))

        // Unknown hazard
        val slugHz = model.hazardMarkers.first { it.hazardClass == "mutant_slug" }
        assertFalse(slugHz.isKnownClass)
        assertEquals(MapColor.HazardUnknown, slugHz.color)
        assertTrue(slugHz.labelText.contains("UNKNOWN: mutant_slug (77%)"))

        // 6. Drift uncertainty circle
        assertNotNull(model.driftUncertaintyCircle)
        assertEquals(0.15f * 50f, model.driftUncertaintyCircle!!.radiusPx, 1e-3f)

        // 7. Grid & Scale bar
        assertTrue(model.gridLines.isNotEmpty())
        assertNotNull(model.scaleBar)

        // 8. Disclaimer label
        assertNotNull(model.disclaimer)
        assertEquals("Map is an ESTIMATED path, not pipe geometry", model.disclaimer!!.text)
    }

    @Test
    fun testStaleRenderingDegradation() {
        val viewport = ViewportState(canvasWidthPx = 800f, canvasHeightPx = 600f)
        val state = AppState(
            latestState = StatePacket(
                sequence = 5,
                timestamp_ms = 1000,
                position = PositionM(1.0, 0.0),
                heading_deg = 0.0,
                distance_m = 1.0
            )
        )

        // Render with position age = 3.2s (> 1.5s default threshold)
        val model = MapRenderer.generateRenderModel(state, viewport, isStale = false, positionAgeSec = 3.2)
        assertNotNull(model.robotMarker)
        assertTrue(model.robotMarker!!.isStale)
        assertEquals(MapColor.RobotStale, model.robotMarker!!.fillColor)
        assertEquals(StrokeStyle.DASHED, model.robotMarker!!.style)
        assertNotNull(model.robotMarker!!.staleLabel)
        assertTrue(model.robotMarker!!.staleLabel!!.contains("POSITION STALE (3.2s)"))
    }

    @Test
    fun testConfigurableStaleThreshold() {
        val viewport = ViewportState(canvasWidthPx = 800f, canvasHeightPx = 600f)
        val state = AppState(
            latestState = StatePacket(
                sequence = 5,
                timestamp_ms = 1000,
                position = PositionM(1.0, 0.0),
                heading_deg = 0.0,
                distance_m = 1.0
            )
        )

        // Case 1: Timeout set to 3.0s, age is 2.0s -> NOT stale
        val modelFresh = MapRenderer.generateRenderModel(
            state, viewport, isStale = false, positionAgeSec = 2.0, staleTimeoutSec = 3.0
        )
        assertNotNull(modelFresh.robotMarker)
        assertFalse(modelFresh.robotMarker!!.isStale)
        assertEquals(MapColor.RobotVibrant, modelFresh.robotMarker!!.fillColor)

        // Case 2: Timeout set to 3.0s, age is 3.5s -> IS stale
        val modelStaleLong = MapRenderer.generateRenderModel(
            state, viewport, isStale = false, positionAgeSec = 3.5, staleTimeoutSec = 3.0
        )
        assertNotNull(modelStaleLong.robotMarker)
        assertTrue(modelStaleLong.robotMarker!!.isStale)

        // Case 3: Timeout set to 0.5s, age is 0.8s -> IS stale
        val modelStaleShort = MapRenderer.generateRenderModel(
            state, viewport, isStale = false, positionAgeSec = 0.8, staleTimeoutSec = 0.5
        )
        assertNotNull(modelStaleShort.robotMarker)
        assertTrue(modelStaleShort.robotMarker!!.isStale)
    }

    @Test
    fun testPathDecimationPerformanceWith5kPoints() {
        val viewport = ViewportState(
            centerWorldXm = 0.0,
            centerWorldYm = 0.0,
            scalePxPerM = 50f,
            canvasWidthPx = 1080f,
            canvasHeightPx = 1920f
        )

        // Create 5,000 points closely spaced (e.g. 1mm increments along X)
        val points = ArrayList<PositionM>(5000)
        for (i in 0 until 5000) {
            points.add(PositionM(i * 0.001, 0.0))
        }

        var decimated: List<ScreenPoint> = emptyList()
        val durationMs = measureTimeMillis {
            decimated = PathDecimator.decimateForDrawing(points, viewport, minScreenDistanceSqPx = 4f)
        }

        // Must run well under 16ms (60fps requirement)
        assertTrue(durationMs < 20, "Decimation took too long: ${durationMs}ms")
        assertTrue(decimated.size < points.size, "Decimated size should be smaller than original 5k")
        assertTrue(decimated.isNotEmpty())
        // Start and end points preserved
        assertEquals(viewport.worldToScreen(points.first()).x, decimated.first().x, 1e-3f)
        assertEquals(viewport.worldToScreen(points.last()).x, decimated.last().x, 1e-3f)
        // Original stored list remains completely untouched
        assertEquals(5000, points.size)
    }

    @Test
    fun testGesturesWithController() {
        val controller = MapGestureController(
            ViewportState(centerWorldXm = 0.0, centerWorldYm = 0.0, scalePxPerM = 50f, canvasWidthPx = 800f, canvasHeightPx = 600f)
        )

        assertTrue(controller.viewport.isFollowingRobot)

        // 1. Pan disables follow
        controller.onPan(50f, 20f)
        assertFalse(controller.viewport.isFollowingRobot)

        // 2. Pinch zoom
        val scaleBefore = controller.viewport.scalePxPerM
        controller.onPinchZoom(400f, 300f, 1.5f)
        assertEquals(scaleBefore * 1.5f, controller.viewport.scalePxPerM, 1e-3f)

        // 3. Reset view re-enables follow
        controller.onResetView(listOf(PositionM(0.0, 0.0), PositionM(5.0, 5.0)))
        assertTrue(controller.viewport.isFollowingRobot)

        // 4. Toggle follow
        controller.toggleFollow()
        assertFalse(controller.viewport.isFollowingRobot)
        controller.toggleFollow()
        assertTrue(controller.viewport.isFollowingRobot)
    }

    @Test
    fun testReplayGoldenSessionsAssertRenderedRobotPosition() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val sessions = listOf(
            "straight_line.json" to PositionM(0.5, 0.0),
            "ninety_degree_turn.json" to PositionM(0.2, 0.204),
            "s_turn.json" to PositionM(0.315, -0.07),
            "stop_start.json" to PositionM(0.4, 0.0),
            "landmark_reset.json" to PositionM(0.2, 0.1)
        )

        val viewport = ViewportState(
            centerWorldXm = 0.0,
            centerWorldYm = 0.0,
            scalePxPerM = 100f,
            canvasWidthPx = 1000f,
            canvasHeightPx = 800f
        )

        for ((fileName, expectedFinalPos) in sessions) {
            val json = loadGoldenSessionFile(fileName)
            val client = ReplayTransportClient.fromGoldenSessionJson(json, speedMultiplier = 0.0, scope = scope)
            val repo = SessionRepository(client, scope = scope)

            repo.connect()
            scope.advanceUntilIdle()

            val state = repo.appState.value
            val model = MapRenderer.generateRenderModel(state, viewport)

            assertNotNull(model.robotMarker, "Robot marker must be generated for $fileName")

            val expectedScreen = viewport.worldToScreen(expectedFinalPos.x_m, expectedFinalPos.y_m)
            val actualScreen = model.robotMarker!!.screenPosition

            assertEquals(expectedScreen.x, actualScreen.x, 0.5f, "Rendered X mismatch for $fileName")
            assertEquals(expectedScreen.y, actualScreen.y, 0.5f, "Rendered Y mismatch for $fileName")
        }
    }

    @Test
    fun testMethaneAndSimulatedH2SHazardsRenderSimulatedTag() {
        val viewport = ViewportState(canvasWidthPx = 1000f, canvasHeightPx = 800f)
        val appState = AppState(
            hazards = listOf(
                HazardData(hazardClass = "methane", confidence = 0.88, x_m = 1.0, y_m = 0.0, simulated = false),
                HazardData(hazardClass = "H2S", confidence = 0.95, x_m = 2.0, y_m = 0.5, simulated = true)
            )
        )

        val model = MapRenderer.generateRenderModel(appState, viewport)
        assertEquals(2, model.hazardMarkers.size)

        val methaneMarker = model.hazardMarkers.first { it.hazardClass == "methane" }
        assertTrue(methaneMarker.isKnownClass)
        assertFalse(methaneMarker.isSimulated)
        assertEquals("METHANE (88%)", methaneMarker.labelText)

        val h2sMarker = model.hazardMarkers.first { it.hazardClass == "H2S" }
        assertTrue(h2sMarker.isKnownClass)
        assertTrue(h2sMarker.isSimulated)
        assertTrue(h2sMarker.labelText.startsWith("[SIMULATED]"), "Label must show [SIMULATED] tag")
        assertEquals("[SIMULATED] H2S (95%)", h2sMarker.labelText)
    }
}
