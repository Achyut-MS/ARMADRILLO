package org.armadillo.mobile.core.connection

import java.util.Locale

sealed interface SystemAlert {
    val message: String
    val timestampMs: Long

    data class LinkLost(
        val reason: String?,
        override val timestampMs: Long,
        override val message: String = "Link lost: ${reason ?: "Connection dropped"}"
    ) : SystemAlert

    data class StalePosition(
        val ageMs: Long,
        override val timestampMs: Long,
        override val message: String = "Position stale (${String.format(Locale.US, "%.1f", ageMs / 1000.0)}s since last fix)"
    ) : SystemAlert

    data class ControlLost(
        override val timestampMs: Long,
        override val message: String = "CONTROL LOST: Connection dropped during active driving command"
    ) : SystemAlert

    data class SchemaVersionWarning(
        val foundVersion: Int?,
        override val timestampMs: Long,
        override val message: String = "Schema version mismatch: found v=$foundVersion, expected v=1"
    ) : SystemAlert

    data class RisingCounters(
        val malformed: Long,
        val duplicate: Long,
        val outOfOrder: Long,
        override val timestampMs: Long,
        override val message: String = "Packet anomalies detected (malformed=$malformed, dup=$duplicate, outOfOrder=$outOfOrder)"
    ) : SystemAlert

    data class HazardReceived(
        val hazardClass: String,
        val confidence: Double,
        val x_m: Double,
        val y_m: Double,
        override val timestampMs: Long,
        override val message: String = "HAZARD DETECTED: ${hazardClass.uppercase()} (${(confidence * 100).toInt()}%) at ($x_m, $y_m)"
    ) : SystemAlert

    data class SequenceReset(
        val reason: String = "Robot reconnected or new session started",
        override val timestampMs: Long,
        override val message: String = "SEQUENCE RESET: Sequence tracking reset ($reason)"
    ) : SystemAlert

    data class LandmarkIgnored(
        val reason: String,
        override val timestampMs: Long,
        override val message: String = "LANDMARK IGNORED: $reason"
    ) : SystemAlert

    data class EstopClearedLocally(
        override val timestampMs: Long,
        override val message: String = "ESTOP cleared on app only — robot latch must be cleared on the robot"
    ) : SystemAlert
}
