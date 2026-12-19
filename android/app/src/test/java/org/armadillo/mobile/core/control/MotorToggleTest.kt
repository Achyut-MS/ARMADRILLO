package org.armadillo.mobile.core.control

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.armadillo.mobile.core.model.CommandType
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** Motor 1 / Motor 2 bench-test toggles. */
class MotorToggleTest {

    private val transport = CommandDispatcherTest.MockTransportClient()
    private val dispatcher = CommandDispatcher(transport)

    private fun sent() = transport.sentPackets.toList().map { it.command }

    @Test
    fun testMotorsToggleIndependentlyAndStopClearsThem() = runBlocking {
        dispatcher.toggleMotor(1)
        dispatcher.toggleMotor(2)
        delay(350)
        assertEquals(setOf(1, 2), dispatcher.motorsOn.value)
        assertTrue(sent().count { it == CommandType.MOTOR1_ON } >= 3, "${sent()}")

        dispatcher.toggleMotor(1)
        delay(200)
        assertEquals(setOf(2), dispatcher.motorsOn.value)
        assertTrue(CommandType.MOTOR1_OFF in sent())

        dispatcher.stop()
        assertTrue(dispatcher.motorsOn.value.isEmpty())

        dispatcher.toggleMotor(1)
        dispatcher.sendEstop()
        assertTrue(dispatcher.motorsOn.value.isEmpty())
        dispatcher.toggleMotor(1) // ignored while latched
        assertTrue(dispatcher.motorsOn.value.isEmpty())
        dispatcher.clearEstopLatch(confirmed = true)
        Unit
    }
}
