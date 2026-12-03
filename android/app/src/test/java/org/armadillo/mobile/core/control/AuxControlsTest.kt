package org.armadillo.mobile.core.control

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.armadillo.mobile.core.model.CommandType
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** Drill (hold to run) and LED switch. */
class AuxControlsTest {

    private val transport = CommandDispatcherTest.MockTransportClient()
    private val dispatcher = CommandDispatcher(transport)

    private fun sent() = transport.sentPackets.toList().map { it.command }

    @Test
    fun testDrillRepeatsWhileHeldThenSendsOff() = runBlocking {
        dispatcher.startDrill()
        delay(350)
        dispatcher.stopDrill()
        delay(200)

        val commands = sent()
        assertTrue(commands.count { it == CommandType.DRILL_ON } >= 3, "$commands")
        assertEquals(CommandType.DRILL_OFF, commands.last())
        assertFalse(dispatcher.drillRunning.value)
    }

    @Test
    fun testStopDriveAndEstopEndTheDrill() = runBlocking {
        val endings: List<suspend () -> Unit> = listOf(
            { dispatcher.stop() },
            { dispatcher.onDrivePress(CommandType.FORWARD); dispatcher.stop() },
            { dispatcher.sendEstop() }
        )
        for (end in endings) {
            dispatcher.startDrill()
            delay(150)
            end()
            delay(150)
            val count = sent().count { it == CommandType.DRILL_ON }
            delay(250)
            assertEquals(count, sent().count { it == CommandType.DRILL_ON })
            assertFalse(dispatcher.drillRunning.value)
        }
        // Latched: the drill cannot be started again
        val before = sent().count { it == CommandType.DRILL_ON }
        dispatcher.startDrill()
        delay(150)
        assertEquals(before, sent().count { it == CommandType.DRILL_ON })
        dispatcher.clearEstopLatch(confirmed = true)
        Unit
    }

    @Test
    fun testLedSwitchSendsItsState() = runBlocking {
        dispatcher.setLed(true)
        assertTrue(dispatcher.ledOn.value)
        dispatcher.setLed(false)
        assertFalse(dispatcher.ledOn.value)
        assertEquals(listOf(CommandType.LED_ON, CommandType.LED_OFF), sent())
    }
}
