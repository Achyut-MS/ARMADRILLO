package org.armadillo.mobile.feature.console

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.armadillo.mobile.core.connection.ConnectionStateMachine
import org.armadillo.mobile.core.connection.SystemAlert
import org.armadillo.mobile.core.control.CommandDispatcher
import org.armadillo.mobile.core.control.MotionState
import org.armadillo.mobile.core.control.PreSurveyedLandmarkSource
import org.armadillo.mobile.core.model.CommandPacket
import org.armadillo.mobile.core.model.CommandType
import org.armadillo.mobile.core.session.SessionRepository
import org.armadillo.mobile.core.transport.LinkEvent
import org.armadillo.mobile.core.transport.ReplayTransportClient
import org.armadillo.mobile.core.transport.TransportClient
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

    private class FakeTransport : TransportClient {
        override val inboundPackets = MutableSharedFlow<String>(extraBufferCapacity = 32)
        override val linkEvents = MutableStateFlow<LinkEvent>(LinkEvent.Connected)
        val sent = mutableListOf<CommandPacket>()

        override suspend fun connect() {
            linkEvents.value = LinkEvent.Connected
        }

        override suspend fun disconnect() {
            linkEvents.value = LinkEvent.Disconnected()
        }

        override suspend fun send(commandPacket: CommandPacket): Boolean {
            sent.add(commandPacket)
            return true
        }
    }

    @Test
    fun testOnLandmarkAppliedClearsPendingExplicitLandmark() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val client = FakeTransport()
        val repo = SessionRepository(client, scope = scope)
        val connMachine = ConnectionStateMachine(client, repo, enableTicker = false, scope = scope)
        val dispatcher = CommandDispatcher(
            client,
            landmarkSource = PreSurveyedLandmarkSource(listOf("LM-01")),
            scope = scope
        )
        val viewModel = ConsoleViewModel(repo, connMachine, dispatcher, scope = scope, enableStaleTicker = false)

        try {
            scope.advanceUntilIdle()
            client.inboundPackets.emit("""{"v":1,"type":"state","sequence":0,"timestamp_ms":100,"position":{"x_m":0.0,"y_m":0.0},"heading_deg":0.0,"distance_m":0.0}""")
            scope.advanceUntilIdle()

            viewModel.sendLandmark("LM-01")
            scope.advanceUntilIdle()
            assertTrue(viewModel.uiState.value.controls.landmark.isPending)

            client.inboundPackets.emit("""{"v":1,"type":"event","sequence":1,"timestamp_ms":200,"event":{"name":"landmark_applied","id":"LM-01","x_m":1.0,"y_m":0.0,"correction_m":0.1}}""")
            scope.advanceUntilIdle()

            assertFalse(viewModel.uiState.value.controls.landmark.isPending)
            assertTrue(dispatcher.pendingLandmarks.value.isEmpty())
        } finally {
            connMachine.stop()
            scope.cancel()
        }
    }

    @Test
    fun testLandmarkIgnoredTelemetrySurfacesAlert() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val client = FakeTransport()
        val repo = SessionRepository(client, scope = scope)
        val connMachine = ConnectionStateMachine(client, repo, enableTicker = false, scope = scope)
        val dispatcher = CommandDispatcher(client, scope = scope)
        val viewModel = ConsoleViewModel(repo, connMachine, dispatcher, scope = scope, enableStaleTicker = false)

        try {
            scope.advanceUntilIdle()
            client.inboundPackets.emit("""{"v":1,"type":"telemetry","sequence":0,"timestamp_ms":100,"telemetry":{"landmark_ignored":true,"landmark_ignored_reason":"no surveyed landmarks remaining","landmark_ignored_count":1}}""")
            scope.advanceUntilIdle()

            val alerts = viewModel.uiState.value.alerts.filterIsInstance<SystemAlert.LandmarkIgnored>()
            assertEquals(1, alerts.size)
            assertTrue(alerts.first().message.contains("no surveyed landmarks remaining"))
        } finally {
            connMachine.stop()
            scope.cancel()
        }
    }

    @Test
    fun testResetLandmarksAndAuxControlsRespectEstop() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val client = FakeTransport()
        val repo = SessionRepository(client, scope = scope)
        val connMachine = ConnectionStateMachine(client, repo, enableTicker = false, scope = scope)
        val dispatcher = CommandDispatcher(client, scope = scope)
        val viewModel = ConsoleViewModel(repo, connMachine, dispatcher, scope = scope, enableStaleTicker = false)

        try {
            viewModel.resetLandmarks()
            viewModel.toggleLed()
            viewModel.onDrillPress()
            scope.advanceTimeBy(10)

            val commands = client.sent.map { it.command }
            assertTrue(CommandType.LANDMARK_RESET in commands)
            assertTrue(CommandType.LED_ON in commands)
            assertTrue(CommandType.DRILL_ON in commands)
            assertTrue(viewModel.uiState.value.controls.ledOn)
            assertTrue(viewModel.uiState.value.controls.drillRunning)

            viewModel.triggerEstop()
            scope.advanceTimeBy(10)
            assertFalse(viewModel.uiState.value.controls.drillRunning)

            // Cannot start drill while ESTOP is latched
            val before = client.sent.size
            viewModel.onDrillPress()
            scope.advanceTimeBy(10)
            assertFalse(viewModel.uiState.value.controls.drillRunning)
            assertFalse(client.sent.drop(before).any { it.command == CommandType.DRILL_ON })

            viewModel.resetEstop()
            scope.advanceTimeBy(10)
        } finally {
            connMachine.stop()
            scope.cancel()
        }
    }

    @Test
    fun testMapMarkerDegradesOnStaleTickerAndConnectionChangeWithFakeClock() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        var fakeTimeMs = 10_000L
        val clock = { fakeTimeMs }
        val client = FakeTransport()
        val repo = SessionRepository(client, scope = scope)
        val connMachine = ConnectionStateMachine(
            client,
            repo,
            staleTimeoutMs = 1500L,
            enableTicker = true,
            clock = clock,
            scope = scope
        )
        val dispatcher = CommandDispatcher(client, scope = scope)
        val viewModel = ConsoleViewModel(
            sessionRepository = repo,
            connectionStateMachine = connMachine,
            commandDispatcher = dispatcher,
            scope = scope,
            clock = clock,
            staleTickerIntervalMs = 250L
        )

        try {
            scope.advanceTimeBy(50)
            client.inboundPackets.emit("""{"v":1,"type":"state","sequence":0,"timestamp_ms":10000,"position":{"x_m":1.0,"y_m":0.0},"heading_deg":0.0,"distance_m":1.0}""")
            scope.advanceTimeBy(50)

            val freshMarker = viewModel.uiState.value.map.robotMarker
            assertNotNull(freshMarker)
            assertFalse(freshMarker!!.isStale)

            // Advance fake clock past stale timeout without sending any new packets,
            // then advance coroutine virtual time by one 250ms ticker step.
            fakeTimeMs += 2000L
            scope.advanceTimeBy(260)

            val staleMarker = viewModel.uiState.value.map.robotMarker
            assertNotNull(staleMarker)
            assertTrue(staleMarker!!.isStale)
            assertTrue(staleMarker.staleLabel?.contains("POSITION STALE") == true)
        } finally {
            connMachine.stop()
            scope.cancel()
        }
    }

    @Test
    fun testSimulatedManualMotionAndLocalLandmarkGatedToReplayToggleOnly() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val packet = """{"v":1,"type":"state","sequence":0,"timestamp_ms":100,"position":{"x_m":0.0,"y_m":0.0},"heading_deg":0.0,"distance_m":0.0}"""
        val replayClient = ReplayTransportClient(
            packets = listOf(packet),
            scope = scope
        )
        val repo = SessionRepository(replayClient, scope = scope)
        val connMachine = ConnectionStateMachine(replayClient, repo, enableTicker = false, scope = scope)
        val dispatcher = CommandDispatcher(
            replayClient,
            landmarkSource = PreSurveyedLandmarkSource(listOf("LM-01")),
            scope = scope
        )
        val viewModel = ConsoleViewModel(repo, connMachine, dispatcher, scope = scope, enableStaleTicker = false)

        try {
            repo.connect()
            scope.advanceUntilIdle()
            assertEquals(1, repo.appState.value.pathPoints.size)
            assertFalse(viewModel.uiState.value.replayMode.simulatedManualMotionEnabled)

            // Off by default: drive & explicit landmark do not fabricate local state
            viewModel.onDrivePress(CommandType.FORWARD)
            scope.advanceTimeBy(10)
            viewModel.onDriveRelease(CommandType.FORWARD)
            viewModel.sendLandmark("LM-01")
            scope.advanceUntilIdle()
            assertEquals(1, repo.appState.value.pathPoints.size)
            assertTrue(repo.appState.value.landmarks.isEmpty())

            // Turn on explicit opt-in toggle on ReplayTransportClient
            viewModel.setSimulatedManualMotionEnabled(true)
            viewModel.onDrivePress(CommandType.FORWARD)
            scope.advanceTimeBy(10)
            viewModel.onDriveRelease(CommandType.FORWARD)
            viewModel.sendLandmark("LM-01")
            scope.advanceUntilIdle()
            assertEquals(2, repo.appState.value.pathPoints.size)
            assertEquals(1, repo.appState.value.landmarks.size)

            // Never allowed on StreamTransportClient even if toggle is enabled
            val streamClient = org.armadillo.mobile.core.transport.StreamTransportClient("127.0.0.1", 8080, scope = scope)
            repo.setTransport(streamClient)
            viewModel.onDrivePress(CommandType.FORWARD)
            scope.advanceTimeBy(10)
            viewModel.onDriveRelease(CommandType.FORWARD)
            viewModel.sendLandmark("LM-01")
            scope.advanceUntilIdle()
            assertEquals(2, repo.appState.value.pathPoints.size)
            assertEquals(1, repo.appState.value.landmarks.size)
        } finally {
            connMachine.stop()
            replayClient.disconnect()
            scope.cancel()
        }
    }

    @Test
    fun testClearEstopShowsRobotLatchMustBeClearedNotice() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val client = FakeTransport()
        val repo = SessionRepository(client, scope = scope)
        val connMachine = ConnectionStateMachine(client, repo, enableTicker = false, scope = scope)
        val dispatcher = CommandDispatcher(client, scope = scope)
        val viewModel = ConsoleViewModel(repo, connMachine, dispatcher, scope = scope, enableStaleTicker = false)

        try {
            viewModel.triggerEstop()
            scope.advanceTimeBy(10)
            assertTrue(viewModel.clearEstop(confirmed = true))
            scope.advanceTimeBy(10)

            val notice = viewModel.uiState.value.alerts.filterIsInstance<SystemAlert.EstopClearedLocally>()
            assertEquals(1, notice.size)
            assertTrue(notice.first().message.contains("robot latch must be cleared on the robot"))
        } finally {
            connMachine.stop()
            scope.cancel()
        }
    }

    @Test
    fun testTelemetryUpdatesHonestyBannersAndMapPositionStatusLabel() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val client = FakeTransport()
        val repo = SessionRepository(client, scope = scope)
        val connMachine = ConnectionStateMachine(client, repo, enableTicker = false, scope = scope)
        val dispatcher = CommandDispatcher(client, scope = scope)
        val viewModel = ConsoleViewModel(repo, connMachine, dispatcher, scope = scope, enableStaleTicker = false)

        try {
            scope.advanceTimeBy(10)
            client.inboundPackets.emit(
                """{"v":1,"type":"telemetry","sequence":0,"timestamp_ms":100,"telemetry":{"odometry_mode":"disabled","odometry_ok":0,"imu_simulated":true,"gas_simulated":true}}"""
            )
            scope.advanceTimeBy(10)

            assertEquals("NO POSITION FIX", viewModel.uiState.value.map.positionStatusLabel)
            assertTrue(viewModel.uiState.value.honestyBanners.any { it.contains("NO POSITION FIX") })
            assertTrue(viewModel.uiState.value.honestyBanners.any { it.contains("SIMULATED IMU") })
            assertTrue(viewModel.uiState.value.honestyBanners.any { it.contains("SIMULATED GAS") })
        } finally {
            connMachine.stop()
            scope.cancel()
        }
    }

    @Test
    fun testDrillDisabledWhenNotFittedOrSimulated() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val client = FakeTransport()
        val repo = SessionRepository(client, scope = scope)
        val connMachine = ConnectionStateMachine(client, repo, enableTicker = false, scope = scope)
        val dispatcher = CommandDispatcher(client, scope = scope)
        val viewModel = ConsoleViewModel(repo, connMachine, dispatcher, scope = scope, enableStaleTicker = false)

        try {
            scope.advanceTimeBy(10)
            client.inboundPackets.emit(
                """{"v":1,"type":"telemetry","sequence":0,"timestamp_ms":100,"telemetry":{"drill_fitted":0,"drill_simulated":true}}"""
            )
            scope.advanceTimeBy(10)

            assertFalse(viewModel.uiState.value.controls.drillFitted)
            assertTrue(viewModel.uiState.value.controls.drillSimulated)
            assertFalse(viewModel.uiState.value.controls.isDrillEnabled)
            assertTrue(viewModel.uiState.value.controls.isDrillNotFittedOrSimulated)

            val before = client.sent.size
            viewModel.onDrillPress()
            scope.advanceTimeBy(50)
            assertFalse(viewModel.uiState.value.controls.drillRunning)
            assertEquals(before, client.sent.size)
        } finally {
            connMachine.stop()
            scope.cancel()
        }
    }

    @Test
    fun testHazardTapCentersViewportResetFitsRealPathAndDefaultSessionMatches() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val client = FakeTransport()
        val repo = SessionRepository(client, scope = scope)
        val connMachine = ConnectionStateMachine(client, repo, enableTicker = false, scope = scope)
        val dispatcher = CommandDispatcher(client, scope = scope)
        val viewModel = ConsoleViewModel(repo, connMachine, dispatcher, scope = scope, enableStaleTicker = false)

        try {
            assertEquals("straight_line.json", viewModel.uiState.value.replayMode.selectedSessionName)
            viewModel.mapGestureController.updateCanvasSize(800f, 600f)

            scope.advanceTimeBy(10)
            client.inboundPackets.emit(
                """{"v":1,"type":"state","sequence":0,"timestamp_ms":100,"position":{"x_m":0.0,"y_m":0.0},"heading_deg":0.0,"distance_m":0.0}"""
            )
            client.inboundPackets.emit(
                """{"v":1,"type":"state","sequence":1,"timestamp_ms":200,"position":{"x_m":4.0,"y_m":2.0},"heading_deg":0.0,"distance_m":4.5}"""
            )
            client.inboundPackets.emit(
                """{"v":1,"type":"hazard","sequence":2,"timestamp_ms":300,"hazard":{"class":"methane","confidence":1.0,"x_m":3.5,"y_m":1.5}}"""
            )
            scope.advanceTimeBy(20)

            val hazard = viewModel.uiState.value.hazards.hazards.first()
            viewModel.centerOnHazard(hazard)
            assertEquals(3.5, viewModel.mapGestureController.viewport.centerWorldXm, 1e-6)
            assertEquals(1.5, viewModel.mapGestureController.viewport.centerWorldYm, 1e-6)
            assertFalse(viewModel.mapGestureController.viewport.isFollowingRobot)
            assertEquals(hazard, viewModel.uiState.value.hazards.selectedHazard)

            // Reset view fits the real path (midpoint of [0,4] x [0,2] = (2.0, 1.0))
            viewModel.resetMapView()
            assertEquals(2.0, viewModel.mapGestureController.viewport.centerWorldXm, 1e-6)
            assertEquals(1.0, viewModel.mapGestureController.viewport.centerWorldYm, 1e-6)
        } finally {
            connMachine.stop()
            scope.cancel()
        }
    }

    @Test
    fun testTelemetryAndStatePopulateMpuTelemetry() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val client = FakeTransport()
        val repo = SessionRepository(client, scope = scope)
        val connMachine = ConnectionStateMachine(client, repo, enableTicker = false, scope = scope)
        val dispatcher = CommandDispatcher(client, scope = scope)
        val viewModel = ConsoleViewModel(repo, connMachine, dispatcher, scope = scope, enableStaleTicker = false)

        try {
            scope.advanceTimeBy(10)
            client.inboundPackets.emit(
                """{"v":1,"type":"state","sequence":0,"timestamp_ms":100,"position":{"x_m":0.0,"y_m":0.0},"heading_deg":123.4,"distance_m":0.0}"""
            )
            client.inboundPackets.emit(
                """{"v":1,"type":"telemetry","sequence":1,"timestamp_ms":200,"telemetry":{"imu_ok":true,"imu_ax_g":0.1,"imu_ay_g":-0.2,"imu_az_g":0.98,"imu_gx_dps":1.1,"imu_gy_dps":-0.3,"imu_gz_dps":4.5,"imu_pitch_deg":-5.8,"imu_roll_deg":-11.5,"imu_yaw_deg":120.0,"imu_temp_c":36.2}}"""
            )
            scope.advanceTimeBy(20)

            val mpu = viewModel.uiState.value.mpuTelemetry
            assertEquals(true, mpu.imuOk)
            assertEquals(123.4, mpu.headingDeg!!, 1e-6)
            assertEquals(-5.8, mpu.pitchDeg!!, 1e-6)
            assertEquals(-11.5, mpu.rollDeg!!, 1e-6)
            assertEquals(0.98, mpu.accelZG!!, 1e-6)
            assertEquals(4.5, mpu.gyroZDps!!, 1e-6)
            assertEquals(36.2, mpu.tempC!!, 1e-6)
        } finally {
            connMachine.stop()
            scope.cancel()
        }
    }
}
