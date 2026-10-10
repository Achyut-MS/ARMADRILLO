package org.armadillo.mobile.core.control

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.armadillo.mobile.core.model.CommandPacket
import org.armadillo.mobile.core.model.CommandType
import org.armadillo.mobile.core.transport.LinkEvent
import org.armadillo.mobile.core.transport.TransportClient

class CommandDispatcher(
    val transportClient: TransportClient,
    val emitter: CommandEmitter = CommandEmitter(transportClient),
    var motionStrategy: MotionStrategy = RepeatedKeepAlive(),
    val ackStrategy: CommandAckStrategy = IntentOnlyAckStrategy(),
    val landmarkSource: LandmarkSource = PreSurveyedLandmarkSource(),
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
) {
    private val _motionState = MutableStateFlow<MotionState>(MotionState.Idle)
    val motionState: StateFlow<MotionState> = _motionState.asStateFlow()

    private val _pendingLandmarks = MutableStateFlow<Set<String>>(emptySet())
    val pendingLandmarks: StateFlow<Set<String>> = _pendingLandmarks.asStateFlow()

    private var estopBurstJob: Job? = null

    init {
        scope.launch {
            transportClient.linkEvents.collect { event ->
                handleLinkEvent(event)
            }
        }
    }

    private suspend fun handleLinkEvent(event: LinkEvent) {
        if (event is LinkEvent.Disconnected || event is LinkEvent.Error) {
            if (_motionState.value is MotionState.Driving) {
                motionStrategy.stop(emitter)
                _motionState.value = MotionState.ControlLost
            }
        }
    }

    suspend fun onDrivePress(command: CommandType) {
        if (_motionState.value is MotionState.EstopLatched) return
        _motionState.value = MotionState.Driving(command)
        motionStrategy.onPress(command, emitter, scope)
    }

    suspend fun onDriveRelease(command: CommandType) {
        if (_motionState.value is MotionState.EstopLatched) return
        motionStrategy.onRelease(command, emitter, scope)
        if (_motionState.value is MotionState.Driving) {
            _motionState.value = MotionState.Idle
        }
    }

    suspend fun stop() {
        if (_motionState.value is MotionState.EstopLatched) return
        motionStrategy.stop(emitter)
        _motionState.value = MotionState.Idle
    }

    suspend fun sendEstop(): CommandPacket {
        // 1. Immediately cancel any motion and latch ESTOP
        motionStrategy.stop(emitter)
        _motionState.value = MotionState.EstopLatched

        // 2. Emit ESTOP immediately (bypasses all queues)
        val immediatePacket = emitter.emit(CommandType.ESTOP)

        // 3. Start high frequency burst (20Hz / 50ms) per spec until reset
        estopBurstJob?.cancel()
        estopBurstJob = scope.launch {
            while (isActive) {
                delay(50L)
                emitter.emit(CommandType.ESTOP)
            }
        }

        return immediatePacket
    }

    suspend fun resetEstop() {
        estopBurstJob?.cancelAndJoin()
        estopBurstJob = null
        _motionState.value = MotionState.Idle
        emitter.emit(CommandType.STOP)
    }

    suspend fun sendLandmarkSet(landmarkId: String): CommandPacket? {
        if (!landmarkSource.validateLandmarkId(landmarkId)) {
            return null
        }
        _pendingLandmarks.value = _pendingLandmarks.value + landmarkId
        return emitter.emit(CommandType.LANDMARK_SET)
    }

    fun onLandmarkApplied(landmarkId: String) {
        _pendingLandmarks.value = _pendingLandmarks.value - landmarkId
    }

    suspend fun sendDebrisActuate(): CommandPacket {
        return emitter.emit(CommandType.DEBRIS_ACTUATE)
    }

    fun resetSequence() {
        emitter.resetSequence()
    }
}
