package org.armadillo.mobile.feature.map

import org.armadillo.mobile.core.math.ScreenPoint
import org.armadillo.mobile.core.math.ViewportState
import org.armadillo.mobile.core.model.PositionM

object PathDecimator {

    /**
     * Transforms world path points to screen coordinates, applying radial distance decimation
     * for drawing performance when points are closely clustered on screen.
     * Stored data is never altered.
     */
    fun decimateForDrawing(
        points: List<PositionM>,
        viewport: ViewportState,
        minScreenDistanceSqPx: Float = 2.25f // 1.5 px squared
    ): List<ScreenPoint> {
        val size = points.size
        if (size == 0) return emptyList()
        if (size == 1) return listOf(viewport.worldToScreen(points[0]))

        val result = ArrayList<ScreenPoint>(size.coerceAtMost(2000))
        var prevScreen = viewport.worldToScreen(points[0])
        result.add(prevScreen)

        for (i in 1 until size - 1) {
            val pt = points[i]
            val screen = viewport.worldToScreen(pt)
            val dx = screen.x - prevScreen.x
            val dy = screen.y - prevScreen.y
            val distSq = (dx * dx) + (dy * dy)

            if (distSq >= minScreenDistanceSqPx) {
                result.add(screen)
                prevScreen = screen
            }
        }

        // Always include the latest/final point
        result.add(viewport.worldToScreen(points[size - 1]))
        return result
    }
}
