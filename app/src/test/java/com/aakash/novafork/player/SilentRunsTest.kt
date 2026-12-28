package com.aakash.novafork.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SilentRunsTest {
    private val runs = SilentRuns()

    private fun run(plays: Boolean, queueSize: Int): Boolean {
        runs.onStart()
        if (plays) runs.onPlayed()
        return runs.giveUp(queueSize)
    }

    @Test
    fun aRepeatedFileThatNeverPlaysIsLeftAlone() {
        assertEquals(listOf(false, false, true), List(3) { run(plays = false, queueSize = 1) })
        assertFalse("asked for again", run(plays = false, queueSize = 1))
    }

    @Test
    fun aQueueStopsOnlyOnceNothingInItPlayed() {
        repeat(4) { assertFalse(run(plays = false, queueSize = 5)) }
        assertFalse("one plays", run(plays = true, queueSize = 5))
        repeat(4) { assertFalse(run(plays = false, queueSize = 5)) }
        assertTrue(run(plays = false, queueSize = 5))
        repeat(20) { assertFalse(run(plays = true, queueSize = 1)) }
    }
}
