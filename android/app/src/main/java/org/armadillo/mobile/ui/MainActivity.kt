package org.armadillo.mobile.ui

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.armadillo.mobile.core.connection.ConnectionStateMachine
import org.armadillo.mobile.core.control.CommandDispatcher
import org.armadillo.mobile.core.control.CommandEmitter
import org.armadillo.mobile.core.control.LatchedUntilStop
import org.armadillo.mobile.core.control.ManualEntryLandmarkSource
import org.armadillo.mobile.core.control.RepeatedKeepAlive
import org.armadillo.mobile.core.control.TimedPulse
import org.armadillo.mobile.core.model.CommandType
import org.armadillo.mobile.core.network.NetworkBinder
import org.armadillo.mobile.core.packet.PacketParser
import org.armadillo.mobile.core.packet.SequenceGate
import org.armadillo.mobile.core.session.SessionRepository
import org.armadillo.mobile.core.session.SettingsPreferences
import org.armadillo.mobile.core.transport.FaultSimulationConfig
import org.armadillo.mobile.core.transport.ReplayTransportClient
import org.armadillo.mobile.core.transport.StreamTransportClient
import org.armadillo.mobile.core.transport.TransportClient
import org.armadillo.mobile.feature.console.ConsoleViewModel
import org.armadillo.mobile.feature.console.SettingsState
import org.armadillo.mobile.feature.console.TransportMode
import org.armadillo.mobile.feature.seams.MjpegVideoSource
import org.armadillo.mobile.service.RobotConnectionService
import org.armadillo.mobile.ui.components.DriveDirection
import org.armadillo.mobile.ui.screens.ConsoleScreen
import org.armadillo.mobile.ui.theme.ArmadilloTheme

class MainActivity : ComponentActivity() {

    private lateinit var sessionRepository: SessionRepository
    private lateinit var connectionStateMachine: ConnectionStateMachine
    private lateinit var commandDispatcher: CommandDispatcher
    private lateinit var viewModel: ConsoleViewModel
    private lateinit var networkBinder: NetworkBinder
    private lateinit var settingsPreferences: SettingsPreferences

    private var currentTransport: TransportClient? = null
    private var replayClient: ReplayTransportClient? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Keep screen on during robot inspection operations
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        networkBinder = NetworkBinder(this)
        settingsPreferences = SettingsPreferences(this)
        val initialSettings = settingsPreferences.loadSettings()

        // Initialize with bundled golden session
        val jsonContent = loadAssetString("golden_sessions/straight_line.json")
        val initialReplay = ReplayTransportClient.fromGoldenSessionJson(
            jsonArrayString = jsonContent,
            speedMultiplier = 1.0,
            loop = true,
            scope = lifecycleScope
        )
        replayClient = initialReplay
        currentTransport = initialReplay

        val parser = PacketParser()
        val gate = SequenceGate()
        sessionRepository = SessionRepository(
            transportClient = initialReplay,
            parser = parser,
            sequenceGate = gate,
            scope = lifecycleScope
        )
        connectionStateMachine = ConnectionStateMachine(
            transportClient = initialReplay,
            sessionRepository = sessionRepository,
            scope = lifecycleScope
        )

        val emitter = CommandEmitter(transportClient = initialReplay)
        commandDispatcher = CommandDispatcher(
            transportClient = initialReplay,
            emitter = emitter,
            motionStrategy = RepeatedKeepAlive(repeatIntervalMs = 100L),
            landmarkSource = ManualEntryLandmarkSource(),
            scope = lifecycleScope
        )

        viewModel = ConsoleViewModel(
            sessionRepository = sessionRepository,
            connectionStateMachine = connectionStateMachine,
            commandDispatcher = commandDispatcher,
            scope = lifecycleScope
        )

        lifecycleScope.launch {
            initialReplay.connect()
        }

        setContent {
            ArmadilloTheme {
                val uiState by viewModel.uiState.collectAsState()
                val scope = rememberCoroutineScope()

                ConsoleScreen(
                    uiState = uiState,
                    gestureController = viewModel.mapGestureController,
                    onDirectionPress = { direction ->
                        scope.launch {
                            val cmd = when (direction) {
                                DriveDirection.FORWARD -> CommandType.FORWARD
                                DriveDirection.REVERSE -> CommandType.REVERSE
                                DriveDirection.LEFT -> CommandType.LEFT
                                DriveDirection.RIGHT -> CommandType.RIGHT
                            }
                            viewModel.onDrivePress(cmd)
                        }
                    },
                    onDirectionRelease = {
                        scope.launch {
                            viewModel.onDriveRelease(CommandType.STOP)
                        }
                    },
                    onStopClick = {
                        scope.launch {
                            viewModel.onDrivePress(CommandType.STOP)
                        }
                    },
                    onEstopClick = {
                        scope.launch {
                            viewModel.triggerEstop()
                        }
                    },
                    onClearEstopClick = {
                        scope.launch {
                            viewModel.clearEstop(confirmed = true)
                        }
                    },
                    onLandmarkClick = {
                        scope.launch {
                            viewModel.sendLandmark("LM_${System.currentTimeMillis() % 1000}")
                        }
                    },
                    onSessionSelected = { sessionName ->
                        loadAndPlaySession(sessionName)
                    },
                    onSpeedChanged = { speed ->
                        replayClient?.speedMultiplier = speed
                    },
                    onPauseToggle = {
                        val client = replayClient
                        if (client != null) {
                            if (client.isPaused) {
                                client.resume()
                            } else {
                                client.pause()
                            }
                        }
                    },
                    onResetReplay = {
                        replayClient?.seekToStart()
                    },
                    onFaultToggle = { stall, drop, dup, malformed ->
                        replayClient?.faultConfig = FaultSimulationConfig(
                            dropIndices = if (drop) setOf(2, 5) else emptySet(),
                            duplicateIndices = if (dup) setOf(3) else emptySet(),
                            malformedInjections = if (malformed) mapOf(4 to "{\"malformed\": true") else emptyMap(),
                            stallAtIndex = if (stall) 2 else null
                        )
                    },
                    onSaveSettings = { newSettings ->
                        applySettings(newSettings)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }

    private fun loadAndPlaySession(sessionName: String) {
        val jsonContent = loadAssetString("golden_sessions/$sessionName")
        lifecycleScope.launch {
            replayClient?.disconnect()

            val newReplay = ReplayTransportClient.fromGoldenSessionJson(
                jsonArrayString = jsonContent,
                speedMultiplier = 1.0,
                loop = true,
                scope = lifecycleScope
            )
            replayClient = newReplay
            currentTransport = newReplay

            sessionRepository = SessionRepository(
                transportClient = newReplay,
                scope = lifecycleScope
            )
            connectionStateMachine = ConnectionStateMachine(
                transportClient = newReplay,
                sessionRepository = sessionRepository,
                scope = lifecycleScope
            )
            commandDispatcher = CommandDispatcher(
                transportClient = newReplay,
                emitter = CommandEmitter(newReplay),
                scope = lifecycleScope
            )
            viewModel = ConsoleViewModel(
                sessionRepository = sessionRepository,
                connectionStateMachine = connectionStateMachine,
                commandDispatcher = commandDispatcher,
                scope = lifecycleScope
            )

            newReplay.connect()
        }
    }

    private fun applySettings(settings: SettingsState) {
        settingsPreferences.saveSettings(settings)
        viewModel.updateSettings(settings)

        if (settings.transportMode == TransportMode.STREAM_TCP) {
            networkBinder.bindToWifiHotspot()
            RobotConnectionService.start(this, "Connected to ${settings.tcpHost}:${settings.tcpPort}")

            lifecycleScope.launch {
                replayClient?.disconnect()
                replayClient = null

                val streamClient = StreamTransportClient(
                    host = settings.tcpHost,
                    port = settings.tcpPort,
                    scope = lifecycleScope
                )
                currentTransport = streamClient

                val videoSource = MjpegVideoSource(
                    streamUri = settings.videoUrl,
                    scope = lifecycleScope
                )
                videoSource.start()

                sessionRepository = SessionRepository(
                    transportClient = streamClient,
                    scope = lifecycleScope
                )
                connectionStateMachine = ConnectionStateMachine(
                    transportClient = streamClient,
                    sessionRepository = sessionRepository,
                    staleTimeoutMs = settings.staleTimeoutMs,
                    scope = lifecycleScope
                )
                commandDispatcher = CommandDispatcher(
                    transportClient = streamClient,
                    emitter = CommandEmitter(streamClient),
                    motionStrategy = when (settings.activeMotionStrategyName) {
                        "TimedPulse" -> TimedPulse(settings.repeatIntervalMs)
                        "LatchedUntilStop" -> LatchedUntilStop()
                        else -> RepeatedKeepAlive(settings.repeatIntervalMs)
                    },
                    scope = lifecycleScope
                )
                viewModel = ConsoleViewModel(
                    sessionRepository = sessionRepository,
                    connectionStateMachine = connectionStateMachine,
                    commandDispatcher = commandDispatcher,
                    videoSource = videoSource,
                    scope = lifecycleScope
                )
                viewModel.updateSettings(settings)

                streamClient.connect()
            }
        } else {
            networkBinder.unbind()
            RobotConnectionService.stop(this)
            loadAndPlaySession("straight_line.json")
        }
    }

    private fun loadAssetString(path: String): String {
        return try {
            assets.open(path).bufferedReader().use { it.readText() }
        } catch (_: Exception) {
            "[]"
        }
    }

    override fun onStop() {
        super.onStop()
        // Fail-safe: halt crawler immediately when application is backgrounded or screen locked
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                commandDispatcher.onDrivePress(CommandType.STOP)
            } catch (_: Exception) {}
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        networkBinder.unbind()
        RobotConnectionService.stop(this)
        lifecycleScope.launch {
            currentTransport?.disconnect()
        }
    }
}
