package org.armadillo.mobile.feature.console

import kotlinx.serialization.json.JsonPrimitive
import org.armadillo.mobile.feature.telemetry.TelemetryPanelState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RobotStatusStateTest {

    @Test
    fun testHonestyBannersAndMapLabelsAndHealthParsing() {
        val raw = mapOf(
            "odometry_mode" to JsonPrimitive("simulated"),
            "odometry_simulated" to JsonPrimitive(true),
            "odometry_calibrated" to JsonPrimitive(0),
            "odometry_ok" to JsonPrimitive(1),
            "imu_simulated" to JsonPrimitive(true),
            "gas_simulated" to JsonPrimitive(true),
            "gas_ready" to JsonPrimitive(false),
            "gas_preheat_remaining_s" to JsonPrimitive(120),
            "gas_baseline_set" to JsonPrimitive(false),
            "drill_fitted" to JsonPrimitive(0),
            "drill_simulated" to JsonPrimitive(true),
            "estop_latched" to JsonPrimitive(true),
            "cpu_temp_c" to JsonPrimitive(82.5),
            "uptime_s" to JsonPrimitive(45.0),
            "motors_state" to JsonPrimitive("holding"),
            "watchdog_trips" to JsonPrimitive(2),
            "encoder_mismatch" to JsonPrimitive(1),
            "encoder_stalled" to JsonPrimitive(1),
            "methane_v" to JsonPrimitive(1.42),
            "custom_unknown_metric" to JsonPrimitive("hello_robot")
        )

        val status = RobotStatusState.fromTelemetry(raw)
        assertEquals("SIMULATED POSITION", status.mapPositionLabel)
        assertTrue(status.honestyBanners.any { it.contains("SIMULATED POSITION") })
        assertTrue(status.honestyBanners.any { it.contains("POSITION UNCALIBRATED") })
        assertTrue(status.honestyBanners.any { it.contains("SIMULATED IMU") })
        assertTrue(status.honestyBanners.any { it.contains("SIMULATED GAS") })

        assertTrue(status.plainLanguageWarnings.any { it.contains("ESTOP latched") })
        assertTrue(status.plainLanguageWarnings.any { it.contains("mismatch", ignoreCase = true) })
        assertTrue(status.plainLanguageWarnings.any { it.contains("stalled", ignoreCase = true) })
        assertTrue(status.plainLanguageWarnings.any { it.contains("preheating", ignoreCase = true) })
        assertTrue(status.plainLanguageWarnings.any { it.contains("baseline", ignoreCase = true) })
        assertTrue(status.plainLanguageWarnings.any { it.contains("watchdog", ignoreCase = true) })
        assertTrue(status.plainLanguageWarnings.any { it.contains("82.5") })
        assertTrue(status.plainLanguageWarnings.any { it.contains("not fitted", ignoreCase = true) })

        // Unknown keys render generically, and ppm is NEVER fabricated from voltage
        val telemetryPanel = TelemetryPanelState.fromMap(raw, distanceM = 0.0)
        val unknown = telemetryPanel.items.firstOrNull { it.key == "custom_unknown_metric" }
        assertEquals("hello_robot", unknown?.formattedValue)
        assertFalse(telemetryPanel.items.any { it.formattedValue.contains("ppm", ignoreCase = true) })
        assertFalse(status.plainLanguageWarnings.any { it.contains("ppm", ignoreCase = true) })
    }

    @Test
    fun testNoPositionFixAndUncalibratedLabels() {
        val noFix = RobotStatusState.fromTelemetry(
            mapOf("odometry_mode" to JsonPrimitive("disabled"), "odometry_ok" to JsonPrimitive(0))
        )
        assertEquals("NO POSITION FIX", noFix.mapPositionLabel)
        assertTrue(noFix.honestyBanners.any { it.contains("NO POSITION FIX") })

        val uncal = RobotStatusState.fromTelemetry(
            mapOf(
                "odometry_mode" to JsonPrimitive("real"),
                "odometry_simulated" to JsonPrimitive(false),
                "odometry_ok" to JsonPrimitive(1),
                "odometry_calibrated" to JsonPrimitive(0)
            )
        )
        assertEquals("POSITION UNCALIBRATED", uncal.mapPositionLabel)
        assertTrue(uncal.honestyBanners.any { it.contains("POSITION UNCALIBRATED") })
    }
}
