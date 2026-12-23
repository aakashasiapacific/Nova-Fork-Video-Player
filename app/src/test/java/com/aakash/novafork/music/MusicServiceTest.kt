package com.aakash.novafork.music

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.NovaApp
import com.aakash.novafork.download.DownloadService
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPowerManager

/** The music's service around the player. The songs queued don't exist, so nothing reaches libVLC. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MusicServiceTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val player = NovaApp.graph(app).musicPlayer
    private var service: ServiceController<MusicService>? = null

    @After
    fun close() {
        player.close()
        run(100)
        service?.destroy()
    }

    private fun run(ms: Long) {
        repeat((ms / 50).toInt()) {
            Thread.sleep(5)
            shadowOf(app.mainLooper).idleFor(Duration.ofMillis(50))
        }
    }

    /** The songs are looked up on other threads: waits for [condition] rather than for a time. */
    private fun waitFor(what: String, condition: () -> Boolean) {
        val until = System.currentTimeMillis() + 20_000
        while (!condition()) {
            if (System.currentTimeMillis() > until) throw AssertionError("Never: $what (${player.state.value})")
            shadowOf(app.mainLooper).idle()
            Thread.sleep(5)
        }
        shadowOf(app.mainLooper).idle()
    }

    private fun waitForFailedSong() = waitFor("a song that failed") { player.state.value.run { error != null && playRequested } }

    /** A queue of songs no longer in the library: each fails, and the next is tried a moment later. */
    private fun playMissingSongs(): MusicService {
        ShadowPowerManager.reset()
        player.playSongs((901L..912L).toList())
        val started = Robolectric.buildService(MusicService::class.java).create().startCommand(0, 1)
        service = started
        waitForFailedSong()
        return started.get()
    }

    private fun isAwake(): Boolean = ShadowPowerManager.getLatestWakeLock()?.isHeld == true

    /** With the screen off nothing else keeps the phone awake until the next song plays. */
    @Test
    fun thePhoneStaysAwakeUntilTheNextSongPlaysButNotWhilePaused() {
        playMissingSongs()
        assertTrue("awake", isAwake())

        player.pause()
        run(100)
        assertFalse("paused", isAwake())

        player.next()
        waitForFailedSong()
        assertTrue("awake again", isAwake())
        player.close()
        run(100)
        assertFalse("closed", isAwake())
    }

    @Test
    fun clearedFromRecentsNothingKeepsThePhoneAwake() {
        val running = playMissingSongs()
        assertTrue("awake", isAwake())
        running.onTaskRemoved(null)
        assertFalse(isAwake())
    }

    /** Android keeps one notification per number: with a shared one, each update replaced the other's. */
    @Test
    fun theSleepTimersNotificationIsNotTheDownloads() {
        val ids = listOf(MusicService.NOTIFICATION_ID, MusicService.SLEEP_NOTIFICATION_ID, DownloadService.NOTIFICATION_ID)
        assertEquals(ids, ids.distinct())
    }
}
