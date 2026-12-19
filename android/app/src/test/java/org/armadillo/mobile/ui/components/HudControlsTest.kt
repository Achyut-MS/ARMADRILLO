package org.armadillo.mobile.ui.components

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class HudControlsTest {

    @Test
    fun testResolveJoystickDirection() {
        val deadzone = 12f
        assertNull(resolveJoystickDirection(0f, 0f, deadzone))
        assertNull(resolveJoystickDirection(5f, -5f, deadzone))

        assertEquals(DriveDirection.FORWARD, resolveJoystickDirection(0f, -25f, deadzone))
        assertEquals(DriveDirection.REVERSE, resolveJoystickDirection(0f, 25f, deadzone))
        assertEquals(DriveDirection.LEFT, resolveJoystickDirection(-25f, 0f, deadzone))
        assertEquals(DriveDirection.RIGHT, resolveJoystickDirection(25f, 0f, deadzone))

        // Dominant axis wins on diagonals
        assertEquals(DriveDirection.FORWARD, resolveJoystickDirection(15f, -25f, deadzone))
        assertEquals(DriveDirection.RIGHT, resolveJoystickDirection(25f, -15f, deadzone))
    }
}
