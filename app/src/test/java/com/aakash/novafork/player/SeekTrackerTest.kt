package com.aakash.novafork.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekTrackerTest {
    private val resume = 4_200_000L
    private val tracker = SeekTracker()

    @Test
    fun `without a seek the clock is right`() {
        assertEquals(1_234L, tracker.position(1_234L))
        assertFalse(tracker.onTime(1_500L, nowMs = 0L))
    }

    @Test
    fun `leaving before a resume landed keeps the resume point`() {
        tracker.onSeek(resume, fromMs = 0L, nowMs = 100L)
        assertEquals(resume, tracker.position(0L))
        assertFalse(tracker.onTime(250L, nowMs = 350L))
        assertEquals(resume, tracker.position(250L))
        assertTrue(tracker.onTime(resume - 1_800L, nowMs = 900L))
        assertEquals(resume - 1_800L, tracker.position(resume - 1_800L))
    }

    @Test
    fun `the old time is not taken for a short seek's target`() {
        tracker.onSeek(110_000L, fromMs = 100_000L, nowMs = 0L)
        assertFalse(tracker.onTime(100_200L, nowMs = 100L))
        assertTrue(tracker.onTime(108_000L, nowMs = 200L))
    }

    @Test
    fun `a seek that never lands gives way to the clock`() {
        tracker.onSeek(resume, fromMs = 0L, nowMs = 0L)
        assertFalse(tracker.onTime(1_000L, nowMs = 1_000L))
        assertTrue(tracker.onTime(3_100L, nowMs = 3_100L))
        assertEquals(3_100L, tracker.position(3_100L))
    }

    @Test
    fun `a new video starts clean`() {
        tracker.onSeek(resume, fromMs = 0L, nowMs = 0L)
        tracker.clear()
        assertEquals(500L, tracker.position(500L))
    }
}
