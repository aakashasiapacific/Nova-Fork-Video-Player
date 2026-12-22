package com.aakash.novafork.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.activity.addCallback
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import com.aakash.novafork.ui.common.DeviceAuth
import com.aakash.novafork.ui.theme.NovaTheme

/**
 * Preferences › Appearance › Lock Nova Fork: the app opens only after the fingerprint or screen lock.
 * Asked when the app starts and once no page of it was in use for [AWAY_MS]. It works from outside
 * the screens (activity callbacks), so the library and the player are both covered and neither is
 * paused by it: sound, and a video in picture-in-picture, carry on.
 *
 * The switch is kept in a file of its own that no backup carries, and it only counts while the
 * device has a screen lock, so neither a restore on another phone nor removing the screen lock can
 * lock the owner out.
 */
internal object AppLock : Application.ActivityLifecycleCallbacks {
    /** The switch, on this device. */
    var enabled by mutableStateOf(false)
        private set

    /** Nothing of the app may show until the person is confirmed. */
    var locked by mutableStateOf(false)
        private set

    private lateinit var app: Application

    /** Every live activity, with what covers it while the app is locked. */
    private val covers = HashMap<Activity, Cover?>()

    /** The activities in front (resumed and not a picture-in-picture window). */
    private val inUse = HashSet<Activity>()

    /** When the last of them left the front. */
    private var leftAt = 0L

    /** Whether the device can ask for its owner, and the clock: tests set their own. */
    internal var canAsk: (Context) -> Boolean = DeviceAuth::available
    internal var now: () -> Long = SystemClock::elapsedRealtime

    fun install(application: Application) {
        app = application
        enabled = prefs().getBoolean(KEY_ENABLED, false)
        locked = enabled && canAsk(app)
        application.registerActivityLifecycleCallbacks(this)
    }

    /** The switch in Preferences. Whoever turns it was just confirmed or is in the app already. */
    fun turn(on: Boolean) {
        prefs().edit().putBoolean(KEY_ENABLED, on).apply()
        enabled = on
        if (!on) unlock()
        covers.keys.forEach(::hideFromRecents)
    }

    fun unlock() {
        locked = false
        leftAt = now()
        covers.keys.toList().forEach(::cover)
    }

    private fun prefs() = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** An activity is coming to the front: locks after a while away, and never without a screen lock. */
    private fun check() {
        if (!enabled) return
        val away = inUse.isEmpty() && now() - leftAt >= AWAY_MS
        if (locked || away) {
            val lock = canAsk(app)
            if (lock != locked) {
                locked = lock
                covers.keys.toList().forEach(::cover)
            }
        }
    }

    /** Covers [activity] while locked and uncovers it after; a picture-in-picture window stays as it is. */
    private fun cover(activity: Activity) {
        if (activity !in covers) return
        val cover = covers[activity]
        val wanted = locked && !activity.isInPictureInPictureMode && !activity.isFinishing
        if (wanted && cover == null && activity is ComponentActivity) {
            // Not before its window can hold a dialog, and not for one out of sight.
            if (activity.lifecycle.currentState.isAtLeast(Lifecycle.State.CREATED)) covers[activity] = Cover(activity)
        } else if (!wanted && cover != null) {
            covers[activity] = null
            cover.remove()
        }
    }

    /** Keeps the app's picture out of the recent apps while the lock is on. */
    private fun hideFromRecents(activity: Activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.setRecentsScreenshotEnabled(!enabled)
        } else if (enabled) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun entered(activity: Activity) {
        if (!activity.isInPictureInPictureMode) inUse += activity
    }

    private fun left(activity: Activity) {
        if (inUse.remove(activity) && inUse.isEmpty()) leftAt = now()
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        covers[activity] = null
        if (enabled) hideFromRecents(activity)
        (activity as? ComponentActivity)?.addOnPictureInPictureModeChangedListener { info ->
            if (info.isInPictureInPictureMode) {
                left(activity)
            } else {
                // The small window opens to the full page, which is the app again.
                check()
                if (activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) inUse += activity
            }
            cover(activity)
        }
    }

    override fun onActivityStarted(activity: Activity) {
        check()
        cover(activity)
    }

    override fun onActivityResumed(activity: Activity) {
        check()
        cover(activity)
        entered(activity)
    }

    override fun onActivityPaused(activity: Activity) = left(activity)

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) {
        left(activity)
        covers.remove(activity)?.remove()
    }

    /**
     * What hides an activity: a black sheet over its own window, and the lock page in a window of
     * its own above it, which also covers its menus and dialogs and takes every touch and key.
     */
    private class Cover(activity: ComponentActivity) {
        private val sheet = View(activity).apply { setBackgroundColor(Color.BLACK) }

        private val page = ComponentDialog(activity, android.R.style.Theme_Black_NoTitleBar).apply {
            setCancelable(false)
            // Back leaves the app, as from its first page.
            onBackPressedDispatcher.addCallback(this) { activity.moveTaskToBack(true) }
            setContentView(ComposeView(context).apply { setContent { NovaTheme { AppLockPage(activity.lifecycle, onUnlocked = AppLock::unlock) } } })
            window?.let { window ->
                WindowCompat.setDecorFitsSystemWindows(window, false)
                window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                window.setWindowAnimations(0)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    window.attributes = window.attributes.apply {
                        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
            }
        }

        init {
            activity.window.addContentView(
                sheet,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
            )
            page.show()
        }

        fun remove() {
            page.dismiss()
            (sheet.parent as? ViewGroup)?.removeView(sheet)
        }
    }

    /** Away for this long, and the app asks again. */
    internal const val AWAY_MS = 60_000L
    internal const val PREFS = "app_lock"
    private const val KEY_ENABLED = "enabled"
}
