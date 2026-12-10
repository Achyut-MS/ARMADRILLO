package org.armadillo.mobile.feature.map

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.armadillo.mobile.core.math.ViewportState
import org.armadillo.mobile.core.model.PositionM

class MapGestureController(
    initialViewport: ViewportState = ViewportState()
) {
    private val _viewportFlow = MutableStateFlow(initialViewport)
    val viewportFlow: StateFlow<ViewportState> = _viewportFlow.asStateFlow()

    var viewport: ViewportState
        get() = _viewportFlow.value
        private set(value) {
            _viewportFlow.value = value
        }

    fun onPan(dx: Float, dy: Float): ViewportState {
        viewport = viewport.panByScreenDelta(dx, dy)
        return viewport
    }

    fun onPinchZoom(focalX: Float, focalY: Float, zoomFactor: Float): ViewportState {
        viewport = viewport.zoomAtFocalPoint(focalX, focalY, zoomFactor)
        return viewport
    }

    fun onResetView(pathPoints: List<PositionM>, paddingPx: Float = 40f): ViewportState {
        viewport = viewport.fitToBounds(pathPoints, paddingPx)
        return viewport
    }

    fun centerOn(worldXm: Double, worldYm: Double): ViewportState {
        viewport = viewport.copy(
            centerWorldXm = worldXm,
            centerWorldYm = worldYm,
            isFollowingRobot = false
        )
        return viewport
    }

    fun toggleFollow(): ViewportState {
        viewport = viewport.copy(isFollowingRobot = !viewport.isFollowingRobot)
        return viewport
    }

    fun setFollow(enabled: Boolean): ViewportState {
        viewport = viewport.copy(isFollowingRobot = enabled)
        return viewport
    }

    fun onRobotMoved(robotPos: PositionM): ViewportState {
        viewport = viewport.onRobotPositionUpdate(robotPos)
        return viewport
    }

    fun updateCanvasSize(widthPx: Float, heightPx: Float): ViewportState {
        viewport = viewport.setCanvasSize(widthPx, heightPx)
        return viewport
    }
}
