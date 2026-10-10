package org.armadillo.mobile.core.control

import kotlinx.coroutines.*
import org.armadillo.mobile.core.model.CommandType

sealed interface MotionState {
    data object Idle : MotionState
    data class Driving(val command: CommandType) : MotionState
    data object ControlLost : MotionState
    data object EstopLatched : MotionState
}

interface MotionStrategy {
    val name: String
    suspend fun onPress(command: CommandType, emitter: CommandEmitter, scope: CoroutineScope)
    suspend fun onRelease(command: CommandType, emitter: CommandEmitter, scope: CoroutineScope)
    suspend fun stop(emitter: CommandEmitter)
}

/**
 * DEFAULT Strategy: Emits command immediately, then repeats it periodically while held.
 * Emits STOP on release.
 */
class RepeatedKeepAlive(
    var repeatIntervalMs: Long = 100L
) : MotionStrategy {
    override val name: String = "RepeatedKeepAlive"

    private var repeatJob: Job? = null

    override suspend fun onPress(command: CommandType, emitter: CommandEmitter, scope: CoroutineScope) {
        repeatJob?.cancelAndJoin()
        emitter.emit(command)

        repeatJob = scope.launch {
            while (isActive) {
                delay(repeatIntervalMs)
                emitter.emit(command)
            }
        }
    }

    override suspend fun onRelease(command: CommandType, emitter: CommandEmitter, scope: CoroutineScope) {
        repeatJob?.cancelAndJoin()
        repeatJob = null
        emitter.emit(CommandType.STOP)
    }

    override suspend fun stop(emitter: CommandEmitter) {
        repeatJob?.cancelAndJoin()
        repeatJob = null
        emitter.emit(CommandType.STOP)
    }
}

/**
 * TimedPulse Strategy: Emits command once, runs a timed pulse (e.g. 200ms), then automatically emits STOP.
 */
class TimedPulse(
    var pulseDurationMs: Long = 200L
) : MotionStrategy {
    override val name: String = "TimedPulse"

    private var pulseJob: Job? = null

    override suspend fun onPress(command: CommandType, emitter: CommandEmitter, scope: CoroutineScope) {
        pulseJob?.cancelAndJoin()
        emitter.emit(command)

        pulseJob = scope.launch {
            delay(pulseDurationMs)
            emitter.emit(CommandType.STOP)
        }
    }

    override suspend fun onRelease(command: CommandType, emitter: CommandEmitter, scope: CoroutineScope) {
        // Pulse automatically expires and sends STOP
    }

    override suspend fun stop(emitter: CommandEmitter) {
        pulseJob?.cancelAndJoin()
        pulseJob = null
        emitter.emit(CommandType.STOP)
    }
}

/**
 * LatchedUntilStop Strategy: Emits command once. Stays in motion until operator explicitly commands STOP or ESTOP.
 */
class LatchedUntilStop : MotionStrategy {
    override val name: String = "LatchedUntilStop"

    override suspend fun onPress(command: CommandType, emitter: CommandEmitter, scope: CoroutineScope) {
        emitter.emit(command)
    }

    override suspend fun onRelease(command: CommandType, emitter: CommandEmitter, scope: CoroutineScope) {
        // Latched: release does not stop motion
    }

    override suspend fun stop(emitter: CommandEmitter) {
        emitter.emit(CommandType.STOP)
    }
}
