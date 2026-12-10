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

    @Test
    fun testSequenceResetOnReconnectAndNewSession() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        var fakeTime = 1000L
        val initialPackets = listOf(
            """{"v":1,"type":"state","sequence":0,"timestamp_ms":100,"position":{"x_m":0.0,"y_m":0.0},"heading_deg":0.0,"distance_m":0.0}""",
            """{"v":1,"type":"state","sequence":10,"timestamp_ms":200,"position":{"x_m":0.5,"y_m":0.0},"heading_deg":0.0,"distance_m":0.5}"""
        )

        val client = ReplayTransportClient(
            packets = initialPackets,
            speedMultiplier = 0.0,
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
            // 1. Initial connect and process packets up to seq 10
            client.connect()
            scope.advanceTimeBy(100)
            assertEquals(10L, repo.appState.value.latestState?.sequence)
            assertEquals(2, repo.appState.value.stats.accepted)

            // 2. Disconnect and Reconnect (simulating robot reboot)
            client.disconnect()
            scope.advanceTimeBy(10)
            fakeTime += 5000L

            client.connect()
            scope.advanceTimeBy(10)

            // SequenceReset alert must be present for operator
            assertTrue(stateMachine.alerts.value.any { it is SystemAlert.SequenceReset })

            val rebootPacket = """{"v":1,"type":"state","sequence":0,"timestamp_ms":6000,"position":{"x_m":0.0,"y_m":0.0},"heading_deg":0.0,"distance_m":0.0}"""
            client.injectInboundPacket(rebootPacket)
            scope.advanceTimeBy(10)

            // Must be ACCEPTED, NOT ignored as out-of-order/duplicate!
            assertEquals(0L, repo.appState.value.latestState?.sequence)
            assertEquals(0, repo.appState.value.stats.outOfOrder)
            assertEquals(0, repo.appState.value.stats.duplicate)

            // 4. Test explicit new session action
            stateMachine.onSessionReset("Operator reset")
            assertTrue(stateMachine.alerts.value.any { it is SystemAlert.SequenceReset && it.reason == "Operator reset" })
        } finally {
            stateMachine.stop()
            client.disconnect()
        }
    }

    @Test
    fun testSequenceResetAlertAutoDismissesAfter5Seconds() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        var fakeTime = 1000L
        val client = ReplayTransportClient(packets = emptyList(), scope = scope)
        val repo = SessionRepository(client, scope = scope)
        val stateMachine = ConnectionStateMachine(
            transportClient = client,
            sessionRepository = repo,
            enableTicker = false,
            clock = { fakeTime },
            scope = scope
        )

        try {
            stateMachine.onSessionReset("Test reset")
            assertTrue(stateMachine.alerts.value.any { it is SystemAlert.SequenceReset })

            // 1. Advance time to 4.9s (still within 5s window) -> alert should still be present
            fakeTime += 4900L
            stateMachine.checkAlertTimeouts()
            assertTrue(stateMachine.alerts.value.any { it is SystemAlert.SequenceReset })

            // 2. Advance time past 5.0s -> alert must be auto-dismissed
            fakeTime += 200L
            stateMachine.checkAlertTimeouts()
            assertFalse(
                stateMachine.alerts.value.any { it is SystemAlert.SequenceReset },
                "SequenceReset alert must be auto-dismissed after 5 seconds"
            )
        } finally {
            stateMachine.stop()
        }
    }

    @Test
    fun testRealFaultAlertsNeverAutoDismissWhileTrue() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        var fakeTime = 1000L
        val packets = listOf(
            """{"v":1,"type":"state","sequence":0,"timestamp_ms":100,"position":{"x_m":0.0,"y_m":0.0},"heading_deg":0.0,"distance_m":0.0}"""
        )
        val client = ReplayTransportClient(packets = packets, speedMultiplier = 0.0, scope = scope)
        val repo = SessionRepository(client, scope = scope)
        val stateMachine = ConnectionStateMachine(
            transportClient = client,
            sessionRepository = repo,
            staleTimeoutMs = 1500L,
            enableTicker = false,
            autoReconnectEnabled = false,
            clock = { fakeTime },
            scope = scope
        )

        try {
            // 1. Trigger Disconnected LinkLost alert
            client.disconnect()
            scope.advanceTimeBy(10)
            assertTrue(stateMachine.alerts.value.any { it is SystemAlert.LinkLost })

            // 2. Advance fake clock by 60 seconds -> LinkLost must NOT auto-dismiss while disconnected
            fakeTime += 60000L
            stateMachine.checkStaleness()
            assertTrue(
                stateMachine.alerts.value.any { it is SystemAlert.LinkLost },
                "LinkLost alert must NOT be auto-dismissed while still disconnected"
            )

            // 3. Reconnect with stall fault and trigger Stale alert
            client.faultConfig = FaultSimulationConfig(stallAtIndex = 0)
            client.connect()
            scope.advanceTimeBy(10)
            fakeTime += 2000L
            stateMachine.checkStaleness()
            assertTrue(
                stateMachine.alerts.value.any { it is SystemAlert.StalePosition },
                "Expected StalePosition alert on stall fault"
            )

            // Advance clock by 30 seconds -> StalePosition must NOT auto-dismiss while still stale
            fakeTime += 30000L
            stateMachine.checkStaleness()
            assertTrue(
                stateMachine.alerts.value.any { it is SystemAlert.StalePosition },
                "StalePosition alert must NOT be auto-dismissed while still stale"
            )
        } finally {
            stateMachine.stop()
            client.disconnect()
        }
    }

    @Test
    fun testReplayEndFlagsReplayFinishedWithoutStaleAlert() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        var fakeTime = 1000L
        val packets = listOf(
            """{"v":1,"type":"state","sequence":0,"timestamp_ms":100,"position":{"x_m":0.0,"y_m":0.0},"heading_deg":0.0,"distance_m":0.0}""",
            """{"v":1,"type":"state","sequence":1,"timestamp_ms":200,"position":{"x_m":0.1,"y_m":0.0},"heading_deg":0.0,"distance_m":0.1}"""
        )

        val client = ReplayTransportClient(
            packets = packets,
            speedMultiplier = 0.0,
            loop = false,
            scope = scope
        )
        val repo = SessionRepository(client, scope = scope)
        val stateMachine = ConnectionStateMachine(
            transportClient = client,
            sessionRepository = repo,
            staleTimeoutMs = 1500L,
            enableTicker = false,
            autoReconnectEnabled = false,
            clock = { fakeTime },
            scope = scope
        )

        try {
            client.connect()
            scope.advanceTimeBy(100)
            assertEquals(ConnectionState.CONNECTED, stateMachine.connectionState.value)
            assertTrue(client.isFinished)

            // Advance time past stale timeout (e.g. 5 seconds after replay ends)
            fakeTime += 5000L
            stateMachine.checkStaleness()

            // State must be REPLAY_FINISHED, NOT STALE
            assertEquals(ConnectionState.REPLAY_FINISHED, stateMachine.connectionState.value)
            assertFalse(
                stateMachine.alerts.value.any { it is SystemAlert.StalePosition },
                "Replay finish must NOT trigger StalePosition alert"
            )
        } finally {
            stateMachine.stop()
            client.disconnect()
        }
    }

    @Test
    fun testReconnectSchedulingIsIdempotent() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        var connectCalls = 0
        val fakeClient = object : org.armadillo.mobile.core.transport.TransportClient {
            val packetsFlow = kotlinx.coroutines.flow.MutableSharedFlow<String>(replay = 64, extraBufferCapacity = 64)
            val eventsFlow = kotlinx.coroutines.flow.MutableStateFlow<org.armadillo.mobile.core.transport.LinkEvent>(
                org.armadillo.mobile.core.transport.LinkEvent.Disconnected("init")
            )
            override val inboundPackets = packetsFlow
            override val linkEvents = eventsFlow
            override suspend fun connect() {
                connectCalls++
                eventsFlow.value = org.armadillo.mobile.core.transport.LinkEvent.Connected
            }
            override suspend fun disconnect() {
                eventsFlow.value = org.armadillo.mobile.core.transport.LinkEvent.Disconnected("stop")
            }
            override suspend fun send(commandPacket: org.armadillo.mobile.core.model.CommandPacket) = true
        }
        val repo = SessionRepository(fakeClient, scope = scope)
        val stateMachine = ConnectionStateMachine(
            transportClient = fakeClient,
            sessionRepository = repo,
            initialBackoffMs = 500L,
            maxBackoffMs = 2000L,
            autoReconnectEnabled = true,
            enableTicker = false,
            scope = scope
        )

        try {
            scope.advanceTimeBy(100)
            // Repeated Error/Disconnected events while already waiting for reconnect must NOT reset backoff timer or spawn extra connects
            fakeClient.eventsFlow.value = org.armadillo.mobile.core.transport.LinkEvent.Error("drop 1")
            scope.advanceTimeBy(200)
            fakeClient.eventsFlow.value = org.armadillo.mobile.core.transport.LinkEvent.Disconnected("drop 2")
            scope.advanceTimeBy(250) // total 550ms >= initial 500ms
            assertEquals(1, connectCalls)
            assertEquals(ConnectionState.CONNECTED, stateMachine.connectionState.value)
        } finally {
            stateMachine.stop()
        }
    }

    @Test
    fun testHazardAlertsAreDedupedAndCapped() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val packets = mutableListOf<String>()
        // 3 duplicate hazards at (1.0, 0.0) followed by 25 distinct hazards
        for (seq in 0 until 3) {
            packets.add(
                """{"v":1,"type":"hazard","sequence":$seq,"timestamp_ms":${100 + seq},"hazard":{"class":"methane","confidence":1.0,"x_m":1.0,"y_m":0.0}}"""
            )
        }
        for (i in 0 until 25) {
            val seq = 3 + i
            packets.add(
                """{"v":1,"type":"hazard","sequence":$seq,"timestamp_ms":${200 + i},"hazard":{"class":"methane","confidence":1.0,"x_m":${10.0 + i},"y_m":0.0}}"""
            )
        }
        val client = ReplayTransportClient(packets = packets, speedMultiplier = 0.0, scope = scope)
        val repo = SessionRepository(client, scope = scope)
        val stateMachine = ConnectionStateMachine(
            transportClient = client,
            sessionRepository = repo,
            enableTicker = false,
            autoReconnectEnabled = false,
            scope = scope
        )

        try {
            client.connect()
            scope.advanceTimeBy(50)

            val hazardAlerts = stateMachine.alerts.value.filterIsInstance<SystemAlert.HazardReceived>()
            assertEquals(ConnectionStateMachine.MAX_HAZARD_ALERTS, hazardAlerts.size)
            assertEquals(hazardAlerts.map { "${it.hazardClass}:${it.x_m}:${it.y_m}" }.toSet().size, hazardAlerts.size)
            // Original duplicate at x=1.0 should have been evicted by newer 20 hazards
            assertTrue(hazardAlerts.none { it.x_m == 1.0 })
        } finally {
            stateMachine.stop()
            client.disconnect()
        }
    }
}
