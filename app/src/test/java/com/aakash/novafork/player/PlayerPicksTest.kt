package com.aakash.novafork.player

import androidx.compose.ui.unit.dp
import com.aakash.novafork.ui.model.ChapterUi
import com.aakash.novafork.ui.player.SubtitleTapSync
import com.aakash.novafork.ui.player.chapterJump
import com.aakash.novafork.ui.player.isHalfScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules behind the player features picked on 22 December. */
class PlayerPicksTest {
    private val chapters = listOf(ChapterUi("One", 0, 0), ChapterUi("Two", 60_000, 0), ChapterUi("Three", 120_000, 0))

    @Test
    fun holdingNextAndPreviousGoesByChapter() {
        assertEquals(60_000L, chapterJump(chapters, 10_000, forward = true))
        assertNull(chapterJump(chapters, 130_000, forward = true))
        assertEquals("first to this chapter's start", 60_000L, chapterJump(chapters, 90_000, forward = false))
        assertEquals("then to the one before", 0L, chapterJump(chapters, 61_000, forward = false))
        assertEquals(0L, chapterJump(chapters, 1_000, forward = false))
        assertNull("no chapters", chapterJump(emptyList(), 1_000, forward = true))
    }

    @Test
    fun theLastFivePlacesAreKeptPerVideo() {
        val places = LeftPlaces()
        assertEquals("a short step", emptyList<Long>(), places.onJump("a", 100_000, 110_000))
        assertEquals("from the very start", emptyList<Long>(), places.onJump("a", 1_000, 500_000))
        for (minute in 1..7) places.onJump("a", minute * 60_000L, 3_000_000)
        assertEquals(listOf(7, 6, 5, 4, 3).map { it * 60_000L }, places.of("a"))
        assertEquals("the same scene moves to the front", listOf(5, 7, 6, 4, 3).map { it * 60_000L }, places.onJump("a", 5 * 60_000L, 0))
        assertEquals(emptyList<Long>(), places.of("b"))
    }

    @Test
    fun twoTapsMoveTheSubtitles() {
        val sync = SubtitleTapSync()
        assertNull(sync.tap(heard = true, nowMs = 1_000, rate = 1f, delayMs = 0))
        assertEquals("shown 2 s late: 2 s earlier", -2_000L, sync.tap(heard = false, nowMs = 3_000, rate = 1f, delayMs = 0))
        assertNull(sync.tap(heard = false, nowMs = 10_000, rate = 2f, delayMs = 500))
        assertEquals("shown 1 s early at double speed", 2_500L, sync.tap(heard = true, nowMs = 11_000, rate = 2f, delayMs = 500))
        assertNull("starts over", sync.tap(heard = true, nowMs = 20_000, rate = 1f, delayMs = 0))
    }

    @Test
    fun subtitlesRiseOnlyWhereTheControlsCoverThePicture() {
        assertEquals("fills the screen", 200f, subtitleLift(200f, layoutHeight = 1080, pictureHeight = 1080), 0f)
        assertEquals("bars of 140 px", 60f, subtitleLift(200f, layoutHeight = 1080, pictureHeight = 800), 0f)
        assertEquals("portrait: far above them", 0f, subtitleLift(400f, layoutHeight = 2340, pictureHeight = 600), 0f)
        assertEquals("controls gone", 0f, subtitleLift(0f, layoutHeight = 1080, pictureHeight = 1080), 0f)
    }

    @Test
    fun halfAScreenIsNeitherAPhoneHeldEitherWay() {
        assertFalse(isHalfScreen(891.dp, 411.dp))
        assertFalse(isHalfScreen(411.dp, 891.dp))
        assertFalse("a small phone sideways", isHalfScreen(640.dp, 360.dp))
        assertTrue("top half", isHalfScreen(411.dp, 430.dp))
        assertTrue("side half", isHalfScreen(430.dp, 411.dp))
    }

    @Test
    fun aSubtitleFileIsKnownByItsNameOrType() {
        assertTrue(SubtitleIntents.isSubtitle("Dune.en.SRT", "application/octet-stream"))
        assertTrue(SubtitleIntents.isSubtitle(null, "text/vtt"))
        assertFalse(SubtitleIntents.isSubtitle("Dune.mkv", "video/x-matroska"))
        assertFalse(SubtitleIntents.isSubtitle("clip.ts", "video/mp2t"))
    }
}
