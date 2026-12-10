package org.armadillo.mobile.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.armadillo.mobile.feature.console.ConsoleUiState
import org.armadillo.mobile.feature.console.SettingsState
import org.armadillo.mobile.feature.map.MapGestureController
import org.armadillo.mobile.ui.components.AlertsBar
import org.armadillo.mobile.ui.components.CameraFeedPanel
import org.armadillo.mobile.ui.components.ConnectionBanner
import org.armadillo.mobile.ui.components.DrillButton
import org.armadillo.mobile.ui.components.DriveDirection
import org.armadillo.mobile.ui.components.DrivePad
import org.armadillo.mobile.ui.components.EstopButton
import org.armadillo.mobile.ui.components.HazardListPanel
import org.armadillo.mobile.ui.components.HonestyBannerBar
import org.armadillo.mobile.ui.components.LandmarkButton
import org.armadillo.mobile.ui.components.LandmarkResetButton
import org.armadillo.mobile.ui.components.LedButton
import org.armadillo.mobile.ui.components.MapCanvas
import org.armadillo.mobile.ui.components.PacketStatsPanel
import org.armadillo.mobile.ui.components.RobotStatusPanel
import org.armadillo.mobile.ui.components.TelemetryPanel
import org.armadillo.mobile.ui.theme.AccentCyan
import org.armadillo.mobile.ui.theme.DarkBackground
import org.armadillo.mobile.ui.theme.DarkBorder
import org.armadillo.mobile.ui.theme.DarkSurface
import org.armadillo.mobile.ui.theme.TextMuted

@Composable
fun ConsoleScreen(
    uiState: ConsoleUiState,
    gestureController: MapGestureController,
    onDirectionPress: (DriveDirection) -> Unit,
    onDirectionRelease: (DriveDirection) -> Unit,
    onStopClick: () -> Unit,
    onEstopClick: () -> Unit,
    onClearEstopClick: () -> Unit = {},
    onLandmarkClick: () -> Unit,
    onLandmarkResetClick: () -> Unit = {},
    onSessionSelected: (String) -> Unit,
    onSpeedChanged: (Double) -> Unit,
    onPauseToggle: () -> Unit,
    onResetReplay: () -> Unit,
    onFaultToggle: (stall: Boolean, drop: Boolean, dup: Boolean, malformed: Boolean) -> Unit,
    onSimulatedManualMotionToggle: (Boolean) -> Unit = {},
    onSaveSettings: (SettingsState) -> Unit,
    onDrillPress: () -> Unit = {},
    onDrillRelease: () -> Unit = {},
    onLedToggle: () -> Unit = {},
    onHazardClick: (org.armadillo.mobile.core.model.HazardData) -> Unit = {},
    onResetMapView: () -> Unit = { gestureController.onResetView(emptyList()) },
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    Scaffold(
        bottomBar = {
            Surface(
                color = DarkSurface,
                border = BorderStroke(1.dp, DarkBorder)
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                ) {
                    TabItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        label = "CONSOLE",
                        tag = "tab_console"
                    )
                    TabItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        label = "REPLAY / TEST",
                        tag = "tab_replay"
                    )
                    TabItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        label = "SETTINGS",
                        tag = "tab_settings"
                    )
                }
            }
        },
        containerColor = DarkBackground,
        modifier = modifier.testTag("console_screen_root")
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            when (selectedTab) {
                0 -> {
                    if (isLandscape) {
                        LandscapeConsoleLayout(
                            uiState = uiState,
                            gestureController = gestureController,
                            onDirectionPress = onDirectionPress,
                            onDirectionRelease = onDirectionRelease,
                            onStopClick = onStopClick,
                            onEstopClick = onEstopClick,
                            onClearEstopClick = onClearEstopClick,
                            onLandmarkClick = onLandmarkClick,
                            onLandmarkResetClick = onLandmarkResetClick,
                            onDrillPress = onDrillPress,
                            onDrillRelease = onDrillRelease,
                            onLedToggle = onLedToggle,
                            onHazardClick = onHazardClick,
                            onResetMapView = onResetMapView
                        )
                    } else {
                        PortraitConsoleLayout(
                            uiState = uiState,
                            gestureController = gestureController,
                            onDirectionPress = onDirectionPress,
                            onDirectionRelease = onDirectionRelease,
                            onStopClick = onStopClick,
                            onEstopClick = onEstopClick,
                            onClearEstopClick = onClearEstopClick,
                            onLandmarkClick = onLandmarkClick,
                            onLandmarkResetClick = onLandmarkResetClick,
                            onDrillPress = onDrillPress,
                            onDrillRelease = onDrillRelease,
                            onLedToggle = onLedToggle,
                            onHazardClick = onHazardClick,
                            onResetMapView = onResetMapView
                        )
                    }
                }
                1 -> {
                    ReplayScreen(
                        replayState = uiState.replayMode,
                        onSessionSelected = onSessionSelected,
                        onSpeedChanged = onSpeedChanged,
                        onPauseToggle = onPauseToggle,
                        onResetReplay = onResetReplay,
                        onFaultToggle = onFaultToggle,
                        onSimulatedManualMotionToggle = onSimulatedManualMotionToggle
                    )
                }
                2 -> {
                    SettingsScreen(
                        settings = uiState.settings,
                        onSaveSettings = {
                            onSaveSettings(it)
                            selectedTab = 0
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PortraitConsoleLayout(
    uiState: ConsoleUiState,
    gestureController: MapGestureController,
    onDirectionPress: (DriveDirection) -> Unit,
    onDirectionRelease: (DriveDirection) -> Unit,
    onStopClick: () -> Unit,
    onEstopClick: () -> Unit,
    onClearEstopClick: () -> Unit,
    onLandmarkClick: () -> Unit,
    onLandmarkResetClick: () -> Unit,
    onDrillPress: () -> Unit,
    onDrillRelease: () -> Unit,
    onLedToggle: () -> Unit,
    onHazardClick: (org.armadillo.mobile.core.model.HazardData) -> Unit,
    onResetMapView: () -> Unit
) {
    val scrollState = rememberScrollState()
    val configuration = LocalConfiguration.current
    val screenHeight = configuration.screenHeightDp.dp
    val guaranteedMapHeight = maxOf(screenHeight * 0.40f, 280.dp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("portrait_console_layout")
    ) {
        // 1. Guaranteed height 2D Map at the top (~40% screen height, min 280dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(guaranteedMapHeight)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            MapCanvas(
                renderModel = uiState.mapRenderModel,
                gestureController = gestureController,
                onResetView = onResetMapView,
                modifier = Modifier.fillMaxSize()
            )
        }

        // 2. Scrollable Middle Area: Connection Banner, Alerts, Telemetry, Video, Hazards, Packet Stats
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            // Connection Banner & Alerts
            ConnectionBanner(
                connectionState = uiState.connectionState,
                fixAgeMs = uiState.fixAgeMs,
                transportName = uiState.transportName
            )

            if (uiState.alerts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                AlertsBar(alerts = uiState.alerts)
            }

            if (uiState.honestyBanners.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                HonestyBannerBar(banners = uiState.honestyBanners)
            }

            Spacer(modifier = Modifier.height(6.dp))

            RobotStatusPanel(status = uiState.robotStatus)

            Spacer(modifier = Modifier.height(6.dp))

            // Telemetry Cards
            TelemetryPanel(model = uiState.telemetry)

            Spacer(modifier = Modifier.height(8.dp))

            RobotStatusPanel(status = uiState.robotStatus)

            Spacer(modifier = Modifier.height(6.dp))

            // Live Camera Feed (MJPEG)
            CameraFeedPanel(videoSource = uiState.videoSource)

            Spacer(modifier = Modifier.height(6.dp))

            // Hazard List
            HazardListPanel(
                hazards = uiState.hazards,
                onHazardClick = onHazardClick
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Packet Stats
            PacketStatsPanel(stats = uiState.packetStats)

            Spacer(modifier = Modifier.height(8.dp))
        }

        // 3. Pinned Bottom Bar: ESTOP and Drive Pad + Landmark (Always Visible, Never Overlapping Map)
        Surface(
            color = DarkSurface,
            border = BorderStroke(1.dp, DarkBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pinned_bottom_controls")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                // ESTOP Button (Prominent)
                EstopButton(
                    isLatched = uiState.controls.estop.isLatched,
                    isNotDelivered = uiState.controls.estop.isNotDelivered,
                    onTriggerEstop = onEstopClick,
                    onClearConfirmed = onClearEstopClick,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Drive Pad
                    DrivePad(
                        onDirectionPress = onDirectionPress,
                        onDirectionRelease = onDirectionRelease,
                        onStopClick = onStopClick,
                        disabled = uiState.controls.estop.isLatched,
                        modifier = Modifier.weight(1.1f)
                    )

                    // Landmark + Auxiliary Controls
                    LandmarkAndAuxControls(
                        uiState = uiState,
                        onLandmarkClick = onLandmarkClick,
                        onLandmarkResetClick = onLandmarkResetClick,
                        onDrillPress = onDrillPress,
                        onDrillRelease = onDrillRelease,
                        onLedToggle = onLedToggle,
                        modifier = Modifier.weight(0.9f)
                    )
                }
            }
        }
    }
}

@Composable
private fun LandscapeConsoleLayout(
    uiState: ConsoleUiState,
    gestureController: MapGestureController,
    onDirectionPress: (DriveDirection) -> Unit,
    onDirectionRelease: (DriveDirection) -> Unit,
    onStopClick: () -> Unit,
    onEstopClick: () -> Unit,
    onClearEstopClick: () -> Unit,
    onLandmarkClick: () -> Unit,
    onLandmarkResetClick: () -> Unit,
    onDrillPress: () -> Unit,
    onDrillRelease: () -> Unit,
    onLedToggle: () -> Unit,
    onHazardClick: (org.armadillo.mobile.core.model.HazardData) -> Unit,
    onResetMapView: () -> Unit
) {
    val scrollState = rememberScrollState()

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(8.dp)
            .testTag("landscape_console_layout")
    ) {
        // Left Column: Banner, Alerts, Full-Height Map
        Column(
            modifier = Modifier
                .weight(1.2f)
                .fillMaxHeight()
        ) {
            ConnectionBanner(
                connectionState = uiState.connectionState,
                fixAgeMs = uiState.fixAgeMs,
                transportName = uiState.transportName
            )

            if (uiState.alerts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                AlertsBar(alerts = uiState.alerts)
            }

            if (uiState.honestyBanners.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                HonestyBannerBar(banners = uiState.honestyBanners)
            }

            Spacer(modifier = Modifier.height(4.dp))

            MapCanvas(
                renderModel = uiState.mapRenderModel,
                gestureController = gestureController,
                onResetView = onResetMapView,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        // Right Column: Big ESTOP at top, Controls, Telemetry, Stats
        Column(
            modifier = Modifier
                .weight(0.9f)
                .fillMaxHeight()
                .verticalScroll(scrollState)
        ) {
            // ESTOP Button
            EstopButton(
                isLatched = uiState.controls.estop.isLatched,
                isNotDelivered = uiState.controls.estop.isNotDelivered,
                onTriggerEstop = onEstopClick,
                onClearConfirmed = onClearEstopClick,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                DrivePad(
                    onDirectionPress = onDirectionPress,
                    onDirectionRelease = onDirectionRelease,
                    onStopClick = onStopClick,
                    disabled = uiState.controls.estop.isLatched,
                    modifier = Modifier.weight(1.1f)
                )

                LandmarkAndAuxControls(
                    uiState = uiState,
                    onLandmarkClick = onLandmarkClick,
                    onLandmarkResetClick = onLandmarkResetClick,
                    onDrillPress = onDrillPress,
                    onDrillRelease = onDrillRelease,
                    onLedToggle = onLedToggle,
                    modifier = Modifier.weight(0.9f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            TelemetryPanel(model = uiState.telemetry)

            Spacer(modifier = Modifier.height(8.dp))

            RobotStatusPanel(status = uiState.robotStatus)

            Spacer(modifier = Modifier.height(8.dp))

            // Live Camera Feed (MJPEG)
            CameraFeedPanel(videoSource = uiState.videoSource)

            Spacer(modifier = Modifier.height(8.dp))

            HazardListPanel(
                hazards = uiState.hazards,
                onHazardClick = onHazardClick
            )

            Spacer(modifier = Modifier.height(8.dp))

            PacketStatsPanel(stats = uiState.packetStats)
        }
    }
}

@Composable
private fun TabItem(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    tag: String
) {
    Surface(
        color = if (selected) AccentCyan.copy(alpha = 0.15f) else DarkSurface,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (selected) AccentCyan else DarkBorder),
        modifier = Modifier
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .testTag(tag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clickable { onClick() }
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = if (selected) AccentCyan else TextMuted,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            )
        }
    }
}

@Composable
private fun LandmarkAndAuxControls(
    uiState: ConsoleUiState,
    onLandmarkClick: () -> Unit,
    onLandmarkResetClick: () -> Unit,
    onDrillPress: () -> Unit,
    onDrillRelease: () -> Unit,
    onLedToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
    ) {
        LandmarkButton(
            isPending = uiState.controls.landmark.isPending,
            onClick = onLandmarkClick
        )
        LandmarkResetButton(onClick = onLandmarkResetClick)
        DrillButton(
            isRunning = uiState.controls.drillRunning,
            onPress = onDrillPress,
            onRelease = onDrillRelease,
            enabled = uiState.controls.isDrillEnabled,
            notFitted = uiState.controls.isDrillNotFittedOrSimulated
        )
        LedButton(
            isOn = uiState.controls.ledOn,
            onToggle = onLedToggle
        )
    }
}
