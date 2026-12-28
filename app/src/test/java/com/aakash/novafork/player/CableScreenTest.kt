package com.aakash.novafork.player

import android.app.Activity
import android.hardware.display.DisplayManager
import android.view.Display
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDisplayManager
import org.robolectric.shadows.ShadowLooper.idleMainLooper
import org.robolectric.util.ReflectionHelpers
import org.videolan.libvlc.util.VLCVideoLayout

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CableScreenTest {
    private val opened = Robolectric.buildActivity(Activity::class.java).setup()
    private val activity = opened.get()
    private var layout: VLCVideoLayout? = null
    private val screen = CableScreen(activity) { layout = it }

    @After
    fun close() {
        screen.stop()
        opened.pause().stop().destroy()
    }

    private fun plugIn(): Int {
        val id = ShadowDisplayManager.addDisplay("w1280dp-h720dp-land")
        val display = activity.getSystemService(DisplayManager::class.java).getDisplay(id)
        shadowOf(display).setFlags(Display.FLAG_PRESENTATION)
        ReflectionHelpers.setField(display, "mType", EXTERNAL)
        idleMainLooper()
        return id
    }

    @Test
    fun theVideoMovesToATvAndBack() {
        val tv = plugIn()
        assertNull("not before the player is on screen", layout)
        screen.start()
        assertNotNull(layout)
        assertNotNull(screen.name.value)

        screen.setWanted(false)
        assertNull("the TV mirrors the phone", layout)
        screen.setWanted(true)
        assertNotNull(layout)

        ShadowDisplayManager.removeDisplay(tv)
        idleMainLooper()
        assertNull("unplugged", layout)
        assertNull(screen.name.value)
        screen.stop()
    }

    @Test
    fun aTvPluggedInBeforeTheVideoIsOpenedGetsIt() {
        plugIn()
        // As in onStart: the window is not attached to a screen before onResume.
        val starting = Robolectric.buildActivity(Activity::class.java).create().start()
        var shown: VLCVideoLayout? = null
        val cable = CableScreen(starting.get()) { shown = it }
        cable.start()
        assertNotNull(shown)
        cable.stop()
        starting.stop().destroy()
    }

    private companion object {
        /** Display.TYPE_EXTERNAL, which apps can't name. */
        const val EXTERNAL = 2
    }

    @Test
    fun aTvNamedByItsCableIsATv() {
        assertEquals(listOf("TV", "TV", "TV", "LG OLED"), listOf(null, " ", "HDMI Screen", "LG OLED").map(::screenLabel))
    }
}
