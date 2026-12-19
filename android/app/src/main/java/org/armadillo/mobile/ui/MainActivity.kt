package org.armadillo.mobile.ui

import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.os.StrictMode
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.armadillo.mobile.core.connection.ConnectionStateMachine
import org.armadillo.mobile.core.control.CommandDispatcher
import org.armadillo.mobile.core.control.CommandEmitter
import org.armadillo.mobile.core.control.LatchedUntilStop
import org.armadillo.mobile.core.control.ManualEntryLandmarkSource
import org.armadillo.mobile.core.control.MotionStrategy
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
import org.armadillo.mobile.feature.seams.PlaceholderVideoSource
import org.armadillo.mobile.feature.seams.VideoSource
import org.armadillo.mobile.service.RobotConnectionService
import org.armadillo.mobile.ui.components.DriveDirection
import org.armadillo.mobile.ui.screens.ConsoleScreen
import org.armadillo.mobile.ui.theme.ArmadilloTheme

private class ActiveSessionOwner(
    val transport: TransportClient,
    val replayClient: ReplayTransportClient?,
    val repository: SessionRepository,
    val stateMachine: ConnectionStateMachine,
    val dispatcher: CommandDispatcher,
    val videoSource: VideoSource,
    val viewModel: ConsoleViewModel,
    val sessionScope: CoroutineScope
) {
    suspend fun stop() {
        videoSource.stop()
        try {
            dispatcher.stop()
        } catch (_: Exception) {}
        dispatcher.close()
        stateMachine.stop()
        repository.stop()
        try {
            transport.disconnect()
        } catch (_: Exception) {}
        sessionScope.cancel()
    }
}

class MainActivity : ComponentActivity() {

    private val backgroundScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val ownerSwitchMutex = Mutex()

    private lateinit var viewModelState: MutableStateFlow<ConsoleViewModel>
    private lateinit var networkBinder: NetworkBinder
    private lateinit var settingsPreferences: SettingsPreferences
    private lateinit var currentSettings: SettingsState

    private var activeOwner: ActiveSessionOwner? = null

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
        currentSettings = settingsPreferences.loadSettings()

        val initialScope = CoroutineScope(backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext[Job]))
        val initialOwner = createSessionOwner(
            transport = ReplayTransportClient(emptyList(), scope = initialScope),
            replayClient = null,
            videoSource = PlaceholderVideoSource(scope = initialScope),
            settings = currentSettings,
            selectedSessionName = "straight_line.json",
            sessionScope = initialScope
        )
        activeOwner = initialOwner
        viewModelState = MutableStateFlow(initialOwner.viewModel)

        loadAndPlaySession("straight_line.json")

        setContent {
            ArmadilloTheme {
                val activeViewModel by viewModelState.collectAsState()
                val uiState by activeViewModel.uiState.collectAsState()
                val scope = rememberCoroutineScope()

                ConsoleScreen(
                    uiState = uiState,
                    gestureController = activeViewModel.mapGestureController,
                    onDirectionPress = { direction ->
                        if (uiState.controls.estop.isLatched) return@ConsoleScreen
                        scope.launch(Dispatchers.Default) {
                            val cmd = when (direction) {
                                DriveDirection.FORWARD -> CommandType.FORWARD
                                DriveDirection.REVERSE -> CommandType.REVERSE
                                DriveDirection.LEFT -> CommandType.LEFT
                                DriveDirection.RIGHT -> CommandType.RIGHT
                            }
                            val replay = activeOwner?.replayClient
                            if (replay?.isPaused == false) replay.pause()
                            activeViewModel.onDrivePress(cmd)
                        }
                    },
                    onDirectionRelease = { direction ->
                        if (uiState.controls.estop.isLatched) return@ConsoleScreen
                        scope.launch(Dispatchers.Default) {
                            val cmd = when (direction) {
                                DriveDirection.FORWARD -> CommandType.FORWARD
                                DriveDirection.REVERSE -> CommandType.REVERSE
                                DriveDirection.LEFT -> CommandType.LEFT
                                DriveDirection.RIGHT -> CommandType.RIGHT
                            }
                            activeViewModel.onDriveRelease(cmd)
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
                            activeOwner?.replayClient?.pause()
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
                    onLandmarkResetClick = {
                        scope.launch(Dispatchers.Default) {
                            activeViewModel.resetLandmarks()
                        }
                    },
                    onDrillPress = {
                        activeOwner?.replayClient?.pause()
                        activeViewModel.onDrillPress()
                    },
                    onDrillRelease = { activeViewModel.onDrillRelease() },
                    onMotorToggle = { motor -> activeViewModel.onMotorToggle(motor) },
                    onLedToggle = {
                        scope.launch(Dispatchers.Default) { activeViewModel.toggleLed() }
                    },
                    onSessionSelected = { sessionName ->
                        activeViewModel.updateReplayState { it.copy(selectedSessionName = sessionName) }
                        loadAndPlaySession(sessionName)
                    },
                    onSpeedChanged = { speed ->
                        activeOwner?.replayClient?.speedMultiplier = speed
                        activeViewModel.updateReplayState { it.copy(speedMultiplier = speed) }
                    },
                    onPauseToggle = {
                        val client = activeOwner?.replayClient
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
                        activeOwner?.replayClient?.seekToStart()
                        activeViewModel.updateReplayState { it.copy(isPaused = false) }
                    },
                    onFaultToggle = { stall, drop, dup, malformed ->
                        activeOwner?.replayClient?.faultConfig = FaultSimulationConfig(
                            dropIndices = if (drop) setOf(2, 5) else emptySet(),
                            duplicateIndices = if (dup) setOf(3) else emptySet(),
                            malformedInjections = if (malformed) mapOf(4 to "{\"malformed\": true") else emptyMap(),
                            stallAtIndex = if (stall) 2 else null
                        )
                        activeViewModel.updateReplayState {
                            it.copy(simulateStall = stall, dropPackets = drop, duplicatePackets = dup, injectMalformed = malformed)
                        }
                    },
                    onSimulatedManualMotionToggle = { enabled ->
                        activeViewModel.setSimulatedManualMotionEnabled(enabled)
                    },
                    onHazardClick = { hazard ->
                        activeViewModel.centerOnHazard(hazard)
                    },
                    onResetMapView = {
                        activeViewModel.resetMapView()
                    },
                    onSaveSettings = { newSettings ->
                        applySettings(newSettings)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }

    private fun createSessionOwner(
        transport: TransportClient,
        replayClient: ReplayTransportClient?,
        videoSource: VideoSource,
        settings: SettingsState,
        selectedSessionName: String,
        sessionScope: CoroutineScope
    ): ActiveSessionOwner {
        val repository = SessionRepository(
            transportClient = transport,
            parser = PacketParser(),
            sequenceGate = SequenceGate(),
            scope = sessionScope
        )
        val stateMachine = ConnectionStateMachine(
            transportClient = transport,
            sessionRepository = repository,
            staleTimeoutMs = settings.staleTimeoutMs,
            scope = sessionScope
        )
        val motionStrategy: MotionStrategy = when (settings.activeMotionStrategyName) {
            "TimedPulse" -> TimedPulse(settings.repeatIntervalMs)
            "LatchedUntilStop" -> LatchedUntilStop()
            else -> RepeatedKeepAlive(settings.repeatIntervalMs)
        }
        val dispatcher = CommandDispatcher(
            transportClient = transport,
            emitter = CommandEmitter(transportClient = transport),
            motionStrategy = motionStrategy,
            landmarkSource = ManualEntryLandmarkSource(),
            scope = sessionScope
        )
        val vm = ConsoleViewModel(
            sessionRepository = repository,
            connectionStateMachine = stateMachine,
            commandDispatcher = dispatcher,
            videoSource = videoSource,
            scope = sessionScope
        )
        vm.updateSettings(settings)
        vm.updateReplayState { it.copy(selectedSessionName = selectedSessionName) }
        return ActiveSessionOwner(
            transport = transport,
            replayClient = replayClient,
            repository = repository,
            stateMachine = stateMachine,
            dispatcher = dispatcher,
            videoSource = videoSource,
            viewModel = vm,
            sessionScope = sessionScope
        )
    }

    private fun loadAndPlaySession(sessionName: String) {
        backgroundScope.launch {
            ownerSwitchMutex.withLock {
                val jsonContent = withContext(Dispatchers.IO) {
                    loadAssetString("golden_sessions/$sessionName")
                }
                activeOwner?.stop()
                val sessionScope = CoroutineScope(backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext[Job]))
                val newReplay = ReplayTransportClient.fromGoldenSessionJson(
                    jsonArrayString = jsonContent,
                    speedMultiplier = 1.0,
                    loop = false,
                    scope = sessionScope
                )
                val newOwner = createSessionOwner(
                    transport = newReplay,
                    replayClient = newReplay,
                    videoSource = PlaceholderVideoSource(scope = sessionScope),
                    settings = currentSettings,
                    selectedSessionName = sessionName,
                    sessionScope = sessionScope
                )
                activeOwner = newOwner
                withContext(Dispatchers.Main) { viewModelState.value = newOwner.viewModel }
                newReplay.connect()
            }
        }
    }

    private fun applySettings(settings: SettingsState) {
        currentSettings = settings
        settingsPreferences.saveSettings(settings)

        if (settings.transportMode == TransportMode.STREAM_TCP) {
            val isLoopbackOrEmulator = settings.tcpHost in setOf("127.0.0.1", "localhost", "10.0.2.2")
            if (isLoopbackOrEmulator) {
                networkBinder.unbind()
            } else {
                networkBinder.bindToWifiHotspot()
            }
            RobotConnectionService.start(this, "Connected to ${settings.tcpHost}:${settings.tcpPort}")

            backgroundScope.launch {
                ownerSwitchMutex.withLock {
                    activeOwner?.stop()
                    val sessionScope = CoroutineScope(backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext[Job]))
                    val streamClient = StreamTransportClient(
                        host = settings.tcpHost,
                        port = settings.tcpPort,
                        scope = sessionScope
                    )
                    val videoSource = MjpegVideoSource(
                        streamUri = settings.videoUrl,
                        scope = sessionScope
                    )
                    videoSource.start()

                    val newOwner = createSessionOwner(
                        transport = streamClient,
                        replayClient = null,
                        videoSource = videoSource,
                        settings = settings,
                        selectedSessionName = "straight_line.json",
                        sessionScope = sessionScope
                    )
                    activeOwner = newOwner
                    withContext(Dispatchers.Main) { viewModelState.value = newOwner.viewModel }
                    streamClient.connect()
                }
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
                activeOwner?.dispatcher?.stop()
            } catch (_: Exception) {}
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        networkBinder.unbind()
        RobotConnectionService.stop(this)
        backgroundScope.launch {
            ownerSwitchMutex.withLock {
                activeOwner?.stop()
                activeOwner = null
            }
            backgroundScope.cancel()
        }
    }
}
