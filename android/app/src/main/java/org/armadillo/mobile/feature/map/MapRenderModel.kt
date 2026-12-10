package org.armadillo.mobile.feature.map

import org.armadillo.mobile.core.math.ScreenPoint

sealed interface MapColor {
    data class Rgba(val r: Int, val g: Int, val b: Int, val a: Float = 1.0f) : MapColor

    companion object {
        val White = Rgba(255, 255, 255)
        val Black = Rgba(0, 0, 0)
        val PrimaryCyan = Rgba(0, 229, 255)
        val RobotVibrant = Rgba(0, 255, 128)
        val RobotStale = Rgba(160, 160, 160, 0.4f)
        val PathLive = Rgba(0, 200, 255)
        val GridLine = Rgba(255, 255, 255, 0.15f)
        val LandmarkAccent = Rgba(255, 171, 0)
        val HazardAlert = Rgba(255, 61, 0)
        val HazardUnknown = Rgba(213, 0, 249)
        val DriftRadius = Rgba(255, 214, 0, 0.2f)
    }
}

enum class StrokeStyle {
    SOLID, DASHED, DOTTED
}

data class CircleRender(
    val center: ScreenPoint,
    val radiusPx: Float,
    val fillColor: MapColor? = null,
    val strokeColor: MapColor? = null,
    val strokeWidthPx: Float = 2f,
    val style: StrokeStyle = StrokeStyle.SOLID
)

data class RobotMarkerRender(
    val screenPosition: ScreenPoint,
    val headingDeg: Float,
    val polygonVertices: List<ScreenPoint>,
    val isStale: Boolean,
    val staleAgeSec: Double? = null,
    val staleLabel: String? = null,
    val fillColor: MapColor,
    val strokeColor: MapColor,
    val style: StrokeStyle = StrokeStyle.SOLID,
    val worldHeadingDeg: Double = 0.0
)

data class LandmarkMarkerRender(
    val id: String,
    val name: String,
    val screenPosition: ScreenPoint,
    val correctionM: Double,
    val labelText: String,
    val correctionLineStart: ScreenPoint? = null
)

data class HazardMarkerRender(
    val screenPosition: ScreenPoint,
    val hazardClass: String,
    val isKnownClass: Boolean,
    val isSimulated: Boolean = false,
    val labelText: String,
    val confidence: Double,
    val color: MapColor
)

data class GridLineRender(
    val start: ScreenPoint,
    val end: ScreenPoint,
    val isMajor: Boolean = false
)

data class ScaleBarRender(
    val barStart: ScreenPoint,
    val barEnd: ScreenPoint,
    val lengthPx: Float,
    val metricDistanceM: Double,
    val labelText: String
)

data class DisclaimerRender(
    val text: String = "Map is an ESTIMATED path, not pipe geometry",
    val position: ScreenPoint,
    val color: MapColor = MapColor.Rgba(255, 255, 255, 0.7f)
)

data class MapRenderModel(
    val gridLines: List<GridLineRender> = emptyList(),
    val gridSpacingM: Double = 1.0,
    val scaleBar: ScaleBarRender? = null,
    val pathPolyline: List<ScreenPoint> = emptyList(),
    val startMarker: CircleRender? = null,
    val landmarkMarkers: List<LandmarkMarkerRender> = emptyList(),
    val hazardMarkers: List<HazardMarkerRender> = emptyList(),
    val clusteredHazards: List<ClusteredHazardRender> = emptyList(),
    val driftUncertaintyCircle: CircleRender? = null,
    val robotMarker: RobotMarkerRender? = null,
    val disclaimer: DisclaimerRender? = null,
    val positionStatusLabel: String? = null
)
