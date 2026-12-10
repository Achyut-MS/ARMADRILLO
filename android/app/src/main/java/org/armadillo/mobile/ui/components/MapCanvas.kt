package org.armadillo.mobile.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt
import org.armadillo.mobile.feature.map.HazardMarkerRender
import org.armadillo.mobile.feature.map.LandmarkMarkerRender
import org.armadillo.mobile.feature.map.MapColor
import org.armadillo.mobile.feature.map.MapGestureController
import org.armadillo.mobile.feature.map.MapRenderModel
import org.armadillo.mobile.feature.map.RobotMarkerRender
import org.armadillo.mobile.feature.map.StrokeStyle
import org.armadillo.mobile.ui.theme.AccentCyan
import org.armadillo.mobile.ui.theme.AccentPurple
import org.armadillo.mobile.ui.theme.DarkBackground
import org.armadillo.mobile.ui.theme.DarkBorder
import org.armadillo.mobile.ui.theme.DarkCard
import org.armadillo.mobile.ui.theme.DarkSurface
import org.armadillo.mobile.ui.theme.StatusAmber
import org.armadillo.mobile.ui.theme.StatusGreen
import org.armadillo.mobile.ui.theme.StatusRed
import org.armadillo.mobile.ui.theme.TextMuted
import org.armadillo.mobile.ui.theme.TextPrimary
import org.armadillo.mobile.ui.theme.TextSecondary

@Composable
fun MapCanvas(
    renderModel: MapRenderModel,
    gestureController: MapGestureController,
    onResetView: () -> Unit = { gestureController.onResetView(emptyList()) },
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()

    Box(
        modifier = modifier
            .background(DarkBackground)
            .testTag("map_canvas_container")
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        onResetView()
                    }
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    if (pan != Offset.Zero) {
                        gestureController.onPan(pan.x, pan.y)
                    }
                    if (zoom != 1f) {
                        gestureController.onPinchZoom(centroid.x, centroid.y, zoom)
                    }
                }
            }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size ->
                    if (size.width > 0 && size.height > 0) {
                        gestureController.updateCanvasSize(size.width.toFloat(), size.height.toFloat())
                    }
                }
                .testTag("map_canvas")
        ) {
            // 1. Draw Grid Lines
            renderModel.gridLines.forEach { line ->
                drawLine(
                    color = if (line.isMajor) Color(0xFF26303C) else Color(0xFF1B222B),
                    start = Offset(line.start.x, line.start.y),
                    end = Offset(line.end.x, line.end.y),
                    strokeWidth = if (line.isMajor) 1.5f else 1f
                )
            }

            // 2. Draw Trajectory Polyline
            if (renderModel.pathPolyline.size >= 2) {
                val path = Path().apply {
                    val first = renderModel.pathPolyline.first()
                    moveTo(first.x, first.y)
                    for (i in 1 until renderModel.pathPolyline.size) {
                        val pt = renderModel.pathPolyline[i]
                        lineTo(pt.x, pt.y)
                    }
                }
                drawPath(
                    path = path,
                    color = AccentCyan.copy(alpha = 0.85f),
                    style = Stroke(width = 4f)
                )
            }

            // 3. Draw Start Point
            renderModel.startMarker?.let { start ->
                drawCircle(
                    color = StatusGreen,
                    radius = start.radiusPx,
                    center = Offset(start.center.x, start.center.y)
                )
                drawCircle(
                    color = DarkBackground,
                    radius = start.radiusPx * 0.5f,
                    center = Offset(start.center.x, start.center.y)
                )
            }

            // 4. Draw Landmarks
            renderModel.landmarkMarkers.forEach { landmark ->
                drawLandmark(landmark, textMeasurer)
            }

            // 5. Draw Hazards (Clustered at low zoom, expanding on zoom)
            if (renderModel.clusteredHazards.isNotEmpty()) {
                renderModel.clusteredHazards.forEach { cluster ->
                    drawClusteredHazard(cluster, textMeasurer)
                }
            } else {
                renderModel.hazardMarkers.forEach { hazard ->
                    drawHazard(hazard, textMeasurer)
                }
            }

            // 6. Draw Robot Marker
            renderModel.robotMarker?.let { robot ->
                // Drift circle (advisory)
                renderModel.driftUncertaintyCircle?.let { drift ->
                    drawCircle(
                        color = Color(0xFF8B949E).copy(alpha = 0.25f),
                        radius = drift.radiusPx,
                        center = Offset(drift.center.x, drift.center.y),
                        style = Stroke(
                            width = 2f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                        )
                    )
                }

                // Robot marker vertices
                if (robot.polygonVertices.size >= 3) {
                    val markerPath = Path().apply {
                        val first = robot.polygonVertices.first()
                        moveTo(first.x, first.y)
                        for (i in 1 until robot.polygonVertices.size) {
                            val v = robot.polygonVertices[i]
                            lineTo(v.x, v.y)
                        }
                        close()
                    }

                    if (robot.isStale) {
                        // Degraded hollow/grey marker
                        drawPath(
                            path = markerPath,
                            color = Color(0xFF6E7681),
                            style = Stroke(
                                width = 3f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                            )
                        )
                    } else {
                        // Solid vibrant marker
                        drawPath(
                            path = markerPath,
                            color = AccentCyan
                        )
                        drawPath(
                            path = markerPath,
                            color = DarkBackground,
                            style = Stroke(width = 2f)
                        )
                    }
                }

                // Stale age badge
                if (robot.isStale && !robot.staleLabel.isNullOrEmpty()) {
                    val badgeText = robot.staleLabel
                    val textLayout = textMeasurer.measure(
                        text = badgeText,
                        style = TextStyle(
                            color = StatusAmber,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    )
                    val badgeX = robot.screenPosition.x - textLayout.size.width / 2f
                    val badgeY = robot.screenPosition.y + 24f

                    drawRect(
                        color = Color(0xFF161B22).copy(alpha = 0.9f),
                        topLeft = Offset(badgeX - 6f, badgeY - 2f),
                        size = Size(textLayout.size.width + 12f, textLayout.size.height + 4f)
                    )
                    drawRect(
                        color = StatusAmber,
                        topLeft = Offset(badgeX - 6f, badgeY - 2f),
                        size = Size(textLayout.size.width + 12f, textLayout.size.height + 4f),
                        style = Stroke(width = 1f)
                    )
                    drawText(
                        textLayoutResult = textLayout,
                        topLeft = Offset(badgeX, badgeY)
                    )
                }
            }

            // 7. Scale Bar
            renderModel.scaleBar?.let { scaleBar ->
                drawLine(
                    color = TextPrimary,
                    start = Offset(scaleBar.barStart.x, scaleBar.barStart.y),
                    end = Offset(scaleBar.barEnd.x, scaleBar.barEnd.y),
                    strokeWidth = 3f
                )
                drawLine(
                    color = TextPrimary,
                    start = Offset(scaleBar.barStart.x, scaleBar.barStart.y - 4f),
                    end = Offset(scaleBar.barStart.x, scaleBar.barStart.y + 4f),
                    strokeWidth = 2f
                )
                drawLine(
                    color = TextPrimary,
                    start = Offset(scaleBar.barEnd.x, scaleBar.barEnd.y - 4f),
                    end = Offset(scaleBar.barEnd.x, scaleBar.barEnd.y + 4f),
                    strokeWidth = 2f
                )
                drawText(
                    textMeasurer = textMeasurer,
                    text = scaleBar.labelText,
                    topLeft = Offset(scaleBar.barStart.x + 6f, scaleBar.barStart.y - 18f),
                    style = TextStyle(
                        color = TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace
                    )
                )
            }
        }

        // Overlay: Disclaimer Label
        renderModel.disclaimer?.let { disclaimer ->
            Text(
                text = disclaimer.text,
                style = TextStyle(
                    color = TextMuted,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace
                ),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
            )
        }

        // Floating Heading Compass HUD (TopStart)
        HeadingCompassHud(
            robotMarker = renderModel.robotMarker,
            modifier = Modifier.align(Alignment.TopStart)
        )

        renderModel.positionStatusLabel?.let { statusLabel ->
            val labelColor = if (statusLabel == "NO POSITION FIX") StatusRed else StatusAmber
            Surface(
                color = DarkSurface.copy(alpha = 0.92f),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                border = androidx.compose.foundation.BorderStroke(1.5.dp, labelColor),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
                    .testTag("map_position_status_label")
            ) {
                Text(
                    text = statusLabel,
                    style = TextStyle(
                        color = labelColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    ),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        // Floating Map Controls (Follow & Reset)
        Surface(
            color = DarkSurface.copy(alpha = 0.85f),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
        ) {
            androidx.compose.foundation.layout.Row {
                IconButton(
                    onClick = { gestureController.toggleFollow() },
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = if (gestureController.viewport.isFollowingRobot) AccentCyan else TextMuted
                    ),
                    modifier = Modifier.size(36.dp).testTag("btn_follow_mode")
                ) {
                    Icon(
                        imageVector = Icons.Default.CenterFocusStrong,
                        contentDescription = "Toggle Follow Mode"
                    )
                }
                IconButton(
                    onClick = { onResetView() },
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = TextSecondary
                    ),
                    modifier = Modifier.size(36.dp).testTag("btn_reset_view")
                ) {
                    Icon(
                        imageVector = Icons.Default.CropFree,
                        contentDescription = "Reset View (Fit to bounds)"
                    )
                }
            }
        }
    }
}

fun getSectorLabel(worldDeg: Double): String {
    val norm = (((worldDeg % 360.0) + 360.0) % 360.0)
    return when {
        norm >= 337.5 || norm < 22.5 -> "FWD (+X)"
        norm >= 22.5 && norm < 67.5 -> "FWD-L"
        norm >= 67.5 && norm < 112.5 -> "LEFT (+Y)"
        norm >= 112.5 && norm < 157.5 -> "REV-L"
        norm >= 157.5 && norm < 202.5 -> "REV (-X)"
        norm >= 202.5 && norm < 247.5 -> "REV-R"
        norm >= 247.5 && norm < 292.5 -> "RIGHT (-Y)"
        else -> "FWD-R"
    }
}

@Composable
fun HeadingCompassHud(
    robotMarker: RobotMarkerRender?,
    modifier: Modifier = Modifier
) {
    if (robotMarker == null) return

    val worldDeg = if (robotMarker.worldHeadingDeg != 0.0) {
        robotMarker.worldHeadingDeg
    } else {
        (((-robotMarker.headingDeg % 360.0) + 360.0) % 360.0)
    }
    val screenDeg = robotMarker.headingDeg
    val isStale = robotMarker.isStale
    val sector = getSectorLabel(worldDeg)
    val degInt = (((worldDeg % 360.0) + 360.0) % 360.0).roundToInt()
    val degStr = String.format(Locale.US, "%03d°", degInt)

    Surface(
        color = DarkSurface.copy(alpha = 0.88f),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, if (isStale) StatusAmber.copy(alpha = 0.8f) else DarkBorder),
        modifier = modifier
            .testTag("map_heading_compass_hud")
            .padding(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            // Miniature circular compass dial
            Canvas(modifier = Modifier.size(28.dp).testTag("compass_dial")) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = size.minDimension / 2f - 2f

                // Outer bezel
                drawCircle(
                    color = if (isStale) StatusAmber.copy(alpha = 0.4f) else DarkBorder,
                    radius = radius,
                    center = center,
                    style = Stroke(width = 1.5f)
                )

                // Robot orientation needle
                rotate(degrees = screenDeg, pivot = center) {
                    val needlePath = Path().apply {
                        moveTo(center.x, center.y - radius + 2f)
                        lineTo(center.x + 3.5f, center.y + 4f)
                        lineTo(center.x, center.y + 2f)
                        lineTo(center.x - 3.5f, center.y + 4f)
                        close()
                    }
                    drawPath(
                        path = needlePath,
                        color = if (isStale) StatusAmber else AccentCyan
                    )
                }

                // Center pivot
                drawCircle(
                    color = if (isStale) StatusAmber else Color.White,
                    radius = 2f,
                    center = center
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = degStr,
                        style = TextStyle(
                            color = if (isStale) StatusAmber else TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        ),
                        modifier = Modifier.testTag("compass_heading_text")
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = sector,
                        style = TextStyle(
                            color = if (isStale) StatusAmber.copy(alpha = 0.8f) else AccentCyan,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace
                        ),
                        modifier = Modifier.testTag("compass_sector_text")
                    )
                }
                if (isStale) {
                    Text(
                        text = "STALE HEADING",
                        style = TextStyle(
                            color = StatusAmber,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawLandmark(
    landmark: LandmarkMarkerRender,
    textMeasurer: androidx.compose.ui.text.TextMeasurer
) {
    val cx = landmark.screenPosition.x
    val cy = landmark.screenPosition.y

    val diamondPath = Path().apply {
        moveTo(cx, cy - 8f)
        lineTo(cx + 8f, cy)
        lineTo(cx, cy + 8f)
        lineTo(cx - 8f, cy)
        close()
    }

    drawPath(path = diamondPath, color = AccentPurple)
    drawPath(path = diamondPath, color = Color.White, style = Stroke(width = 1.5f))

    val layout = textMeasurer.measure(
        text = landmark.labelText,
        style = TextStyle(
            color = AccentPurple,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    )
    drawText(textLayoutResult = layout, topLeft = Offset(cx + 10f, cy - 6f))
}

private fun DrawScope.drawHazard(
    hazard: HazardMarkerRender,
    textMeasurer: androidx.compose.ui.text.TextMeasurer
) {
    val cx = hazard.screenPosition.x
    val cy = hazard.screenPosition.y
    val hazardColor = when (hazard.hazardClass.lowercase()) {
        "crack_longitudinal", "crack_circumferential", "fracture" -> StatusRed
        "pipe_joint", "lateral_connection", "weld" -> AccentCyan
        "debris", "sediment", "obstruction" -> StatusAmber
        else -> Color(0xFFFF9100) // Explicit unmapped amber
    }

    drawCircle(
        color = hazardColor.copy(alpha = 0.3f),
        radius = 12f,
        center = Offset(cx, cy)
    )
    drawCircle(
        color = hazardColor,
        radius = 6f,
        center = Offset(cx, cy)
    )

    val layout = textMeasurer.measure(
        text = hazard.labelText,
        style = TextStyle(
            color = hazardColor,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    )
    drawText(textLayoutResult = layout, topLeft = Offset(cx + 8f, cy - 6f))
}

private fun DrawScope.drawClusteredHazard(
    cluster: org.armadillo.mobile.feature.map.ClusteredHazardRender,
    textMeasurer: androidx.compose.ui.text.TextMeasurer
) {
    val cx = cluster.centerScreenPosition.x
    val cy = cluster.centerScreenPosition.y
    val clusterColor = if (cluster.isSimulated) StatusAmber else StatusRed

    if (cluster.isCluster) {
        // Draw cluster count badge (pulsing halo + inner solid badge)
        drawCircle(
            color = clusterColor.copy(alpha = 0.25f),
            radius = 16f,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = clusterColor,
            radius = 10f,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = Color.White,
            radius = 10f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.5f)
        )

        val countLayout = textMeasurer.measure(
            text = "${cluster.count}",
            style = TextStyle(
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace
            )
        )
        drawText(
            textLayoutResult = countLayout,
            topLeft = Offset(cx - (countLayout.size.width / 2f), cy - (countLayout.size.height / 2f))
        )

        val labelLayout = textMeasurer.measure(
            text = cluster.badgeLabel,
            style = TextStyle(
                color = clusterColor,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        )
        drawText(textLayoutResult = labelLayout, topLeft = Offset(cx + 12f, cy - 6f))
    } else {
        // Single hazard item
        val h = cluster.hazards.firstOrNull()
        if (h != null) {
            drawHazard(h, textMeasurer)
        }
    }
}
