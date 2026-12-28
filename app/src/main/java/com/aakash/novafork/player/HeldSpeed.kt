package com.aakash.novafork.player

/**
 * 2× for as long as a finger holds the video. Kept apart from the [chosen] speed, which it goes
 * back to when the finger lifts or when the video leaves the full screen under it (Pop-Up Play,
 * another app): the screen is gone then, and nobody is left to say that the finger lifted.
 */
internal class HeldSpeed(private val chosen: () -> Float, private val setRate: (Float) -> Unit) {
    var on = false
        private set

    fun hold(on: Boolean) {
        if (on == this.on) return
        this.on = on
        setRate(if (on) RATE else chosen())
    }

    companion object {
        const val RATE = 2f
    }
}
