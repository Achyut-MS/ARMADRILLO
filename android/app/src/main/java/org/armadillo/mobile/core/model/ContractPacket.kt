package org.armadillo.mobile.core.model

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class PositionM(
    val x_m: Double,
    val y_m: Double
)

@Serializable
sealed interface ContractPacket {
    val v: Int
    val sequence: Long
    val timestamp_ms: Long
}

@Serializable
@SerialName("state")
data class StatePacket(
    override val v: Int = 1,
    override val sequence: Long,
    override val timestamp_ms: Long,
    val position: PositionM,
    val heading_deg: Double,
    val distance_m: Double,
    val anchor_id: String? = null,
    val drift_since_anchor_m: Double? = null
) : ContractPacket

@Serializable
@SerialName("event")
data class EventPacket(
    override val v: Int = 1,
    override val sequence: Long,
    override val timestamp_ms: Long,
    val event: LandmarkAppliedEvent
) : ContractPacket

@Serializable
data class LandmarkAppliedEvent(
    val name: String,
    val id: String,
    val x_m: Double,
    val y_m: Double,
    val correction_m: Double
)

@Serializable
@SerialName("hazard")
data class HazardPacket(
    override val v: Int = 1,
    override val sequence: Long,
    override val timestamp_ms: Long,
    val hazard: HazardData
) : ContractPacket

@Serializable
data class HazardData(
    @SerialName("class")
    val hazardClass: String,
    val confidence: Double,
    val x_m: Double,
    val y_m: Double,
    val simulated: Boolean? = null
)

@Serializable
@SerialName("telemetry")
data class TelemetryPacket(
    override val v: Int = 1,
    override val sequence: Long,
    override val timestamp_ms: Long,
    val telemetry: Map<String, JsonElement>
) : ContractPacket

@Serializable
enum class CommandType {
    FORWARD, REVERSE, LEFT, RIGHT, STOP, ESTOP, LANDMARK_SET,
    DRILL_ON, DRILL_OFF, LED_ON, LED_OFF, LANDMARK_RESET,
    MOTOR1_ON, MOTOR1_OFF, MOTOR2_ON, MOTOR2_OFF
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
@SerialName("command")
data class CommandPacket(
    override val v: Int = 1,
    override val sequence: Long,
    override val timestamp_ms: Long,
    val command: CommandType,
    // PROPOSAL (docs/person2/contract-proposals.md 2.5): LANDMARK_SET only.
    // NEVER keeps the key off the wire when unset, even with encodeDefaults = true.
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val landmark_id: String? = null
) : ContractPacket
