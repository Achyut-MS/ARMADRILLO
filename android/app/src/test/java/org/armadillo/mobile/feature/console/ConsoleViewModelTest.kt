package org.armadillo.mobile.feature.console

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.armadillo.mobile.core.connection.ConnectionStateMachine
import org.armadillo.mobile.core.control.CommandDispatcher
import org.armadillo.mobile.core.control.MotionState
import org.armadillo.mobile.core.model.CommandType
import org.armadillo.mobile.core.session.SessionRepository
import org.armadillo.mobile.core.transport.ReplayTransportClient
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConsoleViewModelTest {

    @Test
    fun testEstopIsPresentOnEveryScreenState() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val client = ReplayTransportClient(emptyList(), scope = scope)
        val repo = SessionRepository(client, scope = scope)
        val connMachine = ConnectionStateMachine(client, repo, enableTicker = false, scope = scope)
        val dispatcher = CommandDispatcher(client, scope = scope)

        val viewModel = ConsoleViewModel(
            sessionRepository = repo,
            connectionStateMachine = connMachine,
            commandDispatcher = dispatcher,
            scope = scope
        )

        try {
            // 1. Default state: Operator Run / Landscape
            assertTrue(viewModel.uiState.value.isEstopVisible)
            assertTrue(viewModel.uiState.value.controls.estop.isAlwaysVisible)

            // 2. Portrait Stacked mode
            viewModel.setLayoutMode(ConsoleLayoutMode.PORTRAIT_STACKED)
            assertEquals(ConsoleLayoutMode.PORTRAIT_STACKED, viewModel.uiState.value.layoutMode)
            assertTrue(viewModel.uiState.value.isEstopVisible)

            // 3. Replay Test Tab
            viewModel.setActiveTab(ConsoleTab.REPLAY_TEST)
            assertEquals(ConsoleTab.REPLAY_TEST, viewModel.uiState.value.activeTab)
            assertTrue(viewModel.uiState.value.isEstopVisible)

            // 4. Settings Tab
            viewModel.setActiveTab(ConsoleTab.SETTINGS)
            assertEquals(ConsoleTab.SETTINGS, viewModel.uiState.value.activeTab)
            assertTrue(viewModel.uiState.value.isEstopVisible)

            // 5. While driving
            viewModel.onDrivePress(CommandType.FORWARD)
            scope.advanceTimeBy(10)
            assertTrue(viewModel.uiState.value.isEstopVisible)
            viewModel.onDriveRelease(CommandType.FORWARD)
            scope.advanceTimeBy(10)

            // 6. When ESTOP is latched
            viewModel.triggerEstop()
            scope.advanceTimeBy(10)
            assertTrue(viewModel.uiState.value.isEstopVisible)
            assertTrue(viewModel.uiState.value.controls.estop.isLatched)
            assertEquals(MotionState.EstopLatched, viewModel.uiState.value.controls.drivePad.motionState)

            // 7. Reset ESTOP to cancel burst job
            viewModel.resetEstop()
            scope.advanceTimeBy(10)
            assertFalse(viewModel.uiState.value.controls.estop.isLatched)
        } finally {
            connMachine.stop()
            client.disconnect()
            scope.cancel()
        }
    }

    @Test
    fun testUnknownHazardAndGenericTelemetryKeysRender() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val packets = listOf(
            """{"v":1,"type":"state","sequence":0,"timestamp_ms":100,"position":{"x_m":0.0,"y_m":0.0},"heading_deg":0.0,"distance_m":12.5}""",
            """{"v":1,"type":"hazard","sequence":1,"timestamp_ms":200,"hazard":{"class":"mutant_armadillo_burrow","confidence":0.99,"x_m":2.0,"y_m":3.0,"simulated":true}}""",
            """{"v":1,"type":"telemetry","sequence":2,"timestamp_ms":300,"telemetry":{"battery_v":12.6,"custom_pressure_psi":45.2,"firmware_build":"v1.4.2-rc"}}"""
        )

        val client = ReplayTransportClient(packets, speedMultiplier = 0.0, scope = scope)
        val repo = SessionRepository(client, scope = scope)
        val connMachine = ConnectionStateMachine(client, repo, enableTicker = false, scope = scope)
        val dispatcher = CommandDispatcher(client, scope = scope)

        val viewModel = ConsoleViewModel(
            sessionRepository = repo,
            connectionStateMachine = connMachine,
            commandDispatcher = dispatcher,
            scope = scope
        )

        try {
            client.connect()
            scope.advanceTimeBy(100)

            val state = viewModel.uiState.value

            // 1. Distance from state rendered
            assertEquals(12.5, state.telemetry.distanceTravelledM, 1e-3)

            // 2. Generic telemetry keys with units rendered without loss
            assertEquals(3, state.telemetry.items.size)
            val batteryItem = state.telemetry.items.first { it.key == "battery_v" }
            assertEquals("12.6 V", batteryItem.formattedValue)

            val pressureItem = state.telemetry.items.first { it.key == "custom_pressure_psi" }
            assertTrue(pressureItem.formattedValue.contains("45.2"))

            val buildItem = state.telemetry.items.first { it.key == "firmware_build" }
            assertEquals("v1.4.2-rc", buildItem.formattedValue)

            // 3. Unknown hazard rendered with explicit style & SIMULATED flag
            assertEquals(1, state.hazards.hazards.size)
            val hazard = state.hazards.hazards[0]
            assertEquals("mutant_armadillo_burrow", hazard.hazardClass)
            assertEquals(true, hazard.simulated)

            val hazardMarker = state.map.hazardMarkers.first()
            assertFalse(hazardMarker.isKnownClass)
            assertTrue(hazardMarker.isSimulated)
            assertTrue(hazardMarker.labelText.contains("[SIMULATED] UNKNOWN: mutant_armadillo_burrow (99%)"))

            // 4. Seams placeholders
            assertNotNull(state.videoSource)
            assertTrue(state.videoSource.statusLabel.contains("PLACEHOLDER") || state.videoSource.statusLabel.contains("NO VIDEO"))
            assertNotNull(state.debrisAssist)
            assertFalse(state.debrisAssist.isActuateEnabled)
        } finally {
            connMachine.stop()
            client.disconnect()
            scope.cancel()
        }
    }

    @Test
    fun testSettingsUpdateAndMotionStrategySwitch() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val client = ReplayTransportClient(emptyList(), scope = scope)
        val repo = SessionRepository(client, scope = scope)
        val connMachine = ConnectionStateMachine(client, repo, enableTicker = false, scope = scope)
        val dispatcher = CommandDispatcher(client, scope = scope)

        val viewModel = ConsoleViewModel(
            sessionRepository = repo,
            connectionStateMachine = connMachine,
            commandDispatcher = dispatcher,
            scope = scope
        )

        try {
            assertEquals("RepeatedKeepAlive", viewModel.uiState.value.settings.activeMotionStrategyName)
            assertEquals(1500L, viewModel.uiState.value.settings.staleTimeoutMs)

            // Update settings to TimedPulse with 3000ms stale timeout
            viewModel.updateSettings(
                staleTimeoutMs = 3000L,
                motionStrategyName = "TimedPulse",
                repeatIntervalMs = 250L
            )

            assertEquals("TimedPulse", viewModel.uiState.value.settings.activeMotionStrategyName)
            assertEquals(3000L, viewModel.uiState.value.settings.staleTimeoutMs)
            assertEquals("TimedPulse", dispatcher.motionStrategy.name)
            assertEquals(3000L, connMachine.staleTimeoutMs)
        } finally {
            connMachine.stop()
            client.disconnect()
            scope.cancel()
        }
    }

    @Test
    fun testSettingsStateWithHostPortAndVideoUrl() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val client = ReplayTransportClient(emptyList(), scope = scope)
        val repo = SessionRepository(client, scope = scope)
        val connMachine = ConnectionStateMachine(client, repo, enableTicker = false, scope = scope)
        val dispatcher = CommandDispatcher(client, scope = scope)

        val viewModel = ConsoleViewModel(
            sessionRepository = repo,
            connectionStateMachine = connMachine,
            commandDispatcher = dispatcher,
            scope = scope
        )

        try {
            val customSettings = SettingsState(
                tcpHost = "192.168.4.1",
                tcpPort = 9000,
                videoUrl = "http://192.168.4.1:8081/stream",
                staleTimeoutMs = 2500L,
                transportMode = TransportMode.STREAM_TCP,
                transportTypeName = "StreamTransportClient"
            )

            viewModel.updateSettings(customSettings)

            val state = viewModel.uiState.value.settings
            assertEquals("192.168.4.1", state.tcpHost)
            assertEquals(9000, state.tcpPort)
            assertEquals("http://192.168.4.1:8081/stream", state.videoUrl)
            assertEquals(2500L, state.staleTimeoutMs)
            assertEquals(TransportMode.STREAM_TCP, state.transportMode)
            assertEquals("StreamTransportClient", state.transportTypeName)
        } finally {
            connMachine.stop()
            client.disconnect()
            scope.cancel()
        }
    }
}
