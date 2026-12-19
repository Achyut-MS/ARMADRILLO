package org.armadillo.mobile.feature.telemetry

import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MpuTelemetryStateTest {

    @Test
    fun testParsesFullEsp32MpuTelemetry() {
        val raw = mapOf(
            "imu_ok" to JsonPrimitive(true),
            "imu_ax_g" to JsonPrimitive(0.012),
            "imu_ay_g" to JsonPrimitive(-0.045),
            "imu_az_g" to JsonPrimitive(0.998),
            "imu_gx_dps" to JsonPrimitive(1.25),
            "imu_gy_dps" to JsonPrimitive(-0.5),
            "imu_gz_dps" to JsonPrimitive(12.3),
            "imu_pitch_deg" to JsonPrimitive(-0.7),
            "imu_roll_deg" to JsonPrimitive(-2.6),
            "imu_yaw_deg" to JsonPrimitive(45.2),
            "imu_temp_c" to JsonPrimitive(34.8)
        )

        val state = MpuTelemetryState.fromTelemetry(raw, stateHeadingDeg = 46.5, isStale = false)
        assertTrue(state.hasAnyData)
        assertEquals(true, state.imuOk)
        assertEquals(46.5, state.headingDeg!!, 1e-6)
        assertEquals(45.2, state.yawDeg!!, 1e-6)
        assertEquals(-0.7, state.pitchDeg!!, 1e-6)
        assertEquals(-2.6, state.rollDeg!!, 1e-6)
        assertEquals(0.012, state.accelXG!!, 1e-6)
        assertEquals(-0.045, state.accelYG!!, 1e-6)
        assertEquals(0.998, state.accelZG!!, 1e-6)
        assertEquals(1.25, state.gyroXDps!!, 1e-6)
        assertEquals(-0.5, state.gyroYDps!!, 1e-6)
        assertEquals(12.3, state.gyroZDps!!, 1e-6)
        assertEquals(34.8, state.tempC!!, 1e-6)
        assertFalse(state.isStale)
    }

    @Test
    fun testHeadingOnlyAndOfflineStates() {
        val headingOnly = MpuTelemetryState.fromTelemetry(emptyMap(), stateHeadingDeg = 90.0)
        assertTrue(headingOnly.hasAnyData)
        assertEquals(90.0, headingOnly.headingDeg!!, 1e-6)
        assertNull(headingOnly.accelXG)
        assertNull(headingOnly.imuOk)

        val offline = MpuTelemetryState.fromTelemetry(
            mapOf("imu_ok" to JsonPrimitive(0), "imu_simulated" to JsonPrimitive(true)),
            stateHeadingDeg = null,
            isStale = true
        )
        assertEquals(false, offline.imuOk)
        assertEquals(true, offline.imuSimulated)
        assertTrue(offline.isStale)
        assertNull(offline.headingDeg)
    }
}
