package org.armadillo.mobile.feature.console

import org.armadillo.mobile.core.connection.ConnectionState
import org.armadillo.mobile.core.connection.SystemAlert
import org.armadillo.mobile.feature.controls.ControlsPanelState
import org.armadillo.mobile.feature.map.MapRenderModel
import org.armadillo.mobile.feature.seams.DebrisAssist
import org.armadillo.mobile.feature.seams.PlaceholderDebrisAssist
import org.armadillo.mobile.feature.seams.PlaceholderVideoSource
import org.armadillo.mobile.feature.seams.VideoSource
import org.armadillo.mobile.feature.telemetry.HazardListState
import org.armadillo.mobile.feature.telemetry.PacketStatsPanelState
import org.armadillo.mobile.feature.telemetry.TelemetryPanelState

enum class ConsoleLayoutMode {
    PORTRAIT_STACKED,
    LANDSCAPE_SPLIT
}

enum class ConsoleTab {
    OPERATOR_RUN,
    REPLAY_TEST,
    SETTINGS
}

data class ConnectionBannerState(
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val ageOfLastFixMs: Long = 0L,
    val isStale: Boolean = false,
    val linkStatusText: String = "Disconnected"
)

data class ReplayModeState(
    val selectedSessionName: String = "straight_line.json",
    val speedMultiplier: Double = 1.0,
    val isPaused: Boolean = false,
    val loop: Boolean = false,
    val dropPackets: Boolean = false,
    val duplicatePackets: Boolean = false,
    val injectMalformed: Boolean = false,
    val simulateLinkDrop: Boolean = false,
    val simulateStall: Boolean = false
)

data class SettingsState(
    val staleTimeoutMs: Long = 1500L,
    val activeMotionStrategyName: String = "RepeatedKeepAlive",
    val repeatIntervalMs: Long = 100L,
    val transportTypeName: String = "ReplayTransportClient"
)

data class ConsoleUiState(
    val layoutMode: ConsoleLayoutMode = ConsoleLayoutMode.LANDSCAPE_SPLIT,
    val activeTab: ConsoleTab = ConsoleTab.OPERATOR_RUN,
    val connectionBanner: ConnectionBannerState = ConnectionBannerState(),
    val alerts: List<SystemAlert> = emptyList(),
    val map: MapRenderModel = MapRenderModel(),
    val controls: ControlsPanelState = ControlsPanelState(),
    val telemetry: TelemetryPanelState = TelemetryPanelState(),
    val hazards: HazardListState = HazardListState(),
    val packetStats: PacketStatsPanelState = PacketStatsPanelState(),
    val videoSource: VideoSource = PlaceholderVideoSource(),
    val debrisAssist: DebrisAssist = PlaceholderDebrisAssist(),
    val replayMode: ReplayModeState = ReplayModeState(),
    val settings: SettingsState = SettingsState()
) {
    /**
     * Hard Rule: ESTOP button is always present and active on every console layout and screen state.
     */
    val isEstopVisible: Boolean get() = true
}
