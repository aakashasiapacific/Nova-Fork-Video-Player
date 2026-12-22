package com.aakash.novafork.music

import org.junit.Assert.assertEquals
import org.junit.Test

class LongAudioTest {
    private val hour = 3_600_000L

    @Test
    fun aPodcastWithoutALengthInItsFeedPicksUpToo() {
        assertEquals(900_000L, LongAudio.resumeAt(900_000, null))
        assertEquals(900_000L, LongAudio.resumeAt(900_000, 0))
        assertEquals("never left", 0L, LongAudio.resumeAt(0, null))
    }

    @Test
    fun theSleepTimerFadesInItsLastSeconds() {
        val timer = SleepTimer.At(endsAt = 60_000, minutes = 1)
        assertEquals(listOf(false, false, true, true), listOf(0L, 53_000L, 54_000L, 60_100L).map(timer::isFading))
    }

    @Test
    fun onlyLongAudioPicksUpAndNotAtItsEnd() {
        assertEquals(900_000L, LongAudio.resumeAt(900_000, hour))
        assertEquals("finished", 0L, LongAudio.resumeAt(hour - 10_000, hour))
        assertEquals("a song", 0L, LongAudio.resumeAt(100_000, 240_000))
    }
}
