package org.armadillo.mobile.ui

import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.os.StrictMode
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
import kotlinx.coroutines.flow.MutableStateFlow
import org.armadillo.mobile.feature.seams.MjpegVideoSource
import org.armadillo.mobile.service.RobotConnectionService
import org.armadillo.mobile.ui.components.DriveDirection
import org.armadillo.mobile.ui.screens.ConsoleScreen
import org.armadillo.mobile.ui.theme.ArmadilloTheme

class MainActivity : ComponentActivity() {

    private val backgroundScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private lateinit var sessionRepository: SessionRepository
    private lateinit var connectionStateMachine: ConnectionStateMachine
    private lateinit var commandDispatcher: CommandDispatcher
    private lateinit var viewModel: ConsoleViewModel
    private lateinit var viewModelState: MutableStateFlow<ConsoleViewModel>
    private lateinit var networkBinder: NetworkBinder
    private lateinit var settingsPreferences: SettingsPreferences

    private var currentTransport: TransportClient? = null
    private var replayClient: ReplayTransportClient? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // StrictMode: detect main-thread disk IO, network IO, and heavy operations in debug builds
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectAll()
                    .penaltyLog()
                    .build()
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectAll()
                    .penaltyLog()
                    .build()
            )
        }

        // Keep screen on during robot inspection operations
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        networkBinder = NetworkBinder(this)
        settingsPreferences = SettingsPreferences(this)
        val initialSettings = settingsPreferences.loadSettings()

        // Initialize with bundled golden session off-main
        val jsonContent = loadAssetString("golden_sessions/straight_line.json")
        val initialReplay = ReplayTransportClient.fromGoldenSessionJson(
            jsonArrayString = jsonContent,
            speedMultiplier = 1.0,
            loop = false,
            scope = backgroundScope
        )
        replayClient = initialReplay
        currentTransport = initialReplay

        val parser = PacketParser()
        val gate = SequenceGate()
        sessionRepository = SessionRepository(
            transportClient = initialReplay,
            parser = parser,
            sequenceGate = gate,
            scope = backgroundScope
        )
        connectionStateMachine = ConnectionStateMachine(
            transportClient = initialReplay,
            sessionRepository = sessionRepository,
            scope = backgroundScope
        )

        val emitter = CommandEmitter(transportClient = initialReplay)
        commandDispatcher = CommandDispatcher(
            transportClient = initialReplay,
            emitter = emitter,
            motionStrategy = RepeatedKeepAlive(repeatIntervalMs = 100L),
            landmarkSource = ManualEntryLandmarkSource(),
            scope = backgroundScope
        )

        viewModel = ConsoleViewModel(
            sessionRepository = sessionRepository,
            connectionStateMachine = connectionStateMachine,
            commandDispatcher = commandDispatcher,
            scope = backgroundScope
        )
        viewModelState = MutableStateFlow(viewModel)

        backgroundScope.launch {
            initialReplay.connect()
        }

        setContent {
            ArmadilloTheme {
                val activeViewModel by viewModelState.collectAsState()
                val uiState by activeViewModel.uiState.collectAsState()
                val scope = rememberCoroutineScope()

                ConsoleScreen(
                    uiState = uiState,
                    gestureController = viewModel.mapGestureController,
                    onDirectionPress = { direction ->
                        if (uiState.controls.estop.isLatched) return@ConsoleScreen
                        scope.launch(Dispatchers.Default) {
                            val cmd = when (direction) {
                                DriveDirection.FORWARD -> CommandType.FORWARD
                                DriveDirection.REVERSE -> CommandType.REVERSE
                                DriveDirection.LEFT -> CommandType.LEFT
                                DriveDirection.RIGHT -> CommandType.RIGHT
                            }
                            if (replayClient?.isPaused == false) replayClient?.pause()
                            activeViewModel.onDrivePress(cmd)
                        }
                    },
                    onDirectionRelease = {
                        if (uiState.controls.estop.isLatched) return@ConsoleScreen
                        scope.launch(Dispatchers.Default) {
                            activeViewModel.onDriveRelease(CommandType.STOP)
                        }
                    },
                    onStopClick = {
                        if (uiState.controls.estop.isLatched) return@ConsoleScreen
                        scope.launch(Dispatchers.Default) {
                            activeViewModel.onDrivePress(CommandType.STOP)
                        }
                    },
                    onEstopClick = {
                        scope.launch(Dispatchers.Default) {
                            replayClient?.pause()
                            activeViewModel.triggerEstop()
                        }
                    },
                    onClearEstopClick = {
                        scope.launch(Dispatchers.Default) {
                            activeViewModel.clearEstop(confirmed = true)
                        }
                    },
                    onLandmarkClick = {
                        scope.launch(Dispatchers.Default) {
                            activeViewModel.sendLandmark()
                        }
                    },
                    onDrillPress = {
                        replayClient?.pause()
                        activeViewModel.onDrillPress()
                    },
                    onDrillRelease = { activeViewModel.onDrillRelease() },
                    onLedToggle = {
                        scope.launch(Dispatchers.Default) { activeViewModel.toggleLed() }
                    },
                    onSessionSelected = { sessionName ->
                        activeViewModel.updateReplayState { it.copy(selectedSessionName = sessionName) }
                        loadAndPlaySession(sessionName)
                    },
                    onSpeedChanged = { speed ->
                        replayClient?.speedMultiplier = speed
                        activeViewModel.updateReplayState { it.copy(speedMultiplier = speed) }
                    },
                    onPauseToggle = {
                        val client = replayClient
                        if (client != null) {
                            if (client.isPaused) {
                                client.resume()
                                activeViewModel.updateReplayState { it.copy(isPaused = false) }
                            } else {
                                client.pause()
                                activeViewModel.updateReplayState { it.copy(isPaused = true) }
                            }
                        }
                    },
                    onResetReplay = {
                        replayClient?.seekToStart()
                        activeViewModel.updateReplayState { it.copy(isPaused = false) }
                    },
                    onFaultToggle = { stall, drop, dup, malformed ->
                        replayClient?.faultConfig = FaultSimulationConfig(
                            dropIndices = if (drop) setOf(2, 5) else emptySet(),
                            duplicateIndices = if (dup) setOf(3) else emptySet(),
                            malformedInjections = if (malformed) mapOf(4 to "{\"malformed\": true") else emptyMap(),
                            stallAtIndex = if (stall) 2 else null
                        )
                        activeViewModel.updateReplayState {
                            it.copy(simulateStall = stall, dropPackets = drop, duplicatePackets = dup, injectMalformed = malformed)
                        }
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
        backgroundScope.launch {
            val jsonContent = loadAssetString("golden_sessions/$sessionName")
            replayClient?.disconnect()

            val newReplay = ReplayTransportClient.fromGoldenSessionJson(
                jsonArrayString = jsonContent,
                speedMultiplier = 1.0,
                loop = false,
                scope = backgroundScope
            )
            replayClient = newReplay
            currentTransport = newReplay

            sessionRepository = SessionRepository(
                transportClient = newReplay,
                scope = backgroundScope
            )
            connectionStateMachine = ConnectionStateMachine(
                transportClient = newReplay,
                sessionRepository = sessionRepository,
                scope = backgroundScope
            )
            commandDispatcher = CommandDispatcher(
                transportClient = newReplay,
                emitter = CommandEmitter(newReplay),
                scope = backgroundScope
            )
            viewModel = ConsoleViewModel(
                sessionRepository = sessionRepository,
                connectionStateMachine = connectionStateMachine,
                commandDispatcher = commandDispatcher,
                scope = backgroundScope
            )
            viewModel.updateReplayState { it.copy(selectedSessionName = sessionName) }
            withContext(Dispatchers.Main) { viewModelState.value = viewModel }

            newReplay.connect()
        }
    }

    private fun applySettings(settings: SettingsState) {
        settingsPreferences.saveSettings(settings)
        viewModel.updateSettings(settings)

        if (settings.transportMode == TransportMode.STREAM_TCP) {
            networkBinder.bindToWifiHotspot()
            RobotConnectionService.start(this, "Connected to ${settings.tcpHost}:${settings.tcpPort}")

            backgroundScope.launch {
                replayClient?.disconnect()
                replayClient = null

                val streamClient = StreamTransportClient(
                    host = settings.tcpHost,
                    port = settings.tcpPort,
                    scope = backgroundScope
                )
                currentTransport = streamClient

                val videoSource = MjpegVideoSource(
                    streamUri = settings.videoUrl,
                    scope = backgroundScope
                )
                videoSource.start()

                sessionRepository = SessionRepository(
                    transportClient = streamClient,
                    scope = backgroundScope
                )
                connectionStateMachine = ConnectionStateMachine(
                    transportClient = streamClient,
                    sessionRepository = sessionRepository,
                    staleTimeoutMs = settings.staleTimeoutMs,
                    scope = backgroundScope
                )
                commandDispatcher = CommandDispatcher(
                    transportClient = streamClient,
                    emitter = CommandEmitter(streamClient),
                    motionStrategy = when (settings.activeMotionStrategyName) {
                        "TimedPulse" -> TimedPulse(settings.repeatIntervalMs)
                        "LatchedUntilStop" -> LatchedUntilStop()
                        else -> RepeatedKeepAlive(settings.repeatIntervalMs)
                    },
                    scope = backgroundScope
                )
                viewModel = ConsoleViewModel(
                    sessionRepository = sessionRepository,
                    connectionStateMachine = connectionStateMachine,
                    commandDispatcher = commandDispatcher,
                    videoSource = videoSource,
                    scope = backgroundScope
                )
                viewModel.updateSettings(settings)
                withContext(Dispatchers.Main) { viewModelState.value = viewModel }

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
        backgroundScope.launch(Dispatchers.Default) {
            try {
                commandDispatcher.stop()
            } catch (_: Exception) {}
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        networkBinder.unbind()
        RobotConnectionService.stop(this)
        backgroundScope.launch {
            try {
                currentTransport?.disconnect()
            } catch (_: Exception) {}
        }
        backgroundScope.cancel()
    }
}
