package com.aakash.novafork

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.snapshots.Snapshot
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.ui.AppLock
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** Lock Nova Fork: when it covers the app, and that it can never lock the owner out. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AppLockTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var clock = 1_000_000L
    private var secure = true
    private val opened = ArrayList<ActivityController<ComponentActivity>>()
    private val canAskBefore = AppLock.canAsk
    private val nowBefore = AppLock.now

    @Before
    fun prepare() {
        AppLock.canAsk = { secure }
        AppLock.now = { clock }
    }

    @After
    fun leaveNothingBehind() {
        AppLock.turn(false)
        opened.filterNot { it.get().isDestroyed }.forEach { it.destroy() }
        app.unregisterActivityLifecycleCallbacks(AppLock)
        AppLock.canAsk = canAskBefore
        AppLock.now = nowBefore
        // The lock's state outlives this test, and with its main loop gone nobody would hear of the
        // last changes: the next Compose test would wait for that forever.
        Snapshot.sendApplyNotifications()
    }

    private fun start(on: Boolean) {
        app.getSharedPreferences(AppLock.PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", on).commit()
        AppLock.install(app)
    }

    private fun open() = Robolectric.buildActivity(ComponentActivity::class.java).setup().also { opened += it }

    private fun covered() = ShadowDialog.getLatestDialog()?.isShowing == true

    @Test
    fun offByDefaultNothingIsAsked() {
        AppLock.install(app)
        val activity = open()
        clock += 10 * AppLock.AWAY_MS
        activity.pause().stop().restart().resume()
        assertFalse(AppLock.locked)
        assertNull(ShadowDialog.getLatestDialog())
    }

    @Test
    fun asksAtTheStartAndAfterAWhileAwayOnly() {
        start(on = true)
        val activity = open()
        assertTrue(AppLock.locked)
        assertTrue(covered())
        AppLock.unlock()
        assertFalse(covered())

        // However long the app is in use, it is not asked again; nor after a short look elsewhere.
        clock += 10 * AppLock.AWAY_MS
        activity.pause().stop()
        clock += AppLock.AWAY_MS - 1
        activity.restart().resume()
        assertFalse(covered())

        activity.pause().stop()
        clock += AppLock.AWAY_MS
        activity.restart()
        assertTrue("locked", AppLock.locked)
        assertTrue("covered before it is drawn", covered())
        // Going away and back while locked does not open it.
        activity.resume().pause().stop().restart().resume()
        assertTrue(covered())
    }

    @Test
    fun movingBetweenTheAppsPagesIsNotLeavingIt() {
        start(on = true)
        val library = open()
        AppLock.unlock()
        library.pause()
        val player = open()
        library.stop()
        clock += 10 * AppLock.AWAY_MS
        player.pause()
        library.restart().resume()
        assertFalse(covered())
    }

    /** The small window goes on uncovered while the app is away; opened to the full page, it is asked for. */
    @Test
    fun pictureInPictureCarriesOnUntilItIsOpened() {
        start(on = true)
        val player = Robolectric.buildActivity(SmallWindowActivity::class.java).setup()
        AppLock.unlock()
        player.get().small = true
        player.get().onPictureInPictureModeChanged(true, Configuration())
        player.pause()
        clock += AppLock.AWAY_MS
        player.stop().restart()
        assertFalse(covered())
        player.get().small = false
        player.get().onPictureInPictureModeChanged(false, Configuration())
        assertTrue(covered())
        player.destroy()
    }

    @Test
    fun withoutAScreenLockTheAppAlwaysOpens() {
        secure = false
        start(on = true)
        val activity = open()
        assertFalse(AppLock.locked)
        assertNull(ShadowDialog.getLatestDialog())

        // The screen lock was removed while the app was locked: it opens on the way back.
        secure = true
        activity.pause().stop()
        clock += AppLock.AWAY_MS
        activity.restart().resume()
        assertTrue(covered())
        secure = false
        activity.pause().stop().restart().resume()
        assertFalse(covered())
    }

    @Test
    fun aClosedPageLeavesNoCoverBehind() {
        start(on = true)
        val activity = open()
        assertTrue(covered())
        activity.pause().stop().destroy()
        assertFalse(covered())
    }

    /** The switch is on this device only: in no backup file and none of Android's own. */
    @Test
    fun theSwitchIsNotInAnyBackup() {
        assertFalse(AppLock.PREFS == com.aakash.novafork.data.backup.SettingsBackup.PREFS_NAME)
        val file = "path=\"${AppLock.PREFS}.xml\""
        val res = listOf("src/main/res", "app/src/main/res").map(::File).first { it.isDirectory }
        assertEquals(1, res.resolve("xml/backup_rules.xml").readText().split(file).size - 1)
        assertEquals(2, res.resolve("xml/data_extraction_rules.xml").readText().split(file).size - 1)
        // Android 9 to 11 copy only what is listed.
        assertFalse(res.resolve("xml-v28/backup_rules.xml").readText().contains(file))
    }
}

/** Robolectric can't end picture-in-picture: this one is told whether it is in it. */
class SmallWindowActivity : ComponentActivity() {
    var small = false

    override fun isInPictureInPictureMode(): Boolean = small
}
