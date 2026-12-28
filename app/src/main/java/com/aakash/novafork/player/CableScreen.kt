package com.aakash.novafork.player

import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.videolan.libvlc.util.VLCVideoLayout

/**
 * A TV or monitor on a cable (or Smart View): the video alone fills it, and [activity]'s screen
 * keeps the controls. Android would otherwise show the phone's whole screen there, controls and
 * all. [start] and [stop] go with the activity being on screen.
 *
 * [onLayout] gets the layout the video is drawn in while such a screen is there, null once it's gone.
 */
internal class CableScreen(
    private val activity: Activity,
    private val onLayout: (VLCVideoLayout?) -> Unit,
) : DisplayManager.DisplayListener {
    private val displays = activity.getSystemService(DisplayManager::class.java)
    private var shown: VideoOnly? = null
    private var started = false
    private var wanted = true

    private val _name = MutableStateFlow<String?>(null)

    /** What the screen the video is on calls itself, or null while the video is here. */
    val name: StateFlow<String?> = _name

    fun start() {
        if (started) return
        started = true
        displays?.registerDisplayListener(this, Handler(Looper.getMainLooper()))
        refresh()
    }

    fun stop() {
        if (!started) return
        started = false
        displays?.unregisterDisplayListener(this)
        refresh()
    }

    /** Off: the TV mirrors the phone, as Android does by itself. */
    fun setWanted(on: Boolean) {
        if (wanted == on) return
        wanted = on
        refresh()
    }

    override fun onDisplayAdded(displayId: Int) = refresh()
    override fun onDisplayRemoved(displayId: Int) = refresh()
    override fun onDisplayChanged(displayId: Int) = Unit

    private fun refresh() {
        val target = if (started && wanted && !activity.isFinishing) target() else null
        val current = shown
        if (current != null && current.display.displayId == target?.displayId && current.isShowing) return
        if (current != null) {
            shown = null
            // The video leaves its surface before the window goes.
            _name.value = null
            onLayout(null)
            current.setOnDismissListener(null)
            current.dismiss()
        }
        if (target == null) return
        val next = VideoOnly(activity, target)
        try {
            next.show()
        } catch (e: WindowManager.InvalidDisplayException) {
            // Unplugged in the meantime.
            Log.w(TAG, "The screen went away", e)
            return
        }
        // Android closes it by itself when the screen is unplugged.
        next.setOnDismissListener { if (shown === next) refresh() }
        shown = next
        PlayerDiagnostics.record("video on a second screen")
        _name.value = screenLabel(target.name)
        onLayout(next.layout)
    }

    /** Only from the phone's own screen: with DeX the player is on the TV already. */
    private fun target(): Display? {
        // Asked of the activity: its window belongs to no screen yet while it starts.
        @Suppress("DEPRECATION")
        val here = activity.windowManager.defaultDisplay ?: return null
        if (here.displayId != Display.DEFAULT_DISPLAY) return null
        return displays?.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
            ?.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY && it.state != Display.STATE_OFF }
    }

    private class VideoOnly(context: Context, display: Display) : Presentation(context, display) {
        val layout = VLCVideoLayout(this.context)

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setCancelable(false)
            window?.apply {
                addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_FULLSCREEN)
                setBackgroundDrawableResource(android.R.color.black)
            }
            val match = ViewGroup.LayoutParams.MATCH_PARENT
            setContentView(
                FrameLayout(context).apply {
                    setBackgroundColor(Color.BLACK)
                    addView(layout, FrameLayout.LayoutParams(match, match, Gravity.CENTER))
                },
            )
        }
    }

    private companion object {
        const val TAG = "CableScreen"
    }
}

/** Many TVs on a cable are only known to Android as "HDMI Screen" and the like, or nothing. */
internal fun screenLabel(name: String?): String {
    val known = name?.trim().orEmpty()
    return if (known.isEmpty() || known.contains("hdmi", ignoreCase = true) || known.contains("built-in", ignoreCase = true)) "TV" else known
}
