package org.armadillo.mobile.core.math

import org.armadillo.mobile.core.model.PositionM
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.math.abs

class ViewportStateTest {

    @Test
    fun testWorldToScreenAndScreenToWorldRoundTrip() {
        val viewport = ViewportState(
            centerWorldXm = 1.5,
            centerWorldYm = -0.5,
            scalePxPerM = 100f,
            canvasWidthPx = 800f,
            canvasHeightPx = 600f
        )

        val testPoints = listOf(
            PositionM(0.0, 0.0),
            PositionM(1.5, -0.5), // Center
            PositionM(10.25, 4.75),
            PositionM(-5.5, -8.25)
        )

        for (pt in testPoints) {
            val screen = viewport.worldToScreen(pt.x_m, pt.y_m)
            val world = viewport.screenToWorld(screen.x, screen.y)

            assertEquals(pt.x_m, world.x_m, 1e-4, "Roundtrip X mismatch for $pt")
            assertEquals(pt.y_m, world.y_m, 1e-4, "Roundtrip Y mismatch for $pt")
        }
    }

    @Test
    fun testStraightPlusXPathRendersHorizontal() {
        val viewport = ViewportState(
            centerWorldXm = 0.0,
            centerWorldYm = 0.0,
            scalePxPerM = 50f,
            canvasWidthPx = 1000f,
            canvasHeightPx = 800f
        )

        val p0 = viewport.worldToScreen(0.0, 0.0)
        val p1 = viewport.worldToScreen(1.0, 0.0)
        val p2 = viewport.worldToScreen(2.0, 0.0)

        // All Y coords should be identical (horizontal line at screen center)
        assertEquals(400f, p0.y, 1e-3f)
        assertEquals(400f, p1.y, 1e-3f)
        assertEquals(400f, p2.y, 1e-3f)

        // X coords should increase to the right
        assertEquals(500f, p0.x, 1e-3f)
        assertEquals(550f, p1.x, 1e-3f)
        assertEquals(600f, p2.x, 1e-3f)
    }

    @Test
    fun testNinetyDegreeLeftTurnRendersUpward() {
        val viewport = ViewportState(
            centerWorldXm = 0.0,
            centerWorldYm = 0.0,
            scalePxPerM = 50f,
            canvasWidthPx = 1000f,
            canvasHeightPx = 800f
        )

        val pOrigin = viewport.worldToScreen(0.0, 0.0)
        val pLeft = viewport.worldToScreen(0.0, 1.0) // +Y is 90 deg left

        // Moving in +Y must decrease screen Y (moving visually upward towards y=0)
        assertEquals(400f, pOrigin.y, 1e-3f)
        assertEquals(350f, pLeft.y, 1e-3f)
        assertTrue(pLeft.y < pOrigin.y, "World +Y must render higher up on screen (lower screen Y)")

        // Check heading rotation: 90 deg world heading (CCW) -> 270 deg screen rotation (points UP in CW screen coords)
        val screenRotation = viewport.normalizedScreenHeadingDeg(90.0)
        assertEquals(270f, screenRotation, 1e-3f)
    }

    @Test
    fun testScreenYInversion() {
        val viewport = ViewportState(
            centerWorldXm = 0.0,
            centerWorldYm = 0.0,
            scalePxPerM = 100f,
            canvasWidthPx = 600f,
            canvasHeightPx = 600f
        )

        val ptPositiveY = viewport.worldToScreen(0.0, 2.0)
        val ptNegativeY = viewport.worldToScreen(0.0, -2.0)

        assertEquals(100f, ptPositiveY.y, 1e-3f) // 300 - 200 = 100 (top half)
        assertEquals(500f, ptNegativeY.y, 1e-3f) // 300 + 200 = 500 (bottom half)
    }

    @Test
    fun testPinchFocalInvariance() {
        val viewport = ViewportState(
            centerWorldXm = 1.0,
            centerWorldYm = 2.0,
            scalePxPerM = 50f,
            canvasWidthPx = 800f,
            canvasHeightPx = 600f
        )

        val focalX = 250f
        val focalY = 450f

        val worldBeforeZoom = viewport.screenToWorld(focalX, focalY)

        // Zoom in by 2.5x
        val zoomedViewport = viewport.zoomAtFocalPoint(focalX, focalY, 2.5f)
        val screenAfterZoom = zoomedViewport.worldToScreen(worldBeforeZoom.x_m, worldBeforeZoom.y_m)

        assertEquals(focalX, screenAfterZoom.x, 1e-3f, "Focal point X must remain invariant")
        assertEquals(focalY, screenAfterZoom.y, 1e-3f, "Focal point Y must remain invariant")

        // Zoom out by 0.5x
        val zoomedOutViewport = zoomedViewport.zoomAtFocalPoint(focalX, focalY, 0.5f)
        val screenAfterZoomOut = zoomedOutViewport.worldToScreen(worldBeforeZoom.x_m, worldBeforeZoom.y_m)

        assertEquals(focalX, screenAfterZoomOut.x, 1e-3f, "Focal point X must remain invariant after zoom out")
        assertEquals(focalY, screenAfterZoomOut.y, 1e-3f, "Focal point Y must remain invariant after zoom out")
    }

    @Test
    fun testResetViewBoundsHandlesSinglePointAndExtents() {
        val viewport = ViewportState(
            canvasWidthPx = 800f,
            canvasHeightPx = 600f
        )

        // 1. Empty points
        val emptyReset = viewport.fitToBounds(emptyList())
        assertEquals(0.0, emptyReset.centerWorldXm, 1e-3)
        assertEquals(0.0, emptyReset.centerWorldYm, 1e-3)
        assertTrue(emptyReset.isFollowingRobot)

        // 2. Single point (zero extent)
        val singleReset = viewport.fitToBounds(listOf(PositionM(5.0, -3.0)))
        assertEquals(5.0, singleReset.centerWorldXm, 1e-3)
        assertEquals(-3.0, singleReset.centerWorldYm, 1e-3)
        assertTrue(singleReset.scalePxPerM > 0f)
        assertTrue(singleReset.isFollowingRobot)

        // 3. Path bounds
        val path = listOf(
            PositionM(0.0, 0.0),
            PositionM(10.0, 0.0),
            PositionM(10.0, 5.0)
        )
        val pathReset = viewport.fitToBounds(path, paddingPx = 50f)
        assertEquals(5.0, pathReset.centerWorldXm, 1e-3)
        assertEquals(2.5, pathReset.centerWorldYm, 1e-3)

        // Assert all path points fit within padded canvas area
        for (pt in path) {
            val screenPt = pathReset.worldToScreen(pt)
            assertTrue(screenPt.x >= 49f && screenPt.x <= 751f, "Point $pt out of screen X: ${screenPt.x}")
            assertTrue(screenPt.y >= 49f && screenPt.y <= 551f, "Point $pt out of screen Y: ${screenPt.y}")
        }
    }

    @Test
    fun testFollowModeDisablesOnManualPanAndReenablesOnReset() {
        var viewport = ViewportState(
            centerWorldXm = 0.0,
            centerWorldYm = 0.0,
            isFollowingRobot = true
        )

        // Follow mode active -> center updates with robot
        viewport = viewport.onRobotPositionUpdate(PositionM(1.0, 2.0))
        assertEquals(1.0, viewport.centerWorldXm, 1e-3)
        assertEquals(2.0, viewport.centerWorldYm, 1e-3)
        assertTrue(viewport.isFollowingRobot)

        // Manual pan disables follow
        viewport = viewport.panByScreenDelta(100f, 50f)
        assertFalse(viewport.isFollowingRobot)

        // Further robot updates do not shift viewport center
        val centerBefore = Pair(viewport.centerWorldXm, viewport.centerWorldYm)
        viewport = viewport.onRobotPositionUpdate(PositionM(10.0, 20.0))
        assertEquals(centerBefore.first, viewport.centerWorldXm, 1e-3)
        assertEquals(centerBefore.second, viewport.centerWorldYm, 1e-3)

        // Reset view re-enables follow
        viewport = viewport.fitToBounds(listOf(PositionM(10.0, 20.0)))
        assertTrue(viewport.isFollowingRobot)
    }
}
