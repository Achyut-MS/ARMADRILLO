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

enum class MotionStrategyType {
    REPEATED_KEEP_ALIVE,
    TIMED_PULSE,
    LATCHED_UNTIL_STOP
}

enum class TransportMode {
    STREAM_TCP,
    REPLAY
}

data class ConnectionBannerState(
    val connectionState: ConnectionState = ConnectionState.CONNECTED,
    val ageOfLastFixMs: Long = 0L,
    val isStale: Boolean = false,
    val linkStatusText: String = "Connected"
)

data class ReplayModeState(
    val selectedSessionName: String = "synthetic_test_route.json",
    val availableSessions: List<String> = listOf(
        "synthetic_test_route.json",
        "straight_line.json",
        "ninety_degree_turn.json",
        "s_turn.json",
        "stop_start.json",
        "landmark_reset.json"
    ),
    val speedMultiplier: Double = 1.0,
    val isPaused: Boolean = false,
    val loop: Boolean = false,
    val dropPackets: Boolean = false,
    val duplicatePackets: Boolean = false,
    val injectMalformed: Boolean = false,
    val simulateLinkDrop: Boolean = false,
    val simulateStall: Boolean = false,
    val simulatedManualMotionEnabled: Boolean = false
)

data class SettingsState(
    val staleTimeoutMs: Long = 1500L,
    val activeMotionStrategyName: String = "RepeatedKeepAlive",
    val motionStrategy: MotionStrategyType = MotionStrategyType.REPEATED_KEEP_ALIVE,
    val repeatIntervalMs: Long = 100L,
    val transportTypeName: String = "ReplayTransportClient",
    val transportMode: TransportMode = TransportMode.REPLAY,
    val tcpHost: String = "127.0.0.1",
    val tcpPort: Int = 8080,
    val videoUrl: String = "http://127.0.0.1:8081/stream"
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
    val connectionState: ConnectionState get() = connectionBanner.connectionState
    val fixAgeMs: Long? get() = if (connectionBanner.ageOfLastFixMs > 0) connectionBanner.ageOfLastFixMs else null
    val transportName: String get() = settings.transportTypeName
    val mapRenderModel: MapRenderModel get() = map

    /**
     * Hard Rule: ESTOP button is always present and active on every console layout and screen state.
     */
    val isEstopVisible: Boolean get() = true
}
