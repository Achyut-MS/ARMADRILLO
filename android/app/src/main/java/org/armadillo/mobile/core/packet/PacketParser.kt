package org.armadillo.mobile.core.packet

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import org.armadillo.mobile.core.model.ContractPacket
import org.armadillo.mobile.core.model.StatePacket
import org.armadillo.mobile.core.model.EventPacket

sealed interface ParseResult {
    data class Success(val packet: ContractPacket) : ParseResult
    data class ProtocolMismatch(val foundVersion: Int?, val raw: String) : ParseResult
    data class MalformedJson(val error: String, val raw: String) : ParseResult
    data class InvalidData(val error: String, val packet: ContractPacket) : ParseResult
}

class PacketParser {
    val json = Json { 
        ignoreUnknownKeys = true 
        classDiscriminator = "type"
    }

    fun parse(raw: String): ParseResult {
        val element = try {
            json.parseToJsonElement(raw)
        } catch (e: Exception) {
            return ParseResult.MalformedJson(e.message ?: "Malformed JSON", raw)
        }
        val obj = element as? JsonObject ?: return ParseResult.MalformedJson("Root is not a JSON object", raw)
        
        val vPrimitive = obj["v"] as? JsonPrimitive
        if (vPrimitive == null) {
             return ParseResult.MalformedJson("Missing 'v' field", raw)
        }
        val v = vPrimitive.intOrNull
        if (v != 1) {
            return ParseResult.ProtocolMismatch(v, raw)
        }
        
        val packet = try {
            json.decodeFromJsonElement(ContractPacket.serializer(), obj)
        } catch (e: Exception) {
            return ParseResult.MalformedJson(e.message ?: "Schema decoding error", raw)
        }
        
        if (packet is StatePacket) {
            if (packet.heading_deg < 0.0 || packet.heading_deg >= 360.0) {
                return ParseResult.InvalidData("heading_deg out of range [0, 360)", packet)
            }
            if (packet.distance_m < 0.0) {
                return ParseResult.InvalidData("distance_m cannot be negative", packet)
            }
            if (packet.drift_since_anchor_m != null && packet.drift_since_anchor_m < 0.0) {
                return ParseResult.InvalidData("drift_since_anchor_m cannot be negative", packet)
            }
        }
        if (packet is EventPacket) {
            if (packet.event.name != "landmark_applied") {
                 return ParseResult.MalformedJson("Event name must be landmark_applied", raw)
            }
            if (packet.event.correction_m < 0.0) {
                 return ParseResult.InvalidData("correction_m cannot be negative", packet)
            }
        }
        
        return ParseResult.Success(packet)
    }

    fun parseGoldenSessionArray(raw: String): List<ParseResult> {
        val rootArray = try {
            json.parseToJsonElement(raw).jsonArray
        } catch (e: Exception) {
            return listOf(ParseResult.MalformedJson(e.message ?: "Not a JSON array", raw))
        }
        return rootArray.map { parse(it.toString()) }
    }
}
