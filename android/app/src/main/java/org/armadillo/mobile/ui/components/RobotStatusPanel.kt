package org.armadillo.mobile.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.armadillo.mobile.feature.console.RobotStatusState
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
fun HonestyBannerBar(
    banners: List<String>,
    modifier: Modifier = Modifier
) {
    if (banners.isEmpty()) return

    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("honesty_banner_bar")
    ) {
        banners.forEachIndexed { index, banner ->
            val isNoFix = banner.startsWith("NO POSITION FIX")
            val tint = if (isNoFix) StatusRed else StatusAmber
            Surface(
                color = tint.copy(alpha = 0.18f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.5.dp, tint),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("honesty_banner_$index")
            ) {
                Text(
                    text = banner,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = tint,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    ),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RobotStatusPanel(
    status: RobotStatusState,
    modifier: Modifier = Modifier
) {
    Surface(
        color = DarkCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DarkBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("robot_status_panel")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "ROBOT STATUS & HEALTH",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = TextSecondary,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    fontFamily = FontFamily.Monospace
                )
            )

            Spacer(modifier = Modifier.height(6.dp))

            status.plainLanguageWarnings.forEach { warning ->
                Surface(
                    color = StatusAmber.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp)
                ) {
                    Text(
                        text = warning,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = StatusAmber,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace
                        ),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            }

            if (!status.hasAnyTelemetry) {
                Text(
                    text = "Awaiting robot status telemetry...",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = TextMuted,
                        fontSize = 11.sp
                    )
                )
            } else {
                val entries = buildList<Triple<String, String, Boolean?>> {
                    status.odometryMode?.let { add(Triple("ODOM MODE", it.uppercase(), it != "disabled" && it != "simulated")) }
                    status.odometryOk?.let { add(Triple("ODOM OK", if (it) "OK" else "NO FIX", it)) }
                    status.odometryCalibrated?.let { add(Triple("CALIBRATED", if (it) "YES" else "NO", it)) }
                    status.imuSimulated?.let { add(Triple("IMU", if (it) "SIMULATED" else "REAL", !it)) }
                    status.gasSimulated?.let { add(Triple("GAS", if (it) "SIMULATED" else "REAL", !it)) }
                    status.gasReady?.let { add(Triple("GAS READY", if (it) "READY" else "WARMING", it)) }
                    status.gasPreheatRemainingS?.let { add(Triple("PREHEAT", "${it.toInt()} s", it <= 0.0)) }
                    status.gasBaselineSet?.let { add(Triple("BASELINE", if (it) "SET" else "UNSET", it)) }
                    status.drillFitted?.let { add(Triple("DRILL", if (it) "FITTED" else "NOT FITTED", null)) }
                    status.estopLatched?.let { add(Triple("ESTOP LATCH", if (it) "LATCHED" else "CLEAR", !it)) }
                    status.motorsState?.let { add(Triple("MOTORS", it.uppercase(), null)) }
                    status.watchdogTrips?.let { add(Triple("WATCHDOG TRIPS", it.toString(), it == 0L)) }
                    status.encoderMismatch?.let { add(Triple("ENC MISMATCH", if (it) "YES" else "NO", !it)) }
                    status.encoderStalled?.let { add(Triple("ENC STALLED", if (it) "YES" else "NO", !it)) }
                    status.cpuTempC?.let { add(Triple("CPU TEMP", String.format(Locale.US, "%.1f \u00B0C", it), it < 80.0)) }
                    status.uptimeS?.let { add(Triple("UPTIME", "${it.toInt()} s", null)) }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    entries.forEach { (label, value, isGood) ->
                        val valColor = when (isGood) {
                            true -> StatusGreen
                            false -> StatusAmber
                            null -> TextPrimary
                        }
                        Surface(
                            color = DarkSurface,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, DarkBorder)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = TextMuted,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                )
                                Text(
                                    text = value,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = valColor,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
