package org.armadillo.mobile.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.armadillo.mobile.feature.console.ReplayModeState
import org.armadillo.mobile.ui.theme.AccentCyan
import org.armadillo.mobile.ui.theme.DarkBackground
import org.armadillo.mobile.ui.theme.DarkBorder
import org.armadillo.mobile.ui.theme.DarkCard
import org.armadillo.mobile.ui.theme.DarkSurface
import org.armadillo.mobile.ui.theme.StatusAmber
import org.armadillo.mobile.ui.theme.TextMuted
import org.armadillo.mobile.ui.theme.TextPrimary
import org.armadillo.mobile.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReplayScreen(
    replayState: ReplayModeState,
    onSessionSelected: (String) -> Unit,
    onSpeedChanged: (Double) -> Unit,
    onPauseToggle: () -> Unit,
    onResetReplay: () -> Unit,
    onFaultToggle: (stall: Boolean, drop: Boolean, dup: Boolean, malformed: Boolean) -> Unit,
    onSimulatedManualMotionToggle: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(16.dp)
            .verticalScroll(scrollState)
            .testTag("replay_screen")
    ) {
        Text(
            text = "REPLAY & TEST CONTROLS",
            style = MaterialTheme.typography.headlineMedium.copy(
                color = AccentCyan,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
        )

        Spacer(modifier = Modifier.height(16.dp))

        // 1. Session Picker
        Surface(
            color = DarkCard,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, DarkBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = "SELECT GOLDEN SESSION",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = TextSecondary,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    replayState.availableSessions.forEach { session ->
                        val isSelected = session == replayState.selectedSessionName
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSessionSelected(session) },
                            label = {
                                Text(
                                    text = session.removeSuffix(".json"),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (isSelected) DarkBackground else TextPrimary
                                    )
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentCyan,
                                containerColor = DarkSurface
                            ),
                            border = BorderStroke(1.dp, if (isSelected) AccentCyan else DarkBorder),
                            modifier = Modifier.testTag("chip_session_$session")
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 2. Playback Speed & Controls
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
                        text = "PLAYBACK SPEED",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = TextSecondary,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    )
                    Text(
                        text = "${"%.2f".format(replayState.speedMultiplier)}x",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = AccentCyan,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    )
                }

                Slider(
                    value = replayState.speedMultiplier.toFloat(),
                    onValueChange = { onSpeedChanged(it.toDouble()) },
                    valueRange = 0.25f..5.0f,
                    steps = 18,
                    colors = SliderDefaults.colors(
                        thumbColor = AccentCyan,
                        activeTrackColor = AccentCyan,
                        inactiveTrackColor = DarkSurface
                    ),
                    modifier = Modifier.testTag("slider_replay_speed")
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = onPauseToggle,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (replayState.isPaused) AccentCyan else DarkSurface,
                            contentColor = if (replayState.isPaused) DarkBackground else TextPrimary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, DarkBorder),
                        modifier = Modifier.weight(1f).testTag("btn_replay_pause_toggle")
                    ) {
                        Icon(
                            imageVector = if (replayState.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                            contentDescription = "Play/Pause"
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = if (replayState.isPaused) "RESUME" else "PAUSE")
                    }

                    Button(
                        onClick = onResetReplay,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DarkSurface,
                            contentColor = TextPrimary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, DarkBorder),
                        modifier = Modifier.weight(1f).testTag("btn_replay_reset")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Reset"
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "SEEK START")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 3. Fault Injection Toggles
        Surface(
            color = DarkCard,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, DarkBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = "FAULT INJECTION (TEST HARNESS)",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = StatusAmber,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                )

                Spacer(modifier = Modifier.height(8.dp))

                FaultRow(
                    label = "Stall Link (Trigger STALE)",
                    checked = replayState.simulateStall,
                    onCheckedChange = {
                        onFaultToggle(it, replayState.dropPackets, replayState.duplicatePackets, replayState.injectMalformed)
                    },
                    tag = "switch_fault_stall"
                )

                FaultRow(
                    label = "Drop Packets",
                    checked = replayState.dropPackets,
                    onCheckedChange = {
                        onFaultToggle(replayState.simulateStall, it, replayState.duplicatePackets, replayState.injectMalformed)
                    },
                    tag = "switch_fault_drop"
                )

                FaultRow(
                    label = "Duplicate Packets",
                    checked = replayState.duplicatePackets,
                    onCheckedChange = {
                        onFaultToggle(replayState.simulateStall, replayState.dropPackets, it, replayState.injectMalformed)
                    },
                    tag = "switch_fault_dup"
                )

                FaultRow(
                    label = "Inject Malformed JSON",
                    checked = replayState.injectMalformed,
                    onCheckedChange = {
                        onFaultToggle(replayState.simulateStall, replayState.dropPackets, replayState.duplicatePackets, it)
                    },
                    tag = "switch_fault_malformed"
                )

                FaultRow(
                    label = "SIMULATED MANUAL MOTION",
                    checked = replayState.simulatedManualMotionEnabled,
                    onCheckedChange = onSimulatedManualMotionToggle,
                    tag = "switch_simulated_manual_motion"
                )
            }
        }
    }
}

@Composable
private fun FaultRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                color = TextPrimary,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace
            )
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = StatusAmber,
                checkedTrackColor = StatusAmber.copy(alpha = 0.4f),
                uncheckedThumbColor = TextMuted,
                uncheckedTrackColor = DarkSurface
            ),
            modifier = Modifier.testTag(tag)
        )
    }
}
