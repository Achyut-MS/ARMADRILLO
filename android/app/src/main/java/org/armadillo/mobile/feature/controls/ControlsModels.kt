package org.armadillo.mobile.feature.controls

import org.armadillo.mobile.core.control.EstopDeliveryStatus
import org.armadillo.mobile.core.control.MotionState
import org.armadillo.mobile.core.model.CommandType

data class DrivePadState(
    val activeCommand: CommandType? = null,
    val motionState: MotionState = MotionState.Idle,
    val isControlLost: Boolean = false
)

data class EstopButtonState(
    val isLatched: Boolean = false,
    val isAlwaysVisible: Boolean = true,
    val deliveryStatus: EstopDeliveryStatus = EstopDeliveryStatus.IDLE,
    val isNotDelivered: Boolean = false
)

data class LandmarkButtonState(
    val availableLandmarks: List<String> = emptyList(),
    val pendingLandmarks: Set<String> = emptySet(),
    val isPending: Boolean = false
)

data class ControlsPanelState(
    val drivePad: DrivePadState = DrivePadState(),
    val estop: EstopButtonState = EstopButtonState(),
    val landmark: LandmarkButtonState = LandmarkButtonState(),
    val drillRunning: Boolean = false,
    val ledOn: Boolean = false,
    val drillFitted: Boolean = true,
    val drillSimulated: Boolean = false,
    val motorsOn: Set<Int> = emptySet()
) {
    val isDrillNotFittedOrSimulated: Boolean get() = !drillFitted || drillSimulated
    val isDrillEnabled: Boolean get() = !estop.isLatched && drillFitted && !drillSimulated
}
