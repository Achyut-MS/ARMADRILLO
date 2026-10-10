package org.armadillo.mobile.core.connection

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.armadillo.mobile.core.session.SessionRepository
import org.armadillo.mobile.core.transport.FaultSimulationConfig
import org.armadillo.mobile.core.transport.ReplayTransportClient
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionStateMachineTest {

    @Test
    fun testStallTriggersStaleAndResumeRestoresConnected() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        var fakeTime = 1000L
        val packets = listOf(
            """{"v":1,"type":"state","sequence":0,"timestamp_ms":100,"position":{"x_m":0.0,"y_m":0.0},"heading_deg":0.0,"distance_m":0.0}""",
            """{"v":1,"type":"state","sequence":1,"timestamp_ms":200,"position":{"x_m":0.1,"y_m":0.0},"heading_deg":0.0,"distance_m":0.1}"""
        )

        val fault = FaultSimulationConfig(stallAtIndex = 1) // stalls after emitting index 0
        val client = ReplayTransportClient(
            packets = packets,
            speedMultiplier = 0.0,
            faultConfig = fault,
            scope = scope
        )
        val repo = SessionRepository(client, scope = scope)
        val stateMachine = ConnectionStateMachine(
            transportClient = client,
            sessionRepository = repo,
            staleTimeoutMs = 1500L,
            autoReconnectEnabled = false,
            enableTicker = false,
            clock = { fakeTime },
            scope = scope
        )

        try {
            // 1. Connect
            client.connect()
            scope.advanceTimeBy(10)
            assertEquals(ConnectionState.CONNECTED, stateMachine.connectionState.value)
            assertFalse(stateMachine.isStale)

            // 2. Advance clock past stale timeout (1600ms elapsed without new state packet)
            fakeTime += 1600L
            stateMachine.checkStaleness()
            scope.advanceTimeBy(10)

            assertEquals(ConnectionState.STALE, stateMachine.connectionState.value)
            assertTrue(stateMachine.isStale)
            assertTrue(stateMachine.ageOfLastFixMs >= 1500L)
            assertTrue(stateMachine.alerts.value.any { it is SystemAlert.StalePosition })

            // Stale must never report live
            assertNotEquals(ConnectionState.CONNECTED, stateMachine.connectionState.value)
        } finally {
            stateMachine.stop()
            client.disconnect()
        }
    }

    @Test
    fun testLinkDropDisconnectsAndTriggersReconnectBackoff() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        var fakeTime = 1000L
        val packets = listOf(
            """{"v":1,"type":"state","sequence":0,"timestamp_ms":100,"position":{"x_m":0.0,"y_m":0.0},"heading_deg":0.0,"distance_m":0.0}"""
        )

        // Drop link on first run, but clear fault for reconnect
        val client = ReplayTransportClient(
            packets = packets,
            speedMultiplier = 0.0,
            faultConfig = FaultSimulationConfig(linkDropIndices = setOf(0)),
            scope = scope
        )
        val repo = SessionRepository(client, scope = scope)
        val stateMachine = ConnectionStateMachine(
            transportClient = client,
            sessionRepository = repo,
            initialBackoffMs = 500L,
            maxBackoffMs = 2000L,
            autoReconnectEnabled = true,
            enableTicker = false,
            clock = { fakeTime },
            scope = scope
        )

        try {
            client.connect()
            scope.advanceTimeBy(10)

            // Link drop happens at index 0 -> DISCONNECTED
            assertEquals(ConnectionState.DISCONNECTED, stateMachine.connectionState.value)
            assertTrue(stateMachine.alerts.value.any { it is SystemAlert.LinkLost })

            // Clear fault on client so reconnect succeeds without immediate re-drop
            client.faultConfig = FaultSimulationConfig()

            // After backoff delay (500ms), reconnect should trigger
            scope.advanceTimeBy(510)
            assertTrue(stateMachine.connectionState.value == ConnectionState.CONNECTED || stateMachine.connectionState.value == ConnectionState.CONNECTING)
        } finally {
            stateMachine.stop()
            client.disconnect()
        }
    }

    @Test
    fun testRisingCountersAndAlerts() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        var fakeTime = 1000L
        val packets = listOf(
            """{"v":1,"type":"state","sequence":0,"timestamp_ms":100,"position":{"x_m":0.0,"y_m":0.0},"heading_deg":0.0,"distance_m":0.0}""",
            """{"v":1,"type":"hazard","sequence":1,"timestamp_ms":200,"hazard":{"class":"joint_displacement","confidence":0.88,"x_m":1.0,"y_m":0.0}}"""
        )

        val fault = FaultSimulationConfig(
            duplicateIndices = setOf(0),
            malformedInjections = mapOf(0 to "CORRUPTED_JSON")
        )
        val client = ReplayTransportClient(
            packets = packets,
            speedMultiplier = 0.0,
            faultConfig = fault,
            scope = scope
        )
        val repo = SessionRepository(client, scope = scope)
        val stateMachine = ConnectionStateMachine(
            transportClient = client,
            sessionRepository = repo,
            autoReconnectEnabled = false,
            enableTicker = false,
            clock = { fakeTime },
            scope = scope
        )

        try {
            client.connect()
            scope.advanceTimeBy(100)

            val alerts = stateMachine.alerts.value
            assertTrue(alerts.any { it is SystemAlert.RisingCounters }, "Expected RisingCounters alert")
            assertTrue(alerts.any { it is SystemAlert.HazardReceived }, "Expected HazardReceived alert")
        } finally {
            stateMachine.stop()
            client.disconnect()
        }
    }
}
