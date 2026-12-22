package com.aakash.novafork.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRulesTest {
    private val minute = 60_000L

    private fun early(
        positionMs: Long,
        durationMs: Long = 120 * minute,
        network: Boolean = true,
        seekable: Boolean = true,
        lengthSteady: Boolean = true,
        lastEarlyEndMs: Long? = null,
    ) = PlaybackRules.endedEarly(network, seekable, lengthSteady, durationMs, positionMs, lastEarlyEndMs)

    @Test
    fun `a network video that stops in the middle lost its connection`() {
        assertTrue(early(40 * minute))
        assertTrue(early(minute, durationMs = 3 * minute))
    }

    @Test
    fun `a video a little shorter than its length says did end`() {
        assertFalse(early(120 * minute))
        assertFalse(early(120 * minute - 8_000L))
        assertFalse(early(117 * minute))
        assertFalse(early(20_000L, durationMs = 45_000L))
    }

    @Test
    fun `files on the phone, live streams and guessed lengths always end`() {
        assertFalse(early(40 * minute, network = false))
        assertFalse(early(40 * minute, durationMs = 0L))
        assertFalse(early(40 * minute, seekable = false))
        assertFalse(early(40 * minute, lengthSteady = false))
        assertFalse(early(0L))
    }

    @Test
    fun `a file cut off at that place ends there the second time`() {
        assertFalse(early(40 * minute, lastEarlyEndMs = 40 * minute + 2_000L))
        assertTrue(early(70 * minute, lastEarlyEndMs = 40 * minute))
    }

    @Test
    fun `what played on in the background wins over an older note`() {
        val noted = 1_000L
        val episode = PlaybackRules.Saved(3L, positionMs = 31 * minute, playedAtMs = 5_000L)
        val next = PlaybackRules.Saved(4L, positionMs = 12 * minute, playedAtMs = 9_000L)
        val never = PlaybackRules.Saved(5L, positionMs = 0L, playedAtMs = null)
        assertEquals(episode, PlaybackRules.playedSince(noted, 3L, listOf(episode, never)))
        assertEquals(next, PlaybackRules.playedSince(noted, 3L, listOf(episode, next, never)))
    }

    @Test
    fun `the note stands when nothing played after it`() {
        val before = PlaybackRules.Saved(3L, positionMs = minute, playedAtMs = 900L)
        assertNull(PlaybackRules.playedSince(1_000L, 3L, listOf(before)))
        assertNull(PlaybackRules.playedSince(1_000L, 3L, emptyList()))
    }

    @Test
    fun `the phone stays awake only for a cast or background play that is on`() {
        assertTrue(PlaybackRules.keepsAwake(playRequested = true, failed = false, casting = true, background = false))
        assertTrue(PlaybackRules.keepsAwake(playRequested = true, failed = false, casting = false, background = true))
        assertFalse(PlaybackRules.keepsAwake(playRequested = true, failed = false, casting = false, background = false))
        assertFalse(PlaybackRules.keepsAwake(playRequested = false, failed = false, casting = true, background = true))
        assertFalse(PlaybackRules.keepsAwake(playRequested = true, failed = true, casting = true, background = true))
    }

    @Test
    fun `a length holds while it only moves by rounding`() {
        assertTrue(PlaybackRules.lengthHolds(0L, 90 * minute))
        assertTrue(PlaybackRules.lengthHolds(90 * minute, 90 * minute + 3_000L))
        assertFalse(PlaybackRules.lengthHolds(90 * minute, 100 * minute))
        assertFalse(PlaybackRules.lengthHolds(90 * minute, 0L))
    }
}
