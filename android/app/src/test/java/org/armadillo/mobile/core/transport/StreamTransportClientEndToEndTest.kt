package org.armadillo.mobile.core.transport

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.armadillo.mobile.core.connection.ConnectionState
import org.armadillo.mobile.core.connection.ConnectionStateMachine
import org.armadillo.mobile.core.control.CommandDispatcher
import org.armadillo.mobile.core.math.ViewportState
import org.armadillo.mobile.core.model.CommandPacket
import org.armadillo.mobile.core.model.CommandType
import org.armadillo.mobile.core.model.PositionM
import org.armadillo.mobile.core.session.SessionRepository
import org.armadillo.mobile.feature.map.MapRenderer
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ServerSocket
import java.net.Socket
import kotlin.math.abs

class StreamTransportClientEndToEndTest {

    private fun loadGoldenSessionFile(name: String): String {
        val candidates = listOf(
            File("../../Mapping/golden_sessions/$name"),
            File("../Mapping/golden_sessions/$name"),
            File("Mapping/golden_sessions/$name"),
            File("../../../Mapping/golden_sessions/$name")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: throw IllegalArgumentException("Could not find golden session $name")
        return file.readText(Charsets.UTF_8)
    }

    private fun findAvailablePort(): Int {
        val server = ServerSocket(0)
        val port = server.localPort
        server.close()
        return port
    }

    @Test
    fun testAllFiveGoldenSessionsOverLoopbackStream() = runBlocking {
        val sessions = listOf(
            "straight_line.json" to PositionM(0.5, 0.0),
            "ninety_degree_turn.json" to PositionM(0.2, 0.204),
            "s_turn.json" to PositionM(0.315, -0.07),
            "stop_start.json" to PositionM(0.4, 0.0),
            "landmark_reset.json" to PositionM(0.2, 0.1)
        )

        for ((fileName, expectedFinalPos) in sessions) {
            val port = findAvailablePort()
            val serverSocket = ServerSocket(port)
            val jsonContent = loadGoldenSessionFile(fileName)
            val packetArray = Json.parseToJsonElement(jsonContent).jsonArray

            // Server publisher coroutine
            val serverJob = launch(Dispatchers.IO) {
                val clientSock = serverSocket.accept()
                val writer = BufferedWriter(OutputStreamWriter(clientSock.getOutputStream(), Charsets.UTF_8))
                for (elem in packetArray) {
                    writer.write(elem.toString() + "\n")
                    writer.flush()
                }
                delay(100)
                clientSock.close()
                serverSocket.close()
            }

            val client = StreamTransportClient(host = "127.0.0.1", port = port)
            val repo = SessionRepository(client)

            client.connect()

            // Wait for packets to stream through
            withTimeout(3000) {
                while (repo.appState.value.pathPoints.isEmpty()) {
                    delay(20)
                }
            }
            delay(150)

            val state = repo.appState.value
            assertNotNull(state.latestState, "Failed to receive state for $fileName")

            val viewport = ViewportState(scalePxPerM = 100f, canvasWidthPx = 1000f, canvasHeightPx = 800f)
            val model = MapRenderer.generateRenderModel(state, viewport)
            assertNotNull(model.robotMarker)

            val expectedScreen = viewport.worldToScreen(expectedFinalPos.x_m, expectedFinalPos.y_m)
            val actualScreen = model.robotMarker!!.screenPosition

            assertEquals(expectedScreen.x, actualScreen.x, 1.0f, "Rendered X mismatch for $fileName")
            assertEquals(expectedScreen.y, actualScreen.y, 1.0f, "Rendered Y mismatch for $fileName")

            client.disconnect()
            serverJob.join()
        }
    }

    @Test
    fun testCommandAndLandmarkRoundTripOverStream() = runBlocking {
        val port = findAvailablePort()
        val serverSocket = ServerSocket(port)
        val receivedCommands = mutableListOf<String>()

        val serverJob = launch(Dispatchers.IO) {
            val clientSock = serverSocket.accept()
            val reader = BufferedReader(InputStreamReader(clientSock.getInputStream(), Charsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(clientSock.getOutputStream(), Charsets.UTF_8))

            while (!clientSock.isClosed) {
                val line = reader.readLine() ?: break
                receivedCommands.add(line)

                if (line.contains("LANDMARK_SET")) {
                    // Send landmark_applied response event
                    val event = """{"v":1,"type":"event","sequence":100,"timestamp_ms":1000,"event":{"name":"landmark_applied","id":"LM-01","x_m":0.2,"y_m":0.1,"correction_m":0.005}}"""
                    writer.write(event + "\n")
                    writer.flush()
                }
            }
            clientSock.close()
            serverSocket.close()
        }

        val client = StreamTransportClient(host = "127.0.0.1", port = port)
        val repo = SessionRepository(client)
        val dispatcher = CommandDispatcher(client)

        client.connect()
        delay(100)

        // 1. Send FORWARD command
        dispatcher.onDrivePress(CommandType.FORWARD)
        delay(50)
        dispatcher.onDriveRelease(CommandType.FORWARD)
        delay(50)

        // 2. Send LANDMARK_SET
        val landmarkPacket = dispatcher.sendLandmarkSet("LM-01")
        assertNotNull(landmarkPacket)
        assertTrue(dispatcher.pendingLandmarks.value.contains("LM-01"))
        delay(100)

        // 3. Verify server received commands with v=1 and type="command"
        assertTrue(receivedCommands.isNotEmpty(), "Server should receive outbound commands")
        val parsedCommands = receivedCommands.map { Json.parseToJsonElement(it).jsonObject }
        parsedCommands.forEach { obj ->
            assertEquals(JsonPrimitive(1), obj["v"], "Expected v=1 in $obj")
            assertEquals(JsonPrimitive("command"), obj["type"], "Expected type=command in $obj")
        }
        assertTrue(parsedCommands.any { it["command"] == JsonPrimitive("FORWARD") }, "Server should receive FORWARD")
        assertTrue(parsedCommands.any { it["command"] == JsonPrimitive("STOP") }, "Server should receive STOP")
        assertTrue(parsedCommands.any { it["command"] == JsonPrimitive("LANDMARK_SET") }, "Server should receive LANDMARK_SET")

        // 4. Verify landmark_applied event arrived through repository
        val state = repo.appState.value
        assertEquals(1, state.landmarks.size)
        assertEquals("LM-01", state.landmarks[0].id)

        // Notify dispatcher that landmark arrived
        dispatcher.onLandmarkApplied("LM-01")
        assertFalse(dispatcher.pendingLandmarks.value.contains("LM-01"))

        client.disconnect()
        serverJob.cancelAndJoin()
    }

    @Test
    fun testStallOverStreamTriggersStaleState() = runBlocking {
        val port = findAvailablePort()
        val serverSocket = ServerSocket(port)

        val serverJob = launch(Dispatchers.IO) {
            val clientSock = serverSocket.accept()
            val writer = BufferedWriter(OutputStreamWriter(clientSock.getOutputStream(), Charsets.UTF_8))

            // Emit 1 state packet then stop (stall)
            val packet = """{"v":1,"type":"state","sequence":0,"timestamp_ms":1000,"position":{"x_m":0.0,"y_m":0.0},"heading_deg":0.0,"distance_m":0.0}"""
            writer.write(packet + "\n")
            writer.flush()

            delay(2000)
            clientSock.close()
            serverSocket.close()
        }

        var fakeTime = 1000L
        val client = StreamTransportClient(host = "127.0.0.1", port = port)
        val repo = SessionRepository(client)
        val connMachine = ConnectionStateMachine(
            transportClient = client,
            sessionRepository = repo,
            staleTimeoutMs = 500L,
            autoReconnectEnabled = false,
            enableTicker = false,
            clock = { fakeTime }
        )

        client.connect()
        delay(100)
        assertEquals(ConnectionState.CONNECTED, connMachine.connectionState.value)

        // Advance time past stale timeout without new packets
        fakeTime += 600L
        connMachine.checkStaleness()

        assertEquals(ConnectionState.STALE, connMachine.connectionState.value)
        assertTrue(connMachine.isStale)

        connMachine.stop()
        client.disconnect()
        serverJob.cancelAndJoin()
    }

    @Test
    fun testEstopDeliveredImmediatelyOverStream() = runBlocking {
        val port = findAvailablePort()
        val serverSocket = ServerSocket(port)
        val receivedList = mutableListOf<String>()

        val serverJob = launch(Dispatchers.IO) {
            val clientSock = serverSocket.accept()
            val reader = BufferedReader(InputStreamReader(clientSock.getInputStream(), Charsets.UTF_8))

            while (!clientSock.isClosed) {
                val line = reader.readLine() ?: break
                receivedList.add(line)
            }
            clientSock.close()
            serverSocket.close()
        }

        val client = StreamTransportClient(host = "127.0.0.1", port = port)
        val dispatcher = CommandDispatcher(client)

        client.connect()
        delay(100)

        // Trigger ESTOP
        val estopPkt = dispatcher.sendEstop()
        assertEquals(CommandType.ESTOP, estopPkt.command)
        delay(100)

        assertTrue(receivedList.any { it.contains("ESTOP") }, "ESTOP must be delivered immediately over socket")

        dispatcher.resetEstop()
        client.disconnect()
        serverJob.cancelAndJoin()
    }
}
