package org.armadillo.mobile.core.control

import org.armadillo.mobile.core.model.CommandPacket

sealed interface CommandAckStatus {
    data object IntentOnly : CommandAckStatus {
        const val DISCLAIMER = "Commands are unconfirmed intent (TBD-8: no hardware ACK)"
    }
    data class Acknowledged(val sequence: Long, val timestampMs: Long) : CommandAckStatus
    data class Timeout(val sequence: Long) : CommandAckStatus
}

interface CommandAckStrategy {
    val ackStatusDisclaimer: String
    fun onCommandSent(packet: CommandPacket): CommandAckStatus
    fun onAckReceived(sequence: Long): CommandAckStatus?
}

class IntentOnlyAckStrategy : CommandAckStrategy {
    override val ackStatusDisclaimer: String = CommandAckStatus.IntentOnly.DISCLAIMER

    override fun onCommandSent(packet: CommandPacket): CommandAckStatus {
        return CommandAckStatus.IntentOnly
    }

    override fun onAckReceived(sequence: Long): CommandAckStatus? = null
}
