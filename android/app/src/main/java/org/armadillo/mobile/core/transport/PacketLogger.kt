package org.armadillo.mobile.core.transport

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.armadillo.mobile.core.model.CommandPacket
import org.armadillo.mobile.core.model.ContractPacket
import java.io.Writer

@Serializable
data class LogEntry(
    val dir: String, // "rx" or "tx"
    val t_app_ms: Long,
    val raw: String,
    val status: String? = null, // "accepted", "rejected"
    val reason: String? = null
)

class PacketLogger(
    private val writer: Writer? = null,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val _entries = mutableListOf<LogEntry>()
    val entries: List<LogEntry> get() = _entries.toList()

    private val json = Json { 
        ignoreUnknownKeys = true 
        encodeDefaults = true
        classDiscriminator = "type"
    }

    fun logInbound(raw: String, accepted: Boolean, reason: String? = null): LogEntry {
        val entry = LogEntry(
            dir = "rx",
            t_app_ms = clock(),
            raw = raw,
            status = if (accepted) "accepted" else "rejected",
            reason = reason
        )
        record(entry)
        return entry
    }

    fun logOutbound(commandPacket: CommandPacket, raw: String? = null): LogEntry {
        val packetJson = raw ?: json.encodeToString(ContractPacket.serializer(), commandPacket)
        val entry = LogEntry(
            dir = "tx",
            t_app_ms = clock(),
            raw = packetJson
        )
        record(entry)
        return entry
    }

    fun logOutboundRaw(raw: String): LogEntry {
        val entry = LogEntry(
            dir = "tx",
            t_app_ms = clock(),
            raw = raw
        )
        record(entry)
        return entry
    }

    private fun record(entry: LogEntry) {
        _entries.add(entry)
        writer?.let {
            it.write(json.encodeToString(entry) + "\n")
            it.flush()
        }
    }

    fun dumpJsonLines(): String {
        return _entries.joinToString("\n") { json.encodeToString(it) }
    }
}
