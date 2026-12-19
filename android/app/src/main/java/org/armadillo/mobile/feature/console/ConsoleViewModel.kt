package org.armadillo.mobile.feature.console

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import org.armadillo.mobile.core.connection.ConnectionState
import org.armadillo.mobile.core.connection.ConnectionStateMachine
import org.armadillo.mobile.core.connection.SystemAlert
import org.armadillo.mobile.core.control.*
import org.armadillo.mobile.core.math.ViewportState
import org.armadillo.mobile.core.model.CommandType
import org.armadillo.mobile.core.model.LandmarkAppliedEvent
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
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob()),
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val staleTickerIntervalMs: Long = 250L,
    private val enableStaleTicker: Boolean = true
) {
    private val _uiState = MutableStateFlow(ConsoleUiState(videoSource = videoSource, debrisAssist = debrisAssist))
    val uiState: StateFlow<ConsoleUiState> = _uiState.asStateFlow()

    private val _operatorAlerts = MutableStateFlow<List<SystemAlert>>(emptyList())
    private var lastLandmarkIgnoredCount = 0L

    init {
        val staleTickFlow: Flow<Long> = if (enableStaleTicker) {
            flow {
                emit(clock())
                while (currentCoroutineContext().isActive) {
                    delay(staleTickerIntervalMs)
                    emit(clock())
                }
            }
        } else {
            flowOf(clock())
        }

        // 1. Observe AppState, Viewport, ConnectionState, and 250ms staleness ticker
        scope.launch {
            combine(
                sessionRepository.appState,
                mapGestureController.viewportFlow,
                connectionStateMachine.connectionState,
                staleTickFlow
            ) { appState, viewport, connState, _ ->
                // Clear explicit-id pending landmarks once applied event arrives from robot
                appState.landmarks.forEach { commandDispatcher.onLandmarkApplied(it.id) }

                // Surface ignored-landmark alerts when robot telemetry reports an increment
                val ignoredCount = (appState.telemetry["landmark_ignored_count"] as? JsonPrimitive)?.longOrNull ?: 0L
                if (ignoredCount > lastLandmarkIgnoredCount) {
                    lastLandmarkIgnoredCount = ignoredCount
                    val reason = (appState.telemetry["landmark_ignored_reason"] as? JsonPrimitive)?.contentOrNull
                        ?: "Landmark press ignored by robot"
                    val alert = SystemAlert.LandmarkIgnored(
                        reason = reason,
                        timestampMs = clock()
                    )
                    _operatorAlerts.update { current -> (listOf(alert) + current).take(5) }
                }

                val latestState = appState.latestState
                val robotStatus = RobotStatusState.fromTelemetry(appState.telemetry)

                val isStale = connState == ConnectionState.STALE
                val ageSec = connectionStateMachine.ageOfLastFixMs / 1000.0
                val staleTimeoutSec = connectionStateMachine.staleTimeoutMs / 1000.0

                val mapModel = MapRenderer.generateRenderModel(
                    appState = appState,
                    viewport = viewport,
                    isStale = isStale,
                    positionAgeSec = ageSec,
                    staleTimeoutSec = staleTimeoutSec,
                    positionStatusLabel = robotStatus.mapPositionLabel
                )

                val telemetryState = TelemetryPanelState.fromMap(
                    rawMap = appState.telemetry,
                    distanceM = latestState?.distance_m ?: 0.0,
                    isStale = isStale
                )
                val mpuTelemetryState = MpuTelemetryState.fromTelemetry(
                    rawMap = appState.telemetry,
                    stateHeadingDeg = latestState?.heading_deg,
                    isStale = isStale
                )

                val hazardsState = HazardListState(hazards = appState.hazards)
                val statsState = PacketStatsPanelState(stats = appState.stats)

                if (robotStatus.drillFitted == false || robotStatus.drillSimulated == true) {
                    commandDispatcher.stopDrill()
                }
                if (robotStatus.estopLatched == true) {
                    commandDispatcher.stopMotors()
                }
                RenderSnapshot(mapModel, telemetryState, mpuTelemetryState, robotStatus, hazardsState, statsState)
            }.conflate().collect { snapshot ->
                _uiState.update { current ->
                    current.copy(
                        map = snapshot.map,
                        telemetry = snapshot.telemetry,
                        mpuTelemetry = snapshot.mpuTelemetry,
                        robotStatus = snapshot.robotStatus,
                        controls = current.controls.copy(
                            drillFitted = snapshot.robotStatus.drillFitted ?: true,
                            drillSimulated = snapshot.robotStatus.drillSimulated ?: false
                        ),
                        hazards = snapshot.hazards,
                        packetStats = snapshot.packetStats
                    )
                }
            }
        }

        // Keep robot position tracking updated on MapGestureController
        scope.launch {
            sessionRepository.appState
                .mapNotNull { it.latestState?.position }
                .distinctUntilChanged()
                .collect { pos ->
                    mapGestureController.onRobotMoved(pos)
                }
        }

        // 2. Observe ConnectionStateMachine & operator alerts
        scope.launch {
            combine(
                connectionStateMachine.connectionState,
                connectionStateMachine.alerts,
                _operatorAlerts
            ) { connState, alertsList, operatorAlerts ->
                Triple(connState, alertsList, operatorAlerts)
            }.conflate().collect { (connState, alertsList, operatorAlerts) ->
                val banner = ConnectionBannerState(
                    connectionState = connState,
                    ageOfLastFixMs = connectionStateMachine.ageOfLastFixMs,
                    isStale = connState == ConnectionState.STALE,
                    linkStatusText = connState.name
                )
                _uiState.update { current ->
                    current.copy(
                        connectionBanner = banner,
                        alerts = (operatorAlerts + alertsList).sortedByDescending { it.timestampMs }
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
                val activeCmd = if (mState is MotionState.Driving) mState.command else null
                val isControlLost = mState is MotionState.ControlLost
                val isEstopLatched = mState is MotionState.EstopLatched

                ControlsPanelState(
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
            }.conflate().collect { controlsState ->
                _uiState.update { current ->
                    current.copy(
                        controls = controlsState.copy(
                            drillRunning = current.controls.drillRunning,
                            ledOn = current.controls.ledOn,
                            drillFitted = current.controls.drillFitted,
                            drillSimulated = current.controls.drillSimulated,
                            motorsOn = current.controls.motorsOn
                        )
                    )
                }
            }
        }

        scope.launch {
            commandDispatcher.motorsOn.collect { motors ->
                _uiState.update { it.copy(controls = it.controls.copy(motorsOn = motors)) }
            }
        }

        // 4. Drill and LED switches
        scope.launch {
            combine(commandDispatcher.drillRunning, commandDispatcher.ledOn, ::Pair).collect { (drill, led) ->
                _uiState.update { it.copy(controls = it.controls.copy(drillRunning = drill, ledOn = led)) }
            }
        }
    }

    // --- UI Interactions ---

    fun onDrillPress() {
        if (!_uiState.value.controls.isDrillEnabled) return
        commandDispatcher.startDrill()
    }

    fun onDrillRelease() = commandDispatcher.stopDrill()

    fun onMotorToggle(motor: Int) {
        if (_uiState.value.robotStatus.estopLatched == true) return
        commandDispatcher.toggleMotor(motor)
    }

    suspend fun toggleLed() = withContext(Dispatchers.Default) {
        // A send failure leaves the switch unchanged.
        runCatching { commandDispatcher.setLed(!commandDispatcher.ledOn.value) }
    }


    fun setLayoutMode(mode: ConsoleLayoutMode) {
        _uiState.update { it.copy(layoutMode = mode) }
    }

    fun setActiveTab(tab: ConsoleTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    suspend fun onDrivePress(command: CommandType) = withContext(Dispatchers.Default) {
        if (commandDispatcher.motionState.value is MotionState.EstopLatched) return@withContext
        commandDispatcher.onDrivePress(command)
        if (command != CommandType.STOP && command != CommandType.ESTOP &&
            sessionRepository.transportClient is org.armadillo.mobile.core.transport.ReplayTransportClient &&
            _uiState.value.replayMode.simulatedManualMotionEnabled
        ) {
            sessionRepository.applyManualMotion(command)
        }
    }

    suspend fun onDriveRelease(command: CommandType) = withContext(Dispatchers.Default) {
        if (commandDispatcher.motionState.value is MotionState.EstopLatched) return@withContext
        commandDispatcher.onDriveRelease(command)
    }

    suspend fun triggerEstop() = withContext(Dispatchers.Default) {
        commandDispatcher.sendEstop()
    }

    suspend fun clearEstop(confirmed: Boolean = true): Boolean = withContext(Dispatchers.Default) {
        val cleared = commandDispatcher.clearEstopLatch(confirmed)
        if (cleared) {
            val alert = SystemAlert.EstopClearedLocally(timestampMs = clock())
            _operatorAlerts.update { current ->
                (listOf(alert) + current.filterNot { it is SystemAlert.EstopClearedLocally }).take(5)
            }
        }
        cleared
    }

    suspend fun resetEstop() = withContext(Dispatchers.Default) {
        clearEstop(confirmed = true)
    }

    suspend fun sendLandmark(landmarkId: String? = null) = withContext(Dispatchers.Default) {
        if (landmarkId == null) {
            // The marker comes from the robot's landmark_applied event.
            commandDispatcher.sendLandmarkSet()
            return@withContext
        }
        val latest = sessionRepository.appState.value.latestState ?: return@withContext
        commandDispatcher.sendLandmarkSet(landmarkId) ?: return@withContext
        if (sessionRepository.transportClient is org.armadillo.mobile.core.transport.ReplayTransportClient &&
            _uiState.value.replayMode.simulatedManualMotionEnabled
        ) {
            sessionRepository.addLocalLandmark(
                LandmarkAppliedEvent(
                    name = "Operator landmark",
                    id = landmarkId,
                    x_m = latest.position.x_m,
                    y_m = latest.position.y_m,
                    correction_m = latest.drift_since_anchor_m ?: 0.0
                )
            )
        }
    }

    suspend fun resetLandmarks() = withContext(Dispatchers.Default) {
        commandDispatcher.sendLandmarkReset()
    }

    fun updateReplayState(transform: (ReplayModeState) -> ReplayModeState) {
        _uiState.update { current -> current.copy(replayMode = transform(current.replayMode)) }
    }

    fun setSimulatedManualMotionEnabled(enabled: Boolean) {
        updateReplayState { it.copy(simulatedManualMotionEnabled = enabled) }
    }

    fun centerOnHazard(hazard: HazardData) {
        mapGestureController.centerOn(hazard.x_m, hazard.y_m)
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
        _operatorAlerts.value = emptyList()
        lastLandmarkIgnoredCount = 0L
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

private data class RenderSnapshot(
    val map: org.armadillo.mobile.feature.map.MapRenderModel,
    val telemetry: TelemetryPanelState,
    val mpuTelemetry: MpuTelemetryState,
    val robotStatus: RobotStatusState,
    val hazards: HazardListState,
    val packetStats: PacketStatsPanelState
)
