package org.armadillo.mobile.feature.telemetry

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import org.armadillo.mobile.core.model.HazardData
import org.armadillo.mobile.core.packet.PacketStats
import java.util.Locale

data class TelemetryItem(
    val key: String,
    val formattedValue: String,
    val rawElement: JsonElement
)

data class TelemetryPanelState(
    val distanceTravelledM: Double = 0.0,
    val items: List<TelemetryItem> = emptyList(),
    val isStale: Boolean = false
) {
    companion object {
        fun fromMap(
            rawMap: Map<String, JsonElement>,
            distanceM: Double,
            isStale: Boolean = false
        ): TelemetryPanelState {
            val items = rawMap.map { (k, v) ->
                val display = formatTelemetryValue(k, v)
                TelemetryItem(key = k, formattedValue = display, rawElement = v)
            }
            return TelemetryPanelState(
                distanceTravelledM = distanceM,
                items = items,
                isStale = isStale
            )
        }

        private fun formatTelemetryValue(key: String, element: JsonElement): String {
            if (element is JsonPrimitive) {
                val content = element.content
                return when {
                    key.contains("battery", ignoreCase = true) -> {
                        val num = content.toDoubleOrNull()
                        if (num != null) String.format(Locale.US, "%.1f V", num) else content
                    }
                    key.contains("temp", ignoreCase = true) -> {
                        val num = content.toDoubleOrNull()
                        if (num != null) String.format(Locale.US, "%.1f \u00B0C", num) else content
                    }
                    key.contains("pressure", ignoreCase = true) -> {
                        val num = content.toDoubleOrNull()
                        if (num != null) String.format(Locale.US, "%.1f kPa", num) else content
                    }
                    else -> content
                }
            }
            return element.toString()
        }
    }
}

data class HazardListState(
    val hazards: List<HazardData> = emptyList(),
    val selectedHazard: HazardData? = null
)

data class PacketStatsPanelState(
    val stats: PacketStats = PacketStats()
)

data class MpuTelemetryState(
    val imuOk: Boolean? = null,
    val imuSimulated: Boolean? = null,
    val headingDeg: Double? = null,
    val pitchDeg: Double? = null,
    val rollDeg: Double? = null,
    val yawDeg: Double? = null,
    val accelXG: Double? = null,
    val accelYG: Double? = null,
    val accelZG: Double? = null,
    val gyroXDps: Double? = null,
    val gyroYDps: Double? = null,
    val gyroZDps: Double? = null,
    val tempC: Double? = null,
    val isStale: Boolean = false
) {
    val hasAnyData: Boolean
        get() = imuOk != null || headingDeg != null || pitchDeg != null || rollDeg != null ||
            yawDeg != null || accelXG != null || accelYG != null || accelZG != null ||
            gyroXDps != null || gyroYDps != null || gyroZDps != null || tempC != null

    companion object {
        fun fromTelemetry(
            rawMap: Map<String, JsonElement>,
            stateHeadingDeg: Double?,
            isStale: Boolean = false
        ): MpuTelemetryState {
            fun readBool(key: String): Boolean? {
                val p = rawMap[key] as? JsonPrimitive ?: return null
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
                (rawMap[key] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() }

            val yaw = readDouble("imu_yaw_deg")
            return MpuTelemetryState(
                imuOk = readBool("imu_ok"),
                imuSimulated = readBool("imu_simulated"),
                headingDeg = stateHeadingDeg ?: yaw,
                pitchDeg = readDouble("imu_pitch_deg"),
                rollDeg = readDouble("imu_roll_deg"),
                yawDeg = yaw,
                accelXG = readDouble("imu_ax_g"),
                accelYG = readDouble("imu_ay_g"),
                accelZG = readDouble("imu_az_g"),
                gyroXDps = readDouble("imu_gx_dps"),
                gyroYDps = readDouble("imu_gy_dps"),
                gyroZDps = readDouble("imu_gz_dps"),
                tempC = readDouble("imu_temp_c"),
                isStale = isStale
            )
        }
    }
}
