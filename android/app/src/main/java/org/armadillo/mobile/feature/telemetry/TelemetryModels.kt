package org.armadillo.mobile.feature.telemetry

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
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
