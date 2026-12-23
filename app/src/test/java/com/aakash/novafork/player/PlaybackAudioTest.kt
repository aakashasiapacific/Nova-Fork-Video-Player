package com.aakash.novafork.player

import android.app.Application
import android.content.Context
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PlaybackAudioTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val system: ShadowAudioManager = shadowOf(context.getSystemService(AudioManager::class.java))
    private val lost = ArrayList<Boolean>()
    private var ducked = false
    private val audio = PlaybackAudio(
        context,
        object : PlaybackAudio.Listener {
            override fun onFocusLost(transient: Boolean) {
                lost += transient
            }

            override fun onFocusRegained() = Unit
            override fun onDuck(ducked: Boolean) {
                this@PlaybackAudioTest.ducked = ducked
            }

            override fun onBecomingNoisy() = Unit
        },
    )

    private fun lastRequest() = system.lastAudioFocusRequest

    @Test
    fun playingDuringAnotherAppsSoundAsksForTheSoundAgain() {
        audio.requestFocus()
        val first = lastRequest()
        assertNotNull(first)
        audio.requestFocus()
        assertEquals("held already", first, lastRequest())

        first.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertEquals(listOf(true), lost)
        system.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        audio.requestFocus()
        system.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        assertEquals("asked again", true, first !== lastRequest())
    }

    @Test
    fun aLossAfterTurningDownLeavesTheVolumeFull() {
        for (loss in listOf(AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)) {
            audio.requestFocus()
            val request = lastRequest()
            request.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
            assertEquals(true, ducked)
            request.listener.onAudioFocusChange(loss)
            // Played again by hand, nobody else would turn it back up.
            assertEquals(false, ducked)
        }
    }

    @Test
    fun lettingGoAlwaysReachesAndroid() {
        audio.requestFocus()
        lastRequest().listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertNull(system.lastAbandonedAudioFocusRequest)
        audio.release()
        assertNotNull(system.lastAbandonedAudioFocusRequest)
    }

    /** The video player is used again for the next video, which would otherwise start quietly. */
    @Test
    fun lettingGoWhileTurnedDownLeavesTheVolumeFull() {
        audio.requestFocus()
        lastRequest().listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertEquals(true, ducked)
        audio.release()
        assertEquals(false, ducked)
    }
}
