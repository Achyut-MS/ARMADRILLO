package org.armadillo.mobile.core.transport

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.armadillo.mobile.core.model.CommandPacket
import org.armadillo.mobile.core.model.CommandType
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.StringWriter

@OptIn(ExperimentalCoroutinesApi::class)
class PacketLoggerAndReplayTest {

    @Test
    fun testPacketLoggerRecordsAndDumpsJsonL() {
        val writer = StringWriter()
        var fakeTime = 1000L
        val logger = PacketLogger(writer = writer, clock = { fakeTime })

        logger.logInbound("""{"v":1,"type":"state","sequence":0}""", true)
        fakeTime += 50
        logger.logInbound("""{"v":1,"type":"state","sequence":0}""", false, "duplicate")
        fakeTime += 50
        logger.logOutbound(CommandPacket(sequence = 0, timestamp_ms = fakeTime, command = CommandType.STOP))

        val entries = logger.entries
        assertEquals(3, entries.size)
        assertEquals("rx", entries[0].dir)
        assertEquals("accepted", entries[0].status)
        assertEquals(1000L, entries[0].t_app_ms)

        assertEquals("rx", entries[1].dir)
        assertEquals("rejected", entries[1].status)
        assertEquals("duplicate", entries[1].reason)

        assertEquals("tx", entries[2].dir)
        assertTrue(entries[2].raw.contains("STOP"))

        val jsonL = logger.dumpJsonLines()
        val lines = jsonL.lines()
        assertEquals(3, lines.size)
    }

    @Test
    fun testLogReplayClientReplaysInboundPackets() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val logLines = """
            {"dir":"rx","t_app_ms":1000,"raw":"{\"v\":1,\"type\":\"state\",\"sequence\":0,\"timestamp_ms\":1000,\"position\":{\"x_m\":0.0,\"y_m\":0.0},\"heading_deg\":0.0,\"distance_m\":0.0}","status":"accepted"}
            {"dir":"tx","t_app_ms":1050,"raw":"{\"v\":1,\"type\":\"command\",\"sequence\":0,\"timestamp_ms\":1050,\"command\":\"FORWARD\"}"}
            {"dir":"rx","t_app_ms":1100,"raw":"{\"v\":1,\"type\":\"state\",\"sequence\":1,\"timestamp_ms\":1100,\"position\":{\"x_m\":0.1,\"y_m\":0.0},\"heading_deg\":0.0,\"distance_m\":0.1}","status":"accepted"}
        """.trimIndent()

        val replayClient = LogReplayClient.fromJsonLines(
            jsonLines = logLines,
            speedMultiplier = 0.0,
            scope = scope
        )

        val receivedRx = mutableListOf<String>()
        val collectJob = scope.launch {
            replayClient.inboundPackets.collect { receivedRx.add(it) }
        }

        replayClient.connect()
        scope.advanceUntilIdle()

        // Only dir == "rx" packets should be replayed to inboundPackets
        assertEquals(2, receivedRx.size)
        assertTrue(receivedRx[0].contains("\"sequence\":0"))
        assertTrue(receivedRx[1].contains("\"sequence\":1"))

        replayClient.disconnect()
        collectJob.cancel()
    }
}
