package org.armadillo.mobile.core.transport

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.armadillo.mobile.core.model.CommandPacket
import org.armadillo.mobile.core.model.CommandType
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReplayTransportClientTest {

    @Test
    fun testReplayBasicEmissionAndPacing() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val packets = listOf(
            """{"v":1,"type":"state","sequence":0,"timestamp_ms":1000,"position":{"x_m":0.0,"y_m":0.0},"heading_deg":0.0,"distance_m":0.0}""",
            """{"v":1,"type":"state","sequence":1,"timestamp_ms":1200,"position":{"x_m":0.1,"y_m":0.0},"heading_deg":0.0,"distance_m":0.1}""",
            """{"v":1,"type":"state","sequence":2,"timestamp_ms":1500,"position":{"x_m":0.2,"y_m":0.0},"heading_deg":0.0,"distance_m":0.2}"""
        )

        val client = ReplayTransportClient(
            packets = packets,
            speedMultiplier = 1.0,
            scope = scope
        )

        val received = mutableListOf<String>()
        val collectJob = scope.launch {
            client.inboundPackets.collect { received.add(it) }
        }

        client.connect()
        scope.advanceTimeBy(1)
        assertEquals(1, received.size)

        // Advance past first delta (200ms)
        scope.advanceTimeBy(200)
        assertEquals(2, received.size)

        // Advance past second delta (300ms)
        scope.advanceTimeBy(300)
        assertEquals(3, received.size)

        client.disconnect()
        collectJob.cancel()
    }

    @Test
    fun testFaultInjectionDropAndDuplicate() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val packets = listOf(
            """{"v":1,"type":"state","sequence":0,"timestamp_ms":100,"position":{"x_m":0.0,"y_m":0.0},"heading_deg":0.0,"distance_m":0.0}""",
            """{"v":1,"type":"state","sequence":1,"timestamp_ms":100,"position":{"x_m":0.1,"y_m":0.0},"heading_deg":0.0,"distance_m":0.1}""",
            """{"v":1,"type":"state","sequence":2,"timestamp_ms":100,"position":{"x_m":0.2,"y_m":0.0},"heading_deg":0.0,"distance_m":0.2}"""
        )

        val fault = FaultSimulationConfig(
            dropIndices = setOf(1), // drop sequence 1
            duplicateIndices = setOf(0) // duplicate sequence 0
        )

        val client = ReplayTransportClient(
            packets = packets,
            speedMultiplier = 0.0, // immediate
            faultConfig = fault,
            scope = scope
        )

        val received = mutableListOf<String>()
        val collectJob = scope.launch {
            client.inboundPackets.collect { received.add(it) }
        }

        client.connect()
        scope.advanceUntilIdle()

        // Seq 0 emitted twice, seq 1 dropped, seq 2 emitted once -> 3 total items
        assertEquals(3, received.size)
        assertTrue(received[0].contains("\"sequence\":0"))
        assertTrue(received[1].contains("\"sequence\":0"))
        assertTrue(received[2].contains("\"sequence\":2"))

        client.disconnect()
        collectJob.cancel()
    }

    @Test
    fun testFaultInjectionReorderAndMalformed() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val packets = listOf(
            """{"v":1,"type":"state","sequence":0,"timestamp_ms":100,"position":{"x_m":0.0,"y_m":0.0},"heading_deg":0.0,"distance_m":0.0}""",
            """{"v":1,"type":"state","sequence":1,"timestamp_ms":100,"position":{"x_m":0.1,"y_m":0.0},"heading_deg":0.0,"distance_m":0.1}"""
        )

        val fault = FaultSimulationConfig(
            reorderedPairs = listOf(0 to 1),
            malformedInjections = mapOf(0 to "INVALID_JSON_CORRUPTED")
        )

        val client = ReplayTransportClient(
            packets = packets,
            speedMultiplier = 0.0,
            faultConfig = fault,
            scope = scope
        )

        val received = mutableListOf<String>()
        val collectJob = scope.launch {
            client.inboundPackets.collect { received.add(it) }
        }

        client.connect()
        scope.advanceUntilIdle()

        assertEquals(3, received.size)
        assertEquals("INVALID_JSON_CORRUPTED", received[0])
        assertTrue(received[1].contains("\"sequence\":1"))
        assertTrue(received[2].contains("\"sequence\":0"))

        client.disconnect()
        collectJob.cancel()
    }

    @Test
    fun testFaultInjectionLinkDropReconnect() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val packets = listOf(
            """{"v":1,"type":"state","sequence":0,"timestamp_ms":100,"position":{"x_m":0.0,"y_m":0.0},"heading_deg":0.0,"distance_m":0.0}""",
            """{"v":1,"type":"state","sequence":1,"timestamp_ms":100,"position":{"x_m":0.1,"y_m":0.0},"heading_deg":0.0,"distance_m":0.1}"""
        )

        val fault = FaultSimulationConfig(
            linkDropIndices = setOf(1),
            reconnectDelayMs = 500
        )

        val client = ReplayTransportClient(
            packets = packets,
            speedMultiplier = 0.0,
            faultConfig = fault,
            scope = scope
        )

        val events = mutableListOf<LinkEvent>()
        val collectJob = scope.launch {
            client.linkEvents.collect { events.add(it) }
        }

        client.connect()
        scope.advanceTimeBy(1)
        assertTrue(events.any { it is LinkEvent.Disconnected })

        scope.advanceTimeBy(500)
        assertTrue(events.last() is LinkEvent.Connected)

        client.disconnect()
        collectJob.cancel()
    }

    @Test
    fun testPauseResumeAndSeek() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val packets = listOf(
            """{"v":1,"type":"state","sequence":0,"timestamp_ms":100,"position":{"x_m":0.0,"y_m":0.0},"heading_deg":0.0,"distance_m":0.0}""",
            """{"v":1,"type":"state","sequence":1,"timestamp_ms":200,"position":{"x_m":0.1,"y_m":0.0},"heading_deg":0.0,"distance_m":0.1}""",
            """{"v":1,"type":"state","sequence":2,"timestamp_ms":300,"position":{"x_m":0.2,"y_m":0.0},"heading_deg":0.0,"distance_m":0.2}"""
        )

        val client = ReplayTransportClient(
            packets = packets,
            speedMultiplier = 1.0,
            scope = scope
        )

        val received = mutableListOf<String>()
        val collectJob = scope.launch {
            client.inboundPackets.collect { received.add(it) }
        }

        client.connect()
        scope.advanceTimeBy(1)
        assertEquals(1, received.size)

        client.pause()
        assertTrue(client.isPaused)

        scope.advanceTimeBy(500)
        assertEquals(1, received.size, "Should not emit while paused")

        client.resume()
        assertFalse(client.isPaused)

        scope.advanceTimeBy(500)
        assertEquals(3, received.size)

        client.disconnect()
        collectJob.cancel()
    }

    @Test
    fun testSendCommandRecording() = runTest {
        val client = ReplayTransportClient(emptyList())
        val cmd = CommandPacket(sequence = 0, timestamp_ms = 1234, command = CommandType.FORWARD)
        val success = client.send(cmd)
        assertTrue(success)
        assertEquals(1, client.sentCommands.size)
        assertEquals(CommandType.FORWARD, client.sentCommands[0].command)
    }

    @Test
    fun testFirstPacketNotLostWhenCollectedAfterConnectAndConnectEmitsNoDisconnect() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val packets = listOf(
            """{"v":1,"type":"state","sequence":0,"timestamp_ms":100,"position":{"x_m":0.0,"y_m":0.0},"heading_deg":0.0,"distance_m":0.0}"""
        )
        val client = ReplayTransportClient(packets = packets, speedMultiplier = 0.0, scope = scope)
        val observedEvents = mutableListOf<LinkEvent>()
        val eventJob = scope.launch {
            client.linkEvents.collect { observedEvents.add(it) }
        }

        scope.advanceTimeBy(1)
        observedEvents.clear() // ignore initial StateFlow value before connect()

        client.connect()
        scope.advanceUntilIdle()

        // Never emitted Disconnected during connect()
        assertFalse(observedEvents.any { it is LinkEvent.Disconnected })

        // Collector subscribes AFTER packet 0 was already emitted
        val firstPacket = client.inboundPackets.first()
        assertTrue(firstPacket.contains("\"sequence\":0"))

        eventJob.cancel()
        client.disconnect()
    }
}
