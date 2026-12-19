package org.armadillo.mobile.core.control

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.armadillo.mobile.core.model.CommandPacket
import org.armadillo.mobile.core.model.CommandType
import org.armadillo.mobile.core.transport.LinkEvent
import org.armadillo.mobile.core.transport.TransportClient
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CommandDispatcherTest {

    class MockTransportClient : TransportClient {
        val sentPackets = mutableListOf<CommandPacket>()
        var nextSendResult: Boolean = true
        val _inboundPackets = MutableSharedFlow<String>()
        override val inboundPackets = _inboundPackets
        val _linkEvents = MutableStateFlow<LinkEvent>(LinkEvent.Connected)
        override val linkEvents = _linkEvents

        override suspend fun connect() {
            _linkEvents.value = LinkEvent.Connected
        }

        override suspend fun disconnect() {
            _linkEvents.value = LinkEvent.Disconnected()
        }

        override suspend fun send(commandPacket: CommandPacket): Boolean {
            sentPackets.add(commandPacket)
            return nextSendResult
        }
    }

    @Test
    fun testAllCommandsPacketShapeAndMonotonicSequence() = runTest {
        val mockTransport = MockTransportClient()
        var fakeClock = 1000L
        val emitter = CommandEmitter(mockTransport, clock = { fakeClock })

        val allTypes = listOf(
            CommandType.FORWARD,
            CommandType.REVERSE,
            CommandType.LEFT,
            CommandType.RIGHT,
            CommandType.STOP,
            CommandType.ESTOP,
            CommandType.LANDMARK_SET,
            CommandType.DRILL_ON,
            CommandType.DRILL_OFF,
            CommandType.LED_ON,
            CommandType.LED_OFF,
            CommandType.LANDMARK_RESET,
            CommandType.MOTOR1_ON,
            CommandType.MOTOR1_OFF,
            CommandType.MOTOR2_ON,
            CommandType.MOTOR2_OFF
        )

        assertEquals(16, CommandType.values().size, "Twelve contract command types plus four motor test ones")

        for ((expectedSeq, type) in allTypes.withIndex()) {
            fakeClock += 10
            val packet = emitter.emit(type)

            assertEquals(1, packet.v)
            assertEquals(expectedSeq.toLong(), packet.sequence)
            assertEquals(fakeClock, packet.timestamp_ms)
            assertEquals(type, packet.command)
        }

        assertEquals(allTypes.size, mockTransport.sentPackets.size)
    }

    @Test
    fun testRepeatedKeepAliveStrategy() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val mockTransport = MockTransportClient()
        val dispatcher = CommandDispatcher(
            transportClient = mockTransport,
            motionStrategy = RepeatedKeepAlive(repeatIntervalMs = 100L),
            scope = scope
        )

        // 1. Press FORWARD
        dispatcher.onDrivePress(CommandType.FORWARD)
        scope.advanceTimeBy(1)
        assertEquals(1, mockTransport.sentPackets.size)
        assertEquals(CommandType.FORWARD, mockTransport.sentPackets.last().command)
        assertTrue(dispatcher.motionState.value is MotionState.Driving)

        // 2. Advance by 250ms -> 2 more repeats (at 100ms, 200ms)
        scope.advanceTimeBy(250)
        assertEquals(3, mockTransport.sentPackets.size)

        // 3. Release FORWARD -> STOP sent
        dispatcher.onDriveRelease(CommandType.FORWARD)
        scope.advanceTimeBy(1)
        assertEquals(4, mockTransport.sentPackets.size)
        assertEquals(CommandType.STOP, mockTransport.sentPackets.last().command)
        assertEquals(MotionState.Idle, dispatcher.motionState.value)
    }

    @Test
    fun testTimedPulseStrategy() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val mockTransport = MockTransportClient()
        val dispatcher = CommandDispatcher(
            transportClient = mockTransport,
            motionStrategy = TimedPulse(pulseDurationMs = 150L),
            scope = scope
        )

        dispatcher.onDrivePress(CommandType.LEFT)
        scope.advanceTimeBy(1)
        assertEquals(1, mockTransport.sentPackets.size)
        assertEquals(CommandType.LEFT, mockTransport.sentPackets.last().command)

        // Before 150ms -> still in pulse
        scope.advanceTimeBy(100)
        assertEquals(1, mockTransport.sentPackets.size)

        // After 150ms -> STOP sent automatically
        scope.advanceTimeBy(60)
        assertEquals(2, mockTransport.sentPackets.size)
        assertEquals(CommandType.STOP, mockTransport.sentPackets.last().command)
    }

    @Test
    fun testLatchedUntilStopStrategy() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val mockTransport = MockTransportClient()
        val dispatcher = CommandDispatcher(
            transportClient = mockTransport,
            motionStrategy = LatchedUntilStop(),
            scope = scope
        )

        dispatcher.onDrivePress(CommandType.REVERSE)
        scope.advanceTimeBy(1)
        assertEquals(1, mockTransport.sentPackets.size)
        assertEquals(CommandType.REVERSE, mockTransport.sentPackets.last().command)

        // Release should NOT send STOP in latched mode
        dispatcher.onDriveRelease(CommandType.REVERSE)
        scope.advanceTimeBy(100)
        assertEquals(1, mockTransport.sentPackets.size)

        // Explicit STOP stops latched movement
        dispatcher.stop()
        scope.advanceTimeBy(1)
        assertEquals(2, mockTransport.sentPackets.size)
        assertEquals(CommandType.STOP, mockTransport.sentPackets.last().command)
    }

    @Test
    fun testEstopBypassesMotionAndBurstsImmediately() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val mockTransport = MockTransportClient()
        val dispatcher = CommandDispatcher(
            transportClient = mockTransport,
            motionStrategy = RepeatedKeepAlive(repeatIntervalMs = 100L),
            scope = scope
        )

        // Start driving
        dispatcher.onDrivePress(CommandType.FORWARD)
        scope.advanceTimeBy(50)

        // Trigger ESTOP mid-motion
        dispatcher.sendEstop()
        scope.advanceTimeBy(1)

        assertEquals(MotionState.EstopLatched, dispatcher.motionState.value)
        val estopPackets = mockTransport.sentPackets.filter { it.command == CommandType.ESTOP }
        assertTrue(estopPackets.isNotEmpty())

        // 20Hz burst sends ESTOP every 50ms
        val countBefore = estopPackets.size
        scope.advanceTimeBy(110)
        val countAfter = mockTransport.sentPackets.filter { it.command == CommandType.ESTOP }.size
        assertTrue(countAfter >= countBefore + 2)

        // Confirm clear ESTOP latch
        assertFalse(dispatcher.clearEstopLatch(confirmed = false))
        assertEquals(MotionState.EstopLatched, dispatcher.motionState.value)

        assertTrue(dispatcher.clearEstopLatch(confirmed = true))
        scope.advanceTimeBy(1)
        assertEquals(MotionState.Idle, dispatcher.motionState.value)
        assertEquals(EstopDeliveryStatus.IDLE, dispatcher.estopDeliveryStatus.value)
        assertEquals(CommandType.STOP, mockTransport.sentPackets.last().command)
    }

    @Test
    fun testEstopNotDeliveredWhenLinkDownOrSendFails() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val mockTransport = MockTransportClient()
        mockTransport._linkEvents.value = LinkEvent.Disconnected("Connection down")
        val dispatcher = CommandDispatcher(
            transportClient = mockTransport,
            scope = scope
        )
        scope.advanceTimeBy(1)

        // Trigger ESTOP while disconnected
        dispatcher.sendEstop()
        scope.advanceTimeBy(1)

        assertEquals(MotionState.EstopLatched, dispatcher.motionState.value)
        assertEquals(EstopDeliveryStatus.NOT_DELIVERED, dispatcher.estopDeliveryStatus.value)

        // Clear latch
        dispatcher.clearEstopLatch(confirmed = true)
        scope.advanceTimeBy(1)
        assertEquals(EstopDeliveryStatus.IDLE, dispatcher.estopDeliveryStatus.value)
    }

    @Test
    fun testFailSafeOnLinkDropStopsEmissionAndShowsControlLost() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val mockTransport = MockTransportClient()
        val dispatcher = CommandDispatcher(
            transportClient = mockTransport,
            motionStrategy = RepeatedKeepAlive(repeatIntervalMs = 100L),
            scope = scope
        )

        dispatcher.onDrivePress(CommandType.FORWARD)
        scope.advanceTimeBy(10)
        assertTrue(dispatcher.motionState.value is MotionState.Driving)

        // Link drops unexpectedly
        mockTransport._linkEvents.value = LinkEvent.Disconnected("Wi-Fi connection lost")
        scope.advanceTimeBy(10)

        // Motion state becomes ControlLost
        assertEquals(MotionState.ControlLost, dispatcher.motionState.value)

        // No more repeats are emitted
        val countAtDrop = mockTransport.sentPackets.size
        scope.advanceTimeBy(500)
        // Only STOP was sent by stop() or no further FORWARD repeats
        assertTrue(mockTransport.sentPackets.none { it.sequence > countAtDrop && it.command == CommandType.FORWARD })
    }

    @Test
    fun testLandmarkSetWorkflowRoundTrip() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(testDispatcher)

        val mockTransport = MockTransportClient()
        val dispatcher = CommandDispatcher(
            transportClient = mockTransport,
            landmarkSource = PreSurveyedLandmarkSource(listOf("LM-01", "LM-02")),
            scope = scope
        )

        // 1. Send LANDMARK_SET for LM-01
        val pkt = dispatcher.sendLandmarkSet("LM-01")
        assertNotNull(pkt)
        assertEquals(CommandType.LANDMARK_SET, pkt!!.command)
        assertTrue(dispatcher.pendingLandmarks.value.contains("LM-01"))

        // 2. Reject invalid landmark
        val invalidPkt = dispatcher.sendLandmarkSet("")
        assertNull(invalidPkt)

        // 3. Stub response event arrives for LM-01 -> pending state cleared
        dispatcher.onLandmarkApplied("LM-01")
        assertFalse(dispatcher.pendingLandmarks.value.contains("LM-01"))
    }

    @Test
    fun testEstopSendFailureSetsNotDeliveredEvenWhenLinkConnected() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val mockTransport = MockTransportClient()
        mockTransport.nextSendResult = false
        val dispatcher = CommandDispatcher(transportClient = mockTransport, scope = scope)

        scope.advanceTimeBy(1)
        dispatcher.sendEstop()
        scope.advanceTimeBy(60)

        assertEquals(EstopDeliveryStatus.NOT_DELIVERED, dispatcher.estopDeliveryStatus.value)
        dispatcher.clearEstopLatch(confirmed = true)
    }
}
