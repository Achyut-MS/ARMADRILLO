package org.armadillo.mobile.core.control

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.armadillo.mobile.core.model.CommandPacket
import org.armadillo.mobile.core.model.CommandType
import org.armadillo.mobile.core.transport.LinkEvent
import org.armadillo.mobile.core.transport.TransportClient

enum class EstopDeliveryStatus {
    IDLE,
    DELIVERING,
    NOT_DELIVERED
}

class CommandDispatcher(
    transportClient: TransportClient,
    var emitter: CommandEmitter = CommandEmitter(transportClient),
    var motionStrategy: MotionStrategy = RepeatedKeepAlive(),
    val ackStrategy: CommandAckStrategy = IntentOnlyAckStrategy(),
    val landmarkSource: LandmarkSource = PreSurveyedLandmarkSource(),
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
) {
    var transportClient: TransportClient = transportClient
        private set

    private val _motionState = MutableStateFlow<MotionState>(MotionState.Idle)
    val motionState: StateFlow<MotionState> = _motionState.asStateFlow()

    private val _estopDeliveryStatus = MutableStateFlow(EstopDeliveryStatus.IDLE)
    val estopDeliveryStatus: StateFlow<EstopDeliveryStatus> = _estopDeliveryStatus.asStateFlow()

    private val _pendingLandmarks = MutableStateFlow<Set<String>>(emptySet())
    val pendingLandmarks: StateFlow<Set<String>> = _pendingLandmarks.asStateFlow()

    private val _drillRunning = MutableStateFlow(false)
    val drillRunning: StateFlow<Boolean> = _drillRunning.asStateFlow()

    private val _ledOn = MutableStateFlow(false)
    val ledOn: StateFlow<Boolean> = _ledOn.asStateFlow()

    private val _motorsOn = MutableStateFlow<Set<Int>>(emptySet())
    val motorsOn: StateFlow<Set<Int>> = _motorsOn.asStateFlow()
    private val motorJobs = mutableMapOf<Int, Job>()

    private var drillJob: Job? = null
    private var estopBurstJob: Job? = null
    private var linkJob: Job? = null
    private var isLinkActive = false

    init {
        setTransport(transportClient)
    }

    fun setTransport(newClient: TransportClient) {
        transportClient = newClient
        emitter = CommandEmitter(newClient)
        stopDrill()
        stopMotors()
        _ledOn.value = false
        linkJob?.cancel()
        linkJob = scope.launch {
            newClient.linkEvents.collect { event ->
                handleLinkEvent(event)
            }
        }
    }

    private suspend fun handleLinkEvent(event: LinkEvent) {
        when (event) {
            is LinkEvent.Connected -> {
                isLinkActive = true
                if (_motionState.value is MotionState.EstopLatched) {
                    _estopDeliveryStatus.value = EstopDeliveryStatus.DELIVERING
                }
            }
            is LinkEvent.Disconnected, is LinkEvent.Error -> {
                isLinkActive = false
                stopDrill()
                stopMotors()
                _ledOn.value = false // the robot switches it off on a lost link
                if (_motionState.value is MotionState.Driving) {
                    motionStrategy.stop(emitter)
                    _motionState.value = MotionState.ControlLost
                }
                if (_motionState.value is MotionState.EstopLatched) {
                    _estopDeliveryStatus.value = EstopDeliveryStatus.NOT_DELIVERED
                }
            }
            else -> {}
        }
    }

    suspend fun onDrivePress(command: CommandType) {
        if (_motionState.value is MotionState.EstopLatched) return
        stopDrill()
        stopMotors()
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

    /**
     * Hold to run: DRILL_ON repeats until [stopDrill]. Not suspending, so a quick
     * press and release cannot be reordered and leave the drill running.
     */
    @Synchronized
    fun startDrill() {
        val motion = _motionState.value
        if (motion is MotionState.EstopLatched || motion is MotionState.Driving) return
        if (drillJob?.isActive == true) return
        _drillRunning.value = true
        drillJob = scope.launch {
            try {
                while (isActive) {
                    emitter.emit(CommandType.DRILL_ON)
                    delay(100L)
                }
            } finally {
                withContext(NonCancellable) {
                    // If this cannot be sent, the robot's drill watchdog stops it.
                    runCatching { emitter.emit(CommandType.DRILL_OFF) }
                }
            }
        }
    }

    @Synchronized
    fun stopDrill() {
        drillJob?.cancel()
        drillJob = null
        _drillRunning.value = false
    }

    /**
     * Bench test toggle for one motor (1 or 2). The ON command repeats while enabled, so
     * the robot's watchdog stops the motor if the app or the link goes away.
     */
    @Synchronized
    fun toggleMotor(motor: Int) {
        require(motor == 1 || motor == 2)
        if (motorJobs.containsKey(motor)) {
            stopMotor(motor)
            return
        }
        val motion = _motionState.value
        if (motion is MotionState.EstopLatched || motion is MotionState.Driving) return
        stopDrill()
        val on = if (motor == 1) CommandType.MOTOR1_ON else CommandType.MOTOR2_ON
        val off = if (motor == 1) CommandType.MOTOR1_OFF else CommandType.MOTOR2_OFF
        _motorsOn.value = _motorsOn.value + motor
        motorJobs[motor] = scope.launch {
            try {
                while (isActive) {
                    emitter.emit(on)
                    delay(100L)
                }
            } finally {
                withContext(NonCancellable) { runCatching { emitter.emit(off) } }
            }
        }
    }

    @Synchronized
    private fun stopMotor(motor: Int) {
        motorJobs.remove(motor)?.cancel()
        _motorsOn.value = _motorsOn.value - motor
    }

    @Synchronized
    fun stopMotors() {
        stopMotor(1)
        stopMotor(2)
    }

    suspend fun setLed(on: Boolean) {
        emitter.emit(if (on) CommandType.LED_ON else CommandType.LED_OFF)
        _ledOn.value = on
    }

    suspend fun stop() {
        stopDrill()
        stopMotors()
        if (_motionState.value is MotionState.EstopLatched) return
        motionStrategy.stop(emitter)
        _motionState.value = MotionState.Idle
    }

    suspend fun sendEstop(): CommandPacket {
        // 1. Immediately cancel any active motion and latch ESTOP
        stopDrill()
        stopMotors()
        motionStrategy.stop(emitter)
        _motionState.value = MotionState.EstopLatched

        // Update delivery status based on current link state
        if (!isLinkActive) {
            _estopDeliveryStatus.value = EstopDeliveryStatus.NOT_DELIVERED
        } else {
            _estopDeliveryStatus.value = EstopDeliveryStatus.DELIVERING
        }

        // 2. Emit ESTOP immediately (bypasses all normal queues)
        val immediatePacket = try {
            val result = emitter.emitWithResult(CommandType.ESTOP)
            if (result.delivered && isLinkActive) {
                _estopDeliveryStatus.value = EstopDeliveryStatus.DELIVERING
            } else {
                _estopDeliveryStatus.value = EstopDeliveryStatus.NOT_DELIVERED
            }
            result.packet
        } catch (_: Exception) {
            _estopDeliveryStatus.value = EstopDeliveryStatus.NOT_DELIVERED
            CommandPacket(v = 1, sequence = -1, timestamp_ms = System.currentTimeMillis(), command = CommandType.ESTOP)
        }

        // 3. Start high-frequency burst (20Hz / 50ms) per spec until explicitly cleared
        estopBurstJob?.cancel()
        estopBurstJob = scope.launch {
            while (isActive) {
                delay(50L)
                try {
                    val result = emitter.emitWithResult(CommandType.ESTOP)
                    if (result.delivered && isLinkActive) {
                        _estopDeliveryStatus.value = EstopDeliveryStatus.DELIVERING
                    } else {
                        _estopDeliveryStatus.value = EstopDeliveryStatus.NOT_DELIVERED
                    }
                } catch (_: Exception) {
                    _estopDeliveryStatus.value = EstopDeliveryStatus.NOT_DELIVERED
                }
            }
        }

        return immediatePacket
    }

    /**
     * Clears the ESTOP latch only after explicit operator confirmation.
     */
    suspend fun clearEstopLatch(confirmed: Boolean): Boolean {
        if (!confirmed) return false
        estopBurstJob?.cancelAndJoin()
        estopBurstJob = null
        _motionState.value = MotionState.Idle
        _estopDeliveryStatus.value = EstopDeliveryStatus.IDLE
        try {
            emitter.emit(CommandType.STOP)
        } catch (_: Exception) {}
        return true
    }

    suspend fun resetEstop() {
        clearEstopLatch(confirmed = true)
    }

    /** With no id the robot picks the next surveyed landmark, so nothing is pending here. */
    suspend fun sendLandmarkSet(landmarkId: String? = null): CommandPacket? {
        if (landmarkId == null) {
            return emitter.emit(CommandType.LANDMARK_SET)
        }
        if (!landmarkSource.validateLandmarkId(landmarkId)) {
            return null
        }
        _pendingLandmarks.value = _pendingLandmarks.value + landmarkId
        return emitter.emit(CommandType.LANDMARK_SET, landmarkId)
    }

    fun onLandmarkApplied(landmarkId: String) {
        _pendingLandmarks.value = _pendingLandmarks.value - landmarkId
    }

    suspend fun sendLandmarkReset(): CommandPacket = emitter.emit(CommandType.LANDMARK_RESET)

    fun close() {
        stopDrill()
        stopMotors()
        estopBurstJob?.cancel()
        estopBurstJob = null
        linkJob?.cancel()
        linkJob = null
    }

    fun resetSequence() {
        emitter.resetSequence()
    }
}
