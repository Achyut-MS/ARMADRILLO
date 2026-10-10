package org.armadillo.mobile.feature.console

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.armadillo.mobile.core.connection.ConnectionState
import org.armadillo.mobile.core.connection.ConnectionStateMachine
import org.armadillo.mobile.core.control.*
import org.armadillo.mobile.core.math.ViewportState
import org.armadillo.mobile.core.model.CommandType
import org.armadillo.mobile.core.model.HazardData
import org.armadillo.mobile.core.session.SessionRepository
import org.armadillo.mobile.feature.controls.*
import org.armadillo.mobile.feature.map.MapGestureController
import org.armadillo.mobile.feature.map.MapRenderer
import org.armadillo.mobile.feature.seams.*
import org.armadillo.mobile.feature.telemetry.*

class ConsoleViewModel(
    val sessionRepository: SessionRepository,
    val connectionStateMachine: ConnectionStateMachine,
    val commandDispatcher: CommandDispatcher,
    val mapGestureController: MapGestureController = MapGestureController(),
    val videoSource: VideoSource = PlaceholderVideoSource(),
    val debrisAssist: DebrisAssist = PlaceholderDebrisAssist(),
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
) {
    private val _uiState = MutableStateFlow(ConsoleUiState(videoSource = videoSource, debrisAssist = debrisAssist))
    val uiState: StateFlow<ConsoleUiState> = _uiState.asStateFlow()

    init {
        // 1. Observe AppState from SessionRepository
        scope.launch {
            sessionRepository.appState.collect { appState ->
                val latestState = appState.latestState
                if (latestState != null) {
                    mapGestureController.onRobotMoved(latestState.position)
                }

                val connState = connectionStateMachine.connectionState.value
                val isStale = connState == ConnectionState.STALE
                val ageSec = connectionStateMachine.ageOfLastFixMs / 1000.0
                val staleTimeoutSec = connectionStateMachine.staleTimeoutMs / 1000.0

                val mapModel = MapRenderer.generateRenderModel(
                    appState = appState,
                    viewport = mapGestureController.viewport,
                    isStale = isStale,
                    positionAgeSec = ageSec,
                    staleTimeoutSec = staleTimeoutSec
                )

                val telemetryState = TelemetryPanelState.fromMap(
                    rawMap = appState.telemetry,
                    distanceM = latestState?.distance_m ?: 0.0,
                    isStale = isStale
                )

                val hazardsState = HazardListState(hazards = appState.hazards)
                val statsState = PacketStatsPanelState(stats = appState.stats)

                _uiState.update { current ->
                    current.copy(
                        map = mapModel,
                        telemetry = telemetryState,
                        hazards = hazardsState,
                        packetStats = statsState
                    )
                }
            }
        }

        // 2. Observe ConnectionStateMachine
        scope.launch {
            combine(
                connectionStateMachine.connectionState,
                connectionStateMachine.alerts
            ) { connState, alertsList ->
                Pair(connState, alertsList)
            }.conflate().collect { (connState, alertsList) ->
                val banner = ConnectionBannerState(
                    connectionState = connState,
                    ageOfLastFixMs = connectionStateMachine.ageOfLastFixMs,
                    isStale = connState == ConnectionState.STALE,
                    linkStatusText = connState.name
                )
                _uiState.update { current ->
                    current.copy(
                        connectionBanner = banner,
                        alerts = alertsList
                    )
                }
            }
        }

        // 3. Observe CommandDispatcher motion state & pending landmarks
        scope.launch {
            combine(
                commandDispatcher.motionState,
                commandDispatcher.pendingLandmarks,
                commandDispatcher.estopDeliveryStatus
            ) { mState, pLandmarks, deliveryStatus ->
                Triple(mState, pLandmarks, deliveryStatus)
            }.conflate().collect { (mState, pLandmarks, deliveryStatus) ->
                val activeCmd = if (mState is MotionState.Driving) mState.command else null
                val isControlLost = mState is MotionState.ControlLost
                val isEstopLatched = mState is MotionState.EstopLatched

                val controlsState = ControlsPanelState(
                    drivePad = DrivePadState(
                        activeCommand = activeCmd,
                        motionState = mState,
                        isControlLost = isControlLost
                    ),
                    estop = EstopButtonState(
                        isLatched = isEstopLatched,
                        isAlwaysVisible = true,
                        deliveryStatus = deliveryStatus,
                        isNotDelivered = deliveryStatus == EstopDeliveryStatus.NOT_DELIVERED
                    ),
                    landmark = LandmarkButtonState(
                        availableLandmarks = commandDispatcher.landmarkSource.getAvailableLandmarkIds(),
                        pendingLandmarks = pLandmarks,
                        isPending = pLandmarks.isNotEmpty()
                    )
                )

                _uiState.update { current ->
                    current.copy(controls = controlsState)
                }
            }
        }
    }

    // --- UI Interactions ---

    fun setLayoutMode(mode: ConsoleLayoutMode) {
        _uiState.update { it.copy(layoutMode = mode) }
    }

    fun setActiveTab(tab: ConsoleTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    suspend fun onDrivePress(command: CommandType) = withContext(Dispatchers.Default) {
        commandDispatcher.onDrivePress(command)
    }

    suspend fun onDriveRelease(command: CommandType) = withContext(Dispatchers.Default) {
        commandDispatcher.onDriveRelease(command)
    }

    suspend fun triggerEstop() = withContext(Dispatchers.Default) {
        commandDispatcher.sendEstop()
    }

    suspend fun clearEstop(confirmed: Boolean = true): Boolean = withContext(Dispatchers.Default) {
        commandDispatcher.clearEstopLatch(confirmed)
    }

    suspend fun resetEstop() = withContext(Dispatchers.Default) {
        commandDispatcher.resetEstop()
    }

    suspend fun sendLandmark(landmarkId: String) = withContext(Dispatchers.Default) {
        commandDispatcher.sendLandmarkSet(landmarkId)
    }

    fun centerOnHazard(hazard: HazardData) {
        val newViewport = mapGestureController.viewport.copy(
            centerWorldXm = hazard.x_m,
            centerWorldYm = hazard.y_m,
            isFollowingRobot = false
        )
        mapGestureController.onPan(0f, 0f) // updates internal viewport
        _uiState.update { current ->
            current.copy(
                hazards = current.hazards.copy(selectedHazard = hazard)
            )
        }
    }

    fun resetMapView() {
        val path = sessionRepository.appState.value.pathPoints
        mapGestureController.onResetView(path)
    }

    fun startNewSession() {
        sessionRepository.startNewSession()
        connectionStateMachine.onSessionReset()
    }

    fun updateVideoSource(newVideoSource: VideoSource) {
        _uiState.update { it.copy(videoSource = newVideoSource) }
    }

    fun updateSettings(newSettings: SettingsState) {
        connectionStateMachine.staleTimeoutMs = newSettings.staleTimeoutMs

        when (newSettings.activeMotionStrategyName) {
            "RepeatedKeepAlive" -> commandDispatcher.motionStrategy = RepeatedKeepAlive(newSettings.repeatIntervalMs)
            "TimedPulse" -> commandDispatcher.motionStrategy = TimedPulse(newSettings.repeatIntervalMs)
            "LatchedUntilStop" -> commandDispatcher.motionStrategy = LatchedUntilStop()
        }

        _uiState.update { it.copy(settings = newSettings) }
    }

    fun updateSettings(
        staleTimeoutMs: Long? = null,
        motionStrategyName: String? = null,
        repeatIntervalMs: Long? = null
    ) {
        _uiState.update { current ->
            val curSettings = current.settings
            val newStale = staleTimeoutMs ?: curSettings.staleTimeoutMs
            val newStrategyName = motionStrategyName ?: curSettings.activeMotionStrategyName
            val newRepeat = repeatIntervalMs ?: curSettings.repeatIntervalMs

            connectionStateMachine.staleTimeoutMs = newStale

            if (motionStrategyName != null) {
                when (newStrategyName) {
                    "RepeatedKeepAlive" -> commandDispatcher.motionStrategy = RepeatedKeepAlive(newRepeat)
                    "TimedPulse" -> commandDispatcher.motionStrategy = TimedPulse(newRepeat)
                    "LatchedUntilStop" -> commandDispatcher.motionStrategy = LatchedUntilStop()
                }
            }

            current.copy(
                settings = curSettings.copy(
                    staleTimeoutMs = newStale,
                    activeMotionStrategyName = newStrategyName,
                    repeatIntervalMs = newRepeat
                )
            )
        }
    }
}
