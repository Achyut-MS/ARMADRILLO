package org.armadillo.mobile.core.math

import org.armadillo.mobile.core.model.PositionM
import kotlin.math.max
import kotlin.math.min

data class ScreenPoint(
    val x: Float,
    val y: Float
)

data class ViewportState(
    val centerWorldXm: Double = 0.0,
    val centerWorldYm: Double = 0.0,
    val scalePxPerM: Float = 50f,
    val canvasWidthPx: Float = 0f,
    val canvasHeightPx: Float = 0f,
    val isFollowingRobot: Boolean = true,
    val minScalePxPerM: Float = 5f,
    val maxScalePxPerM: Float = 1000f
) {

    init {
        require(minScalePxPerM > 0f) { "minScalePxPerM must be positive" }
        require(maxScalePxPerM >= minScalePxPerM) { "maxScalePxPerM must be >= minScalePxPerM" }
    }

    /**
     * Converts world coordinates (x_m, y_m) to screen pixel coordinates (sx, sy).
     *
     * In the world frame: +X is forward (right), +Y is left (90 deg CCW / up).
     * In the screen frame: +X is right, +Y is down.
     * Therefore, world Y is inverted relative to screen Y.
     */
    fun worldToScreen(x_m: Double, y_m: Double): ScreenPoint {
        val sx = (canvasWidthPx / 2f) + ((x_m - centerWorldXm) * scalePxPerM).toFloat()
        val sy = (canvasHeightPx / 2f) - ((y_m - centerWorldYm) * scalePxPerM).toFloat()
        return ScreenPoint(sx, sy)
    }

    fun worldToScreen(pos: PositionM): ScreenPoint = worldToScreen(pos.x_m, pos.y_m)

    /**
     * Converts screen pixel coordinates (sx, sy) to world coordinates (x_m, y_m).
     */
    fun screenToWorld(sx: Float, sy: Float): PositionM {
        val safeScale = if (scalePxPerM <= 0f) 1f else scalePxPerM
        val xm = centerWorldXm + ((sx - (canvasWidthPx / 2f)) / safeScale)
        val ym = centerWorldYm - ((sy - (canvasHeightPx / 2f)) / safeScale)
        return PositionM(xm, ym)
    }

    fun screenToWorld(pt: ScreenPoint): PositionM = screenToWorld(pt.x, pt.y)

    /**
     * Converts world heading (degrees CCW from +X forward) into on-screen rotation (degrees CW from +X right).
     *
     * In world coordinates: 0 deg = +X, 90 deg = +Y (CCW).
     * In screen graphics: rotation is clockwise because screen Y is inverted (+Y is down).
     * Therefore, +90 deg CCW in world becomes -90 deg (270 deg CW) on screen, pointing visually upward.
     */
    fun normalizedScreenHeadingDeg(headingDeg: Double): Float {
        return (((-headingDeg % 360.0) + 360.0) % 360.0).toFloat()
    }

    /**
     * Performs a pinch-to-zoom centered at a screen focal point (focalX, focalY),
     * ensuring the world coordinate under the user's finger remains invariant.
     */
    fun zoomAtFocalPoint(focalX: Float, focalY: Float, zoomFactor: Float): ViewportState {
        val targetScale = (scalePxPerM * zoomFactor).coerceIn(minScalePxPerM, maxScalePxPerM)
        if (targetScale == scalePxPerM) return this

        // 1. World point under focal point before zoom
        val worldFocal = screenToWorld(focalX, focalY)

        // 2. Compute new center such that worldToScreen with targetScale still maps worldFocal to (focalX, focalY)
        val newCenterX = worldFocal.x_m - ((focalX - (canvasWidthPx / 2f)) / targetScale)
        val newCenterY = worldFocal.y_m + ((focalY - (canvasHeightPx / 2f)) / targetScale)

        return copy(
            centerWorldXm = newCenterX,
            centerWorldYm = newCenterY,
            scalePxPerM = targetScale
        )
    }

    /**
     * Pans the viewport by screen pixel deltas (dx, dy).
     * Any manual pan immediately disables follow mode.
     */
    fun panByScreenDelta(dx: Float, dy: Float): ViewportState {
        val safeScale = if (scalePxPerM <= 0f) 1f else scalePxPerM
        val deltaXm = -(dx / safeScale).toDouble()
        val deltaYm = +(dy / safeScale).toDouble()

        return copy(
            centerWorldXm = centerWorldXm + deltaXm,
            centerWorldYm = centerWorldYm + deltaYm,
            isFollowingRobot = false
        )
    }

    /**
     * Updates center position to track robot if follow mode is enabled.
     */
    fun onRobotPositionUpdate(robotPos: PositionM): ViewportState {
        return if (isFollowingRobot) {
            copy(centerWorldXm = robotPos.x_m, centerWorldYm = robotPos.y_m)
        } else {
            this
        }
    }

    /**
     * Resets view to fit all given path points with padding and re-enables follow mode.
     * Safely handles empty lists, single points, and zero-extent bounds without division by zero.
     */
    fun fitToBounds(
        points: List<PositionM>,
        paddingPx: Float = 40f,
        minSpanM: Double = 2.0
    ): ViewportState {
        if (points.isEmpty()) {
            return copy(
                centerWorldXm = 0.0,
                centerWorldYm = 0.0,
                scalePxPerM = 50f.coerceIn(minScalePxPerM, maxScalePxPerM),
                isFollowingRobot = true
            )
        }

        var minX = points[0].x_m
        var maxX = points[0].x_m
        var minY = points[0].y_m
        var maxY = points[0].y_m

        for (pt in points) {
            if (pt.x_m < minX) minX = pt.x_m
            if (pt.x_m > maxX) maxX = pt.x_m
            if (pt.y_m < minY) minY = pt.y_m
            if (pt.y_m > maxY) maxY = pt.y_m
        }

        val centerX = (minX + maxX) / 2.0
        val centerY = (minY + maxY) / 2.0

        val spanX = max(maxX - minX, minSpanM)
        val spanY = max(maxY - minY, minSpanM)

        val availWidth = max(1f, canvasWidthPx - (2f * paddingPx))
        val availHeight = max(1f, canvasHeightPx - (2f * paddingPx))

        val scaleX = (availWidth / spanX).toFloat()
        val scaleY = (availHeight / spanY).toFloat()
        val targetScale = min(scaleX, scaleY).coerceIn(minScalePxPerM, maxScalePxPerM)

        return copy(
            centerWorldXm = centerX,
            centerWorldYm = centerY,
            scalePxPerM = targetScale,
            isFollowingRobot = true
        )
    }

    fun setCanvasSize(widthPx: Float, heightPx: Float): ViewportState {
        return copy(canvasWidthPx = widthPx, canvasHeightPx = heightPx)
    }
}
