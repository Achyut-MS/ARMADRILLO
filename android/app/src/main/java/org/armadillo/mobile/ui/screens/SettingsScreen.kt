package org.armadillo.mobile.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.armadillo.mobile.core.network.ConnectionTestReport
import org.armadillo.mobile.core.network.ConnectionTester
import org.armadillo.mobile.core.network.ProbeStatus
import org.armadillo.mobile.feature.console.MotionStrategyType
import org.armadillo.mobile.feature.console.SettingsState
import org.armadillo.mobile.feature.console.TransportMode
import org.armadillo.mobile.ui.theme.AccentCyan
import org.armadillo.mobile.ui.theme.DarkBackground
import org.armadillo.mobile.ui.theme.DarkBorder
import org.armadillo.mobile.ui.theme.DarkCard
import org.armadillo.mobile.ui.theme.DarkSurface
import org.armadillo.mobile.ui.theme.StatusAmber
import org.armadillo.mobile.ui.theme.StatusGreen
import org.armadillo.mobile.ui.theme.StatusRed
import org.armadillo.mobile.ui.theme.TextPrimary
import org.armadillo.mobile.ui.theme.TextSecondary

@Composable
fun SettingsScreen(
    settings: SettingsState,
    onSaveSettings: (SettingsState) -> Unit,
    onTestConnection: suspend (host: String, port: Int, videoUrl: String) -> ConnectionTestReport = { h, p, v ->
        ConnectionTester().test(h, p, v)
    },
    modifier: Modifier = Modifier
) {
    var host by remember(settings.tcpHost) { mutableStateOf(settings.tcpHost) }
    var portText by remember(settings.tcpPort) { mutableStateOf(settings.tcpPort.toString()) }
    var videoUrl by remember(settings.videoUrl) { mutableStateOf(settings.videoUrl) }
    var transportMode by remember(settings.transportMode) { mutableStateOf(settings.transportMode) }
    var staleTimeoutMs by remember(settings.staleTimeoutMs) { mutableStateOf(settings.staleTimeoutMs) }
    var motionStrategy by remember(settings.motionStrategy) { mutableStateOf(settings.motionStrategy) }
    var repeatIntervalMs by remember(settings.repeatIntervalMs) { mutableStateOf(settings.repeatIntervalMs) }
    var isTestingConnection by remember { mutableStateOf(false) }
    var testReport by remember { mutableStateOf<ConnectionTestReport?>(null) }
    val coroutineScope = rememberCoroutineScope()

    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(16.dp)
            .verticalScroll(scrollState)
            .testTag("settings_screen")
    ) {
        Text(
            text = "SYSTEM SETTINGS",
            style = MaterialTheme.typography.headlineMedium.copy(
                color = AccentCyan,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
        )

        Spacer(modifier = Modifier.height(16.dp))

        // 1. Transport Mode & Robot Connection
        Surface(
            color = DarkCard,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, DarkBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = "TRANSPORT CARRIER (TBD-1)",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = TextSecondary,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = transportMode == TransportMode.STREAM_TCP,
                        onClick = { transportMode = TransportMode.STREAM_TCP },
                        label = { Text("STREAM (TCP / Wi-Fi)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentCyan,
                            containerColor = DarkSurface
                        ),
                        border = BorderStroke(1.dp, if (transportMode == TransportMode.STREAM_TCP) AccentCyan else DarkBorder),
                        modifier = Modifier.testTag("chip_transport_tcp")
                    )

                    FilterChip(
                        selected = transportMode == TransportMode.REPLAY,
                        onClick = { transportMode = TransportMode.REPLAY },
                        label = { Text("REPLAY (Offline Golden)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentCyan,
                            containerColor = DarkSurface
                        ),
                        border = BorderStroke(1.dp, if (transportMode == TransportMode.REPLAY) AccentCyan else DarkBorder),
                        modifier = Modifier.testTag("chip_transport_replay")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = host,
                    onValueChange = { newHost ->
                        val oldDefault = "http://$host:8081/stream"
                        host = newHost
                        if (videoUrl == oldDefault || videoUrl.isEmpty()) {
                            videoUrl = "http://$newHost:8081/stream"
                        }
                    },
                    label = { Text("Robot Host IP / Address") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = DarkBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("input_host")
                )

                Spacer(modifier = Modifier.height(6.dp))

                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it },
                    label = { Text("Robot TCP Port") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = DarkBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("input_port")
                )

                Spacer(modifier = Modifier.height(6.dp))

                OutlinedTextField(
                    value = videoUrl,
                    onValueChange = { videoUrl = it },
                    label = { Text("MJPEG Video Stream URL (HTTP)") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = DarkBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("input_video_url")
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = {
                            transportMode = TransportMode.STREAM_TCP
                            host = "10.0.2.2"
                            portText = "8080"
                            videoUrl = "http://10.0.2.2:8081/stream"
                        },
                        border = BorderStroke(1.dp, AccentCyan),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_emulator_preset")
                    ) {
                        Text(
                            text = "Emulator preset",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = AccentCyan,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        )
                    }

                    Button(
                        onClick = {
                            val parsedPort = portText.toIntOrNull() ?: 8080
                            isTestingConnection = true
                            coroutineScope.launch {
                                testReport = onTestConnection(host, parsedPort, videoUrl)
                                isTestingConnection = false
                            }
                        },
                        enabled = !isTestingConnection,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DarkSurface,
                            contentColor = AccentCyan
                        ),
                        border = BorderStroke(1.dp, AccentCyan),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("btn_test_connection")
                    ) {
                        Text(
                            text = if (isTestingConnection) "Testing..." else "Test connection",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        )
                    }
                }

                testReport?.let { report ->
                    Spacer(modifier = Modifier.height(8.dp))
                    val controlColor = when (report.control.status) {
                        ProbeStatus.OK -> StatusGreen
                        ProbeStatus.TIMEOUT, ProbeStatus.WRONG_WIFI -> StatusAmber
                        ProbeStatus.REFUSED, ProbeStatus.ERROR -> StatusRed
                    }
                    val videoColor = when (report.video.status) {
                        ProbeStatus.OK -> StatusGreen
                        ProbeStatus.TIMEOUT, ProbeStatus.WRONG_WIFI -> StatusAmber
                        ProbeStatus.REFUSED, ProbeStatus.ERROR -> StatusRed
                    }
                    Text(
                        text = "Control link (${host}:${portText}): ${report.control.detail}",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = controlColor,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        ),
                        modifier = Modifier.testTag("test_result_control")
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Video stream: ${report.video.detail}",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = videoColor,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        ),
                        modifier = Modifier.testTag("test_result_video")
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 2. Motion Strategy Selection
        Surface(
            color = DarkCard,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, DarkBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = "MOTION DRIVE STRATEGY (TBD-2)",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = TextSecondary,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                )

                Spacer(modifier = Modifier.height(8.dp))

                MotionStrategyType.values().forEach { strategy ->
                    val isSelected = motionStrategy == strategy
                    FilterChip(
                        selected = isSelected,
                        onClick = { motionStrategy = strategy },
                        label = {
                            Text(
                                text = when (strategy) {
                                    MotionStrategyType.REPEATED_KEEP_ALIVE -> "Repeated Keep-Alive (Default)"
                                    MotionStrategyType.TIMED_PULSE -> "Timed Pulse"
                                    MotionStrategyType.LATCHED_UNTIL_STOP -> "Latched Until Stop"
                                }
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentCyan,
                            containerColor = DarkSurface
                        ),
                        border = BorderStroke(1.dp, if (isSelected) AccentCyan else DarkBorder),
                        modifier = Modifier.padding(vertical = 2.dp).testTag("chip_strategy_${strategy.name}")
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 3. Timing & Stale Thresholds
        Surface(
            color = DarkCard,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, DarkBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "STALE TIMEOUT (TBD-5)",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = TextSecondary,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    )
                    Text(
                        text = "${staleTimeoutMs}ms",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = AccentCyan,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    )
                }

                Slider(
                    value = staleTimeoutMs.toFloat(),
                    onValueChange = { staleTimeoutMs = it.toLong() },
                    valueRange = 500f..5000f,
                    steps = 9,
                    colors = SliderDefaults.colors(
                        thumbColor = AccentCyan,
                        activeTrackColor = AccentCyan,
                        inactiveTrackColor = DarkSurface
                    ),
                    modifier = Modifier.testTag("slider_stale_timeout")
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Save & Apply Button
        Button(
            onClick = {
                val parsedPort = portText.toIntOrNull() ?: 8080
                val strategyName = when (motionStrategy) {
                    MotionStrategyType.REPEATED_KEEP_ALIVE -> "RepeatedKeepAlive"
                    MotionStrategyType.TIMED_PULSE -> "TimedPulse"
                    MotionStrategyType.LATCHED_UNTIL_STOP -> "LatchedUntilStop"
                }
                onSaveSettings(
                    settings.copy(
                        transportMode = transportMode,
                        transportTypeName = if (transportMode == TransportMode.STREAM_TCP) "StreamTransportClient" else "ReplayTransportClient",
                        tcpHost = host,
                        tcpPort = parsedPort,
                        videoUrl = videoUrl,
                        staleTimeoutMs = staleTimeoutMs,
                        motionStrategy = motionStrategy,
                        activeMotionStrategyName = strategyName,
                        repeatIntervalMs = repeatIntervalMs
                    )
                )
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = AccentCyan,
                contentColor = DarkBackground
            ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("btn_save_settings")
        ) {
            Text(
                text = "APPLY SETTINGS",
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            )
        }
    }
}
