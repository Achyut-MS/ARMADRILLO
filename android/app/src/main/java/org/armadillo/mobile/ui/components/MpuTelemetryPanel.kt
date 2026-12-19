package org.armadillo.mobile.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.armadillo.mobile.feature.telemetry.MpuTelemetryState
import org.armadillo.mobile.ui.theme.DarkBorder
import org.armadillo.mobile.ui.theme.DarkCard
import org.armadillo.mobile.ui.theme.DarkSurface
import org.armadillo.mobile.ui.theme.StatusAmber
import org.armadillo.mobile.ui.theme.StatusGreen
import org.armadillo.mobile.ui.theme.StatusRed
import org.armadillo.mobile.ui.theme.TextMuted
import org.armadillo.mobile.ui.theme.TextPrimary
import org.armadillo.mobile.ui.theme.TextSecondary
import java.util.Locale

@Composable
fun MpuTelemetryPanel(
    model: MpuTelemetryState,
    modifier: Modifier = Modifier
) {
    val (statusText, statusColor) = when {
        model.imuOk == false -> "OFFLINE" to StatusRed
        model.imuSimulated == true -> "SIMULATED" to StatusAmber
        model.isStale -> "STALE" to StatusAmber
        model.hasAnyData -> "ONLINE" to StatusGreen
        else -> "AWAITING" to TextMuted
    }

    Surface(
        color = DarkCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DarkBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("mpu_telemetry_panel")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "MPU-6050 / IMU TELEMETRY",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = TextSecondary,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        fontFamily = FontFamily.Monospace
                    )
                )
                Surface(
                    color = statusColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.7f)),
                    modifier = Modifier.testTag("mpu_status_badge")
                ) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = statusColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        ),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                MpuCell("HDG", formatDeg(model.headingDeg), Modifier.weight(1f))
                MpuCell("PITCH", formatDeg(model.pitchDeg), Modifier.weight(1f))
                MpuCell("ROLL", formatDeg(model.rollDeg), Modifier.weight(1f))
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                MpuCell("AX", formatG(model.accelXG), Modifier.weight(1f))
                MpuCell("AY", formatG(model.accelYG), Modifier.weight(1f))
                MpuCell("AZ", formatG(model.accelZG), Modifier.weight(1f))
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                MpuCell("GX", formatDps(model.gyroXDps), Modifier.weight(1f))
                MpuCell("GY", formatDps(model.gyroYDps), Modifier.weight(1f))
                MpuCell("GZ", formatDps(model.gyroZDps), Modifier.weight(1f))
                MpuCell("TEMP", formatTemp(model.tempC), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MpuCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = DarkSurface,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, DarkBorder),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = TextMuted,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace
                )
            )
            Text(
                text = value,
                maxLines = 1,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            )
        }
    }
}

private fun formatDeg(v: Double?): String =
    v?.let { String.format(Locale.US, "%.1f\u00B0", it) } ?: "--"

private fun formatG(v: Double?): String =
    v?.let { String.format(Locale.US, "%.2fg", it) } ?: "--"

private fun formatDps(v: Double?): String =
    v?.let { String.format(Locale.US, "%.1f\u00B0/s", it) } ?: "--"

private fun formatTemp(v: Double?): String =
    v?.let { String.format(Locale.US, "%.1f\u00B0C", it) } ?: "--"
