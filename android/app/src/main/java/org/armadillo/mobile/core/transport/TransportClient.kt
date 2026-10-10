package org.armadillo.mobile.core.transport

import kotlinx.coroutines.flow.Flow
import org.armadillo.mobile.core.model.CommandPacket

sealed interface LinkEvent {
    data object Connecting : LinkEvent
    data object Connected : LinkEvent
    data class Disconnected(val reason: String? = null) : LinkEvent
    data class Error(val message: String, val cause: Throwable? = null) : LinkEvent
}

interface TransportClient {
    val inboundPackets: Flow<String>
    val linkEvents: Flow<LinkEvent>

    suspend fun connect()
    suspend fun disconnect()
    suspend fun send(commandPacket: CommandPacket): Boolean
}
