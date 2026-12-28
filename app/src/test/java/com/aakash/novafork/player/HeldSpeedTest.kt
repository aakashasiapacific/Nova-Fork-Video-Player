package com.aakash.novafork.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class HeldSpeedTest {
    private val rates = mutableListOf<Float>()
    private var chosen = 1f
    private val held = HeldSpeed({ chosen }) { rates += it }

    @Test
    fun `letting go goes back to the chosen speed`() {
        chosen = 1.25f
        held.hold(true)
        held.hold(false)
        assertEquals(listOf(2f, 1.25f), rates)
    }

    @Test
    fun `Pop-Up Play ends it, and the finger lifting after changes nothing more`() {
        held.hold(true)
        // PlayerController.onPictureInPictureModeChanged, then the touch layer going away.
        held.hold(false)
        held.hold(false)
        assertEquals(listOf(2f, 1f), rates)
        assertFalse(held.on)
    }

    @Test
    fun `leaving without holding leaves the speed alone`() {
        chosen = 1.5f
        held.hold(false)
        assertEquals(emptyList<Float>(), rates)
    }
}
