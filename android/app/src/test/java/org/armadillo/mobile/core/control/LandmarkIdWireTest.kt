package org.armadillo.mobile.core.control

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.armadillo.mobile.core.model.CommandType
import org.armadillo.mobile.core.transport.PacketLogger
import org.armadillo.mobile.core.transport.StreamTransportClient
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.net.InetAddress
import java.net.ServerSocket

/** Checks the command JSON as it actually leaves the app. */
class LandmarkIdWireTest {

    private val baseKeys = setOf("type", "v", "sequence", "timestamp_ms", "command")

    /** Runs [send] against a real stream transport and returns the [count] lines received. */
    private fun captureWire(count: Int, send: suspend (CommandDispatcher) -> Unit): List<JsonObject> = runBlocking {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5000
            val lines = async(Dispatchers.IO) {
                server.accept().use { socket ->
                    socket.soTimeout = 5000
                    val reader = socket.getInputStream().bufferedReader()
                    List(count) { Json.parseToJsonElement(reader.readLine()).jsonObject }
                }
            }
            val client = StreamTransportClient(host = "127.0.0.1", port = server.localPort)
            client.connect()
            send(CommandDispatcher(client, landmarkSource = PreSurveyedLandmarkSource(listOf("LM-01"))))
            withTimeout(5000) { lines.await() }.also { client.disconnect() }
        }
    }

    @Test
    fun testLandmarkSetCarriesLandmarkId() {
        val packet = captureWire(1) { it.sendLandmarkSet("LM-01") }.single()

        assertEquals(JsonPrimitive("command"), packet["type"])
        assertEquals(JsonPrimitive("LANDMARK_SET"), packet["command"])
        assertEquals(JsonPrimitive("LM-01"), packet["landmark_id"])
        assertEquals(baseKeys + "landmark_id", packet.keys)
    }

    @Test
    fun testLandmarkSetWithoutIdLetsTheRobotChoose() {
        var pending = emptySet<String>()
        val packet = captureWire(1) {
            it.sendLandmarkSet()
            pending = it.pendingLandmarks.value
        }.single()

        assertEquals(JsonPrimitive("command"), packet["type"])
        assertEquals(JsonPrimitive("LANDMARK_SET"), packet["command"])
        assertEquals(baseKeys, packet.keys)
        assertTrue(pending.isEmpty())
    }

    @Test
    fun testOtherCommandsOmitLandmarkId() {
        val others = CommandType.values().filter { it != CommandType.LANDMARK_SET }
        val packets = captureWire(others.size) { dispatcher ->
            others.forEach { dispatcher.emitter.emit(it) }
        }

        packets.forEach {
            assertEquals(JsonPrimitive("command"), it["type"], "Missing type discriminator in $it")
            assertEquals(baseKeys, it.keys, "Unexpected keys in $it")
        }
    }

    @Test
    fun testEmitterRejectsLandmarkIdOnOtherCommands() = runBlocking {
        val transport = CommandDispatcherTest.MockTransportClient()
        val emitter = CommandEmitter(transport)

        val result = runCatching { emitter.emit(CommandType.FORWARD, "LM-01") }

        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
        assertTrue(transport.sentPackets.isEmpty())
        assertEquals(0L, emitter.currentSequence)
    }

    @Test
    fun testOutboundLogMatchesWireFields() = runBlocking {
        val emitter = CommandEmitter(CommandDispatcherTest.MockTransportClient())
        val logger = PacketLogger()

        val raw = logger.logOutbound(emitter.emit(CommandType.STOP)).raw
        val obj = Json.parseToJsonElement(raw).jsonObject

        assertEquals(JsonPrimitive("command"), obj["type"], raw)
        assertFalse(raw.contains("landmark_id"), raw)
    }
}
