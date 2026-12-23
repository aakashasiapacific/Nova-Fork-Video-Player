package com.aakash.novafork.music

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.data.db.NovaDatabase
import com.aakash.novafork.data.db.SongEntity
import com.aakash.novafork.data.db.SourceEntity
import com.aakash.novafork.data.db.SourceType
import com.aakash.novafork.data.music.MusicRepository
import com.aakash.novafork.ui.model.RepeatMode
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock

/** The music queue around the player: what is kept, and when it gives up. Nothing here reaches libVLC. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MusicPlayerQueueTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val database = Room.inMemoryDatabaseBuilder(app, NovaDatabase::class.java).allowMainThreadQueries().build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val music = MusicRepository(app, database, emptyMap(), scope)

    @After
    fun close() {
        scope.cancel()
        database.close()
    }

    /** Lets the player's work (partly on other threads) come through, moving its clock on by [ms]. */
    private fun run(ms: Long) {
        repeat((ms / 100).toInt()) {
            Thread.sleep(2)
            ShadowLooper.idleMainLooper()
            shadowOf(app.mainLooper).idleFor(Duration.ofMillis(100))
        }
    }

    /** As [run], for as long as it takes: the first look into the database is slow on a busy machine. */
    private fun runUntil(what: String, done: () -> Boolean) {
        val deadline = System.nanoTime() + 20_000_000_000
        while (!done()) {
            if (System.nanoTime() > deadline) throw AssertionError("Still waiting for $what")
            run(100)
        }
    }

    /** Plays missing songs to the end of their queue, where nothing is left to try. */
    private fun playToTheEnd(player: MusicPlayer, songs: List<Long>) {
        player.playSongs(songs)
        runUntil("the end") { player.state.value.queueIndex == songs.lastIndex && !player.state.value.playRequested }
    }

    /** The first song of the queue failed: true when the second is tried. */
    private fun triesTheSecond(player: MusicPlayer): Boolean {
        runUntil("the second song, or a stop") { player.state.value.run { queueIndex == 1 || !playRequested } }
        return player.state.value.queueIndex == 1
    }

    private fun songsKept(): List<Long> = runBlocking {
        val source = database.sourceDao().insert(SourceEntity(type = SourceType.DEVICE, name = "Phone", location = ""))
        val songs = (1..2).map {
            SongEntity(
                sourceId = source, uri = "file:///$it.mp3", fileName = "$it.mp3", folder = "", title = "Song $it",
                albumKey = "album", artistKey = "band",
            )
        }
        database.songDao().insertAll(songs)
    }.also { ids ->
        app.getSharedPreferences("music_resume", Context.MODE_PRIVATE).edit()
            .putString("queue", ids.joinToString(",")).putInt("position", 1).putLong("positionMs", 5_000).commit()
    }

    @Test
    fun aQueueClearedFromRecentsIsBackWhileTheAppStillRuns() {
        val ids = songsKept()
        val player = MusicPlayer(app, music, scope)
        run(500)
        assertEquals(ids[1], player.state.value.nowPlaying?.songId)

        player.close(forget = false)
        run(500)
        val back = player.state.value
        assertEquals(ids[1], back.nowPlaying?.songId)
        assertEquals(5_000L, back.positionMs)
        assertTrue(back.restored)
        assertFalse(back.playRequested)

        player.close()
        run(500)
        assertNull("closed for good", player.state.value.nowPlaying)
    }

    @Test
    fun previousOnAQueueThatWaitedBringsTheControlsBack() {
        songsKept()
        app.getSharedPreferences("music_resume", Context.MODE_PRIVATE).edit().putLong("positionMs", 0).commit()
        val player = MusicPlayer(app, music, scope)
        run(500)
        assertNull(shadowOf(app).nextStartedService)
        // Gone meanwhile, so that nothing gets as far as libVLC, which ends a test's process.
        database.clearAllTables()
        player.previous()
        assertNotNull("the notification and background play", shadowOf(app).nextStartedService)
    }

    @Test
    fun aRepeatedQueueOfMissingSongsStops() {
        val player = MusicPlayer(app, music, scope)
        run(100)
        player.cycleRepeat()
        assertEquals(RepeatMode.ALL, player.state.value.repeat)
        player.playSongs(listOf(901, 902, 903, 904))
        run(4_000)
        assertTrue("still trying the others", player.state.value.playRequested)
        runUntil("a stop") { !player.state.value.playRequested }
        assertNotNull(player.state.value.error)
        // Asked again, it tries them all again.
        player.skipTo(0)
        run(3_000)
        assertTrue(player.state.value.playRequested)
    }

<<<<<<< HEAD
    /** An album whose files are gone, played to its end, says nothing about the next one. */
    @Test
    fun aNewQueueStartsItsOwnCountOfMissingSongs() {
        val player = MusicPlayer(app, music, scope)
        run(100)
        playToTheEnd(player, listOf(901, 902, 903, 904))
        player.playSongs(listOf(911, 912, 913, 914))
        assertTrue(triesTheSecond(player))
    }

    /** Tapped in Up Next after the queue ran out, the first song failing again doesn't end it. */
    @Test
    fun aSongPickedByHandStartsTheCountAgain() {
        val player = MusicPlayer(app, music, scope)
        run(100)
        playToTheEnd(player, listOf(901, 902, 903))
        player.skipTo(0)
        assertTrue(triesTheSecond(player))
=======
    /** Paused with the screen off the phone sleeps, and the timer's wait with it. */
    @Test
    fun aSleepTimerThatRanOutWhileThePhoneSleptIsOverWhenTheMusicPlaysAgain() {
        songsKept()
        val player = MusicPlayer(app, music, scope)
        run(500)
        player.setSleepTimer(30)
        run(100)
        ShadowSystemClock.simulateDeepSleep(Duration.ofHours(8))
        assertNotNull(player.state.value.sleep)
        // Gone meanwhile, so that nothing gets as far as libVLC, which ends a test's process.
        database.clearAllTables()
        player.play()
        assertNull("last night's timer", player.state.value.sleep)
    }

    @Test
    fun aSleepTimerStillRunningAfterThePhoneSleptEndsOnTime() {
        songsKept()
        val player = MusicPlayer(app, music, scope)
        run(500)
        player.setSleepTimer(30)
        run(100)
        ShadowSystemClock.simulateDeepSleep(Duration.ofMinutes(25))
        database.clearAllTables()
        player.play()
        assertNotNull(player.state.value.sleep)
        shadowOf(app.mainLooper).idleFor(Duration.ofMinutes(5))
        assertNull("30 minutes are over", player.state.value.sleep)
>>>>>>> hunt-battery
    }
}
