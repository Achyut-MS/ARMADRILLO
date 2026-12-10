package org.armadillo.mobile.core.control

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.armadillo.mobile.core.model.CommandPacket
import org.armadillo.mobile.core.model.CommandType
import org.armadillo.mobile.core.transport.TransportClient

data class CommandEmitResult(
    val packet: CommandPacket,
    val delivered: Boolean
)

class CommandEmitter(
    private val transportClient: TransportClient,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private var nextSequence = 0L
    private val mutex = Mutex()

    val currentSequence: Long get() = nextSequence

    suspend fun emitWithResult(commandType: CommandType, landmarkId: String? = null): CommandEmitResult {
        require(landmarkId == null || commandType == CommandType.LANDMARK_SET) {
            "landmark_id is only allowed on LANDMARK_SET"
        }
        val seq = mutex.withLock {
            val s = nextSequence
            nextSequence++
            s
        }
        val packet = CommandPacket(
            v = 1,
            sequence = seq,
            timestamp_ms = clock(),
            command = commandType,
            landmark_id = landmarkId
        )
        val delivered = transportClient.send(packet)
        return CommandEmitResult(packet = packet, delivered = delivered)
    }

    suspend fun emit(commandType: CommandType, landmarkId: String? = null): CommandPacket =
        emitWithResult(commandType, landmarkId).packet

    fun resetSequence() {
        nextSequence = 0L
    }
}
