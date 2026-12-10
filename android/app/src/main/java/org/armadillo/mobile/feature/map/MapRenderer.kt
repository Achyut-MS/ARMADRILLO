package org.armadillo.mobile.feature.map

import org.armadillo.mobile.core.math.ScreenPoint
import org.armadillo.mobile.core.math.ViewportState
import org.armadillo.mobile.core.model.PositionM
import org.armadillo.mobile.core.session.AppState
import java.util.Locale
import kotlin.math.*

object MapRenderer {

    private val ADAPTIVE_GRID_STEPS_M = doubleArrayOf(0.1, 0.2, 0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 50.0, 100.0)

    private val KNOWN_HAZARD_CLASSES = setOf(
        "crack",
        "debris",
        "corrosion",
        "root",
        "joint_displacement",
        "water_ingress",
        "obstruction",
        "methane",
        "h2s"
    )

    /**
     * Pure function to generate a complete MapRenderModel from AppState and ViewportState.
     */
    fun generateRenderModel(
        appState: AppState,
        viewport: ViewportState,
        isStale: Boolean = false,
        positionAgeSec: Double = 0.0,
        staleTimeoutSec: Double = 1.5,
        positionStatusLabel: String? = null
    ): MapRenderModel {
        val w = viewport.canvasWidthPx
        val h = viewport.canvasHeightPx

        val gridLines = generateGridLines(viewport, w, h)
        val gridSpacing = calculateGridSpacingM(viewport.scalePxPerM)
        val scaleBar = generateScaleBar(viewport, gridSpacing, w, h)
        val disclaimer = DisclaimerRender(
            position = ScreenPoint(w / 2f, 24f)
        )

        val pathPolyline = PathDecimator.decimateForDrawing(appState.pathPoints, viewport)

        val startMarker = CircleRender(
            center = viewport.worldToScreen(0.0, 0.0),
            radiusPx = 6f,
            fillColor = MapColor.PrimaryCyan,
            strokeColor = MapColor.White,
            strokeWidthPx = 2f
        )

        val landmarkMarkers = appState.landmarks.map { lm ->
            val screenPos = viewport.worldToScreen(lm.x_m, lm.y_m)
            val correctionText = String.format(Locale.US, "%.3f", lm.correction_m)
            LandmarkMarkerRender(
                id = lm.id,
                name = lm.name,
                screenPosition = screenPos,
                correctionM = lm.correction_m,
                labelText = "${lm.id} (\u0394 ${correctionText}m)"
            )
        }

        val hazardMarkers = appState.hazards.map { hz ->
            val screenPos = viewport.worldToScreen(hz.x_m, hz.y_m)
            val isKnown = hz.hazardClass.lowercase() in KNOWN_HAZARD_CLASSES
            val isSim = hz.simulated == true
            val pct = (hz.confidence * 100).roundToInt()
            val simTag = if (isSim) "[SIMULATED] " else ""
            val label = if (isKnown) {
                "$simTag${hz.hazardClass.uppercase()} ($pct%)"
            } else {
                "${simTag}UNKNOWN: ${hz.hazardClass} ($pct%)"
            }
            val color = if (isKnown) MapColor.HazardAlert else MapColor.HazardUnknown

            HazardMarkerRender(
                screenPosition = screenPos,
                hazardClass = hz.hazardClass,
                isKnownClass = isKnown,
                isSimulated = isSim,
                labelText = label,
                confidence = hz.confidence,
                color = color
            )
        }

        val latest = appState.latestState
        val robotMarker: RobotMarkerRender?
        val driftCircle: CircleRender?

        if (latest != null) {
            val robotScreenPos = viewport.worldToScreen(latest.position)
            val screenHeading = viewport.normalizedScreenHeadingDeg(latest.heading_deg)
            val vertices = computeRobotPolygonVertices(robotScreenPos, screenHeading, 16f)

            val effectiveStale = isStale || (staleTimeoutSec > 0.0 && positionAgeSec > staleTimeoutSec)
            val staleLabel = if (effectiveStale) {
                String.format(Locale.US, "POSITION STALE (%.1fs)", max(0.0, positionAgeSec))
            } else {
                null
            }

            robotMarker = RobotMarkerRender(
                screenPosition = robotScreenPos,
                headingDeg = screenHeading,
                polygonVertices = vertices,
                isStale = effectiveStale,
                staleAgeSec = if (effectiveStale) positionAgeSec else null,
                staleLabel = staleLabel,
                fillColor = if (effectiveStale) MapColor.RobotStale else MapColor.RobotVibrant,
                strokeColor = if (effectiveStale) MapColor.White else MapColor.Black,
                style = if (effectiveStale) StrokeStyle.DASHED else StrokeStyle.SOLID,
                worldHeadingDeg = latest.heading_deg
            )

            driftCircle = if (latest.drift_since_anchor_m != null && latest.drift_since_anchor_m > 0.0) {
                val radiusPx = (latest.drift_since_anchor_m * viewport.scalePxPerM).toFloat()
                CircleRender(
                    center = robotScreenPos,
                    radiusPx = radiusPx,
                    fillColor = MapColor.DriftRadius,
                    strokeColor = MapColor.LandmarkAccent,
                    strokeWidthPx = 1.5f,
                    style = StrokeStyle.DASHED
                )
            } else {
                null
            }
        } else {
            robotMarker = null
            driftCircle = null
        }

        val clusteredHazards = HazardClusterer.cluster(hazardMarkers)

        return MapRenderModel(
            gridLines = gridLines,
            gridSpacingM = gridSpacing,
            scaleBar = scaleBar,
            pathPolyline = pathPolyline,
            startMarker = startMarker,
            landmarkMarkers = landmarkMarkers,
            hazardMarkers = hazardMarkers,
            clusteredHazards = clusteredHazards,
            driftUncertaintyCircle = driftCircle,
            robotMarker = robotMarker,
            disclaimer = disclaimer,
            positionStatusLabel = positionStatusLabel
        )
    }

    private fun calculateGridSpacingM(scalePxPerM: Float): Double {
        for (step in ADAPTIVE_GRID_STEPS_M) {
            val px = step * scalePxPerM
            if (px >= 40.0) {
                return step
            }
        }
        return ADAPTIVE_GRID_STEPS_M.last()
    }

    private fun generateGridLines(
        viewport: ViewportState,
        widthPx: Float,
        heightPx: Float
    ): List<GridLineRender> {
        if (widthPx <= 0f || heightPx <= 0f || viewport.scalePxPerM <= 0f) return emptyList()

        val spacingM = calculateGridSpacingM(viewport.scalePxPerM)
        val topLeftWorld = viewport.screenToWorld(0f, 0f)
        val bottomRightWorld = viewport.screenToWorld(widthPx, heightPx)

        val minXm = min(topLeftWorld.x_m, bottomRightWorld.x_m)
        val maxXm = max(topLeftWorld.x_m, bottomRightWorld.x_m)
        val minYm = min(topLeftWorld.y_m, bottomRightWorld.y_m)
        val maxYm = max(topLeftWorld.y_m, bottomRightWorld.y_m)

        val startX = (floor(minXm / spacingM) * spacingM)
        val startY = (floor(minYm / spacingM) * spacingM)

        val lines = mutableListOf<GridLineRender>()

        // Vertical grid lines
        var curX = startX
        while (curX <= maxXm + spacingM) {
            val screenTop = viewport.worldToScreen(curX, maxYm)
            val screenBottom = viewport.worldToScreen(curX, minYm)
            val isMajor = abs(curX % (spacingM * 5.0)) < 1e-4
            lines.add(
                GridLineRender(
                    start = ScreenPoint(screenTop.x, 0f),
                    end = ScreenPoint(screenTop.x, heightPx),
                    isMajor = isMajor
                )
            )
            curX += spacingM
        }

        // Horizontal grid lines
        var curY = startY
        while (curY <= maxYm + spacingM) {
            val screenLeft = viewport.worldToScreen(minXm, curY)
            val isMajor = abs(curY % (spacingM * 5.0)) < 1e-4
            lines.add(
                GridLineRender(
                    start = ScreenPoint(0f, screenLeft.y),
                    end = ScreenPoint(widthPx, screenLeft.y),
                    isMajor = isMajor
                )
            )
            curY += spacingM
        }

        return lines
    }

    private fun generateScaleBar(
        viewport: ViewportState,
        gridSpacingM: Double,
        widthPx: Float,
        heightPx: Float
    ): ScaleBarRender? {
        if (widthPx <= 0f || heightPx <= 0f) return null

        val lengthPx = (gridSpacingM * viewport.scalePxPerM).toFloat()
        val marginX = 24f
        val marginY = heightPx - 24f

        val label = if (gridSpacingM >= 1.0) {
            "${gridSpacingM.roundToInt()} m"
        } else {
            "${(gridSpacingM * 100).roundToInt()} cm"
        }

        return ScaleBarRender(
            barStart = ScreenPoint(marginX, marginY),
            barEnd = ScreenPoint(marginX + lengthPx, marginY),
            lengthPx = lengthPx,
            metricDistanceM = gridSpacingM,
            labelText = label
        )
    }

    fun computeRobotPolygonVertices(
        center: ScreenPoint,
        screenHeadingDeg: Float,
        sizePx: Float = 16f
    ): List<ScreenPoint> {
        // Heading is in screen degrees CW (0 = right, 90 = down, 180 = left, 270 = up)
        val rad = Math.toRadians(screenHeadingDeg.toDouble())
        val cosH = cos(rad).toFloat()
        val sinH = sin(rad).toFloat()

        // Base arrow coords relative to (0, 0):
        // Tip: (+sizePx, 0)
        // Left wing: (-sizePx * 0.7, -sizePx * 0.6)
        // Center notch: (-sizePx * 0.3, 0)
        // Right wing: (-sizePx * 0.7, +sizePx * 0.6)
        val localPoints = listOf(
            Pair(sizePx, 0f),
            Pair(-sizePx * 0.7f, -sizePx * 0.6f),
            Pair(-sizePx * 0.3f, 0f),
            Pair(-sizePx * 0.7f, sizePx * 0.6f)
        )

        return localPoints.map { (lx, ly) ->
            val rx = (lx * cosH) - (ly * sinH)
            val ry = (lx * sinH) + (ly * cosH)
            ScreenPoint(center.x + rx, center.y + ry)
        }
    }
}
