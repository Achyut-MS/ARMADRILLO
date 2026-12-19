package org.armadillo.mobile.feature.console

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import org.armadillo.mobile.core.connection.ConnectionState
import org.armadillo.mobile.core.connection.SystemAlert
import org.armadillo.mobile.feature.controls.ControlsPanelState
import org.armadillo.mobile.feature.map.MapRenderModel
import org.armadillo.mobile.feature.seams.DebrisAssist
import org.armadillo.mobile.feature.seams.PlaceholderDebrisAssist
import org.armadillo.mobile.feature.seams.PlaceholderVideoSource
import org.armadillo.mobile.feature.seams.VideoSource
import org.armadillo.mobile.feature.telemetry.HazardListState
import org.armadillo.mobile.feature.telemetry.MpuTelemetryState
import org.armadillo.mobile.feature.telemetry.PacketStatsPanelState
import org.armadillo.mobile.feature.telemetry.TelemetryPanelState
import java.util.Locale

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
    val selectedSessionName: String = "straight_line.json",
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
    val tcpHost: String = "10.42.0.1",
    val tcpPort: Int = 8080,
    val videoUrl: String = "http://10.42.0.1:8081/stream"
)

data class RobotStatusState(
    val odometryMode: String? = null,
    val odometrySimulated: Boolean? = null,
    val odometryCalibrated: Boolean? = null,
    val odometryOk: Boolean? = null,
    val imuSimulated: Boolean? = null,
    val gasSimulated: Boolean? = null,
    val gasReady: Boolean? = null,
    val gasPreheatRemainingS: Double? = null,
    val gasBaselineSet: Boolean? = null,
    val drillFitted: Boolean? = null,
    val drillSimulated: Boolean? = null,
    val estopLatched: Boolean? = null,
    val cpuTempC: Double? = null,
    val uptimeS: Double? = null,
    val motorsState: String? = null,
    val watchdogTrips: Long? = null,
    val encoderMismatch: Boolean? = null,
    val encoderStalled: Boolean? = null,
    val hasAnyTelemetry: Boolean = false
) {
    val mapPositionLabel: String?
        get() = when {
            odometryOk == false || odometryMode == "disabled" -> "NO POSITION FIX"
            odometrySimulated == true || odometryMode == "simulated" -> "SIMULATED POSITION"
            odometryCalibrated == false -> "POSITION UNCALIBRATED"
            else -> null
        }

    val honestyBanners: List<String>
        get() = buildList {
            if (odometrySimulated == true || odometryMode == "simulated") {
                add("SIMULATED POSITION — odometry is software-simulated, not real encoders")
            }
            if (odometryOk == false || odometryMode == "disabled") {
                add("NO POSITION FIX — wheel encoders are disabled or offline")
            }
            if (odometryCalibrated == false) {
                add("POSITION UNCALIBRATED — run calibrate_odometry.py before trusting distances")
            }
            if (imuSimulated == true) {
                add("SIMULATED IMU — heading is simulated, not live MPU-6050")
            }
            if (gasSimulated == true) {
                add("SIMULATED GAS DATA — sensor alerts include synthetic values")
            }
        }

    val plainLanguageWarnings: List<String>
        get() = buildList {
            if (estopLatched == true) {
                add("ESTOP latched on robot — clear latch physically on the robot")
            }
            if (encoderMismatch == true) {
                add("Left/right belt encoder mismatch detected while moving")
            }
            if (encoderStalled == true) {
                add("Encoders stalled while motors were commanded")
            }
            val preheat = gasPreheatRemainingS
            if (gasReady == false && preheat != null && preheat > 0.0) {
                add("Gas sensor preheating (${preheat.toInt()} s left) — alerts suppressed")
            } else if (gasReady == false) {
                add("Gas sensor not ready")
            }
            if (gasBaselineSet == false) {
                add("Clean-air gas baseline not set yet")
            }
            if ((watchdogTrips ?: 0L) > 0L) {
                add("Motor watchdog tripped $watchdogTrips time(s)")
            }
            val temp = cpuTempC
            if (temp != null && temp >= 80.0) {
                add("High Pi CPU temperature (${String.format(Locale.US, "%.1f", temp)} \u00B0C)")
            }
            if (drillFitted == false) {
                add("Debris drill not fitted on chassis")
            }
            if (drillSimulated == true) {
                add("Drill driver is simulated")
            }
        }

    companion object {
        fun fromTelemetry(raw: Map<String, JsonElement>): RobotStatusState {
            if (raw.isEmpty()) return RobotStatusState()

            fun readBool(key: String): Boolean? {
                val p = raw[key] as? JsonPrimitive ?: return null
                p.booleanOrNull?.let { return it }
                p.longOrNull?.let { return it != 0L }
                p.doubleOrNull?.let { return it != 0.0 }
                return when (p.contentOrNull?.trim()?.lowercase()) {
                    "true", "1", "yes", "on" -> true
                    "false", "0", "no", "off" -> false
                    else -> null
                }
            }

            fun readDouble(key: String): Double? =
                (raw[key] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() }

            fun readLong(key: String): Long? =
                (raw[key] as? JsonPrimitive)?.let {
                    it.longOrNull ?: it.doubleOrNull?.toLong() ?: it.contentOrNull?.toLongOrNull()
                }

            fun readString(key: String): String? =
                (raw[key] as? JsonPrimitive)?.contentOrNull

            return RobotStatusState(
                odometryMode = readString("odometry_mode")?.lowercase(),
                odometrySimulated = readBool("odometry_simulated"),
                odometryCalibrated = readBool("odometry_calibrated"),
                odometryOk = readBool("odometry_ok"),
                imuSimulated = readBool("imu_simulated"),
                gasSimulated = readBool("gas_simulated"),
                gasReady = readBool("gas_ready"),
                gasPreheatRemainingS = readDouble("gas_preheat_remaining_s"),
                gasBaselineSet = readBool("gas_baseline_set"),
                drillFitted = readBool("drill_fitted"),
                drillSimulated = readBool("drill_simulated"),
                estopLatched = readBool("estop_latched"),
                cpuTempC = readDouble("cpu_temp_c"),
                uptimeS = readDouble("uptime_s"),
                motorsState = readString("motors_state"),
                watchdogTrips = readLong("watchdog_trips"),
                encoderMismatch = readBool("encoder_mismatch"),
                encoderStalled = readBool("encoder_stalled"),
                hasAnyTelemetry = true
            )
        }
    }
}

data class ConsoleUiState(
    val layoutMode: ConsoleLayoutMode = ConsoleLayoutMode.LANDSCAPE_SPLIT,
    val activeTab: ConsoleTab = ConsoleTab.OPERATOR_RUN,
    val connectionBanner: ConnectionBannerState = ConnectionBannerState(),
    val alerts: List<SystemAlert> = emptyList(),
    val map: MapRenderModel = MapRenderModel(),
    val controls: ControlsPanelState = ControlsPanelState(),
    val telemetry: TelemetryPanelState = TelemetryPanelState(),
    val mpuTelemetry: MpuTelemetryState = MpuTelemetryState(),
    val robotStatus: RobotStatusState = RobotStatusState(),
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
    val honestyBanners: List<String> get() = robotStatus.honestyBanners

    /**
     * Hard Rule: ESTOP button is always present and active on every console layout and screen state.
     */
    val isEstopVisible: Boolean get() = true
}
