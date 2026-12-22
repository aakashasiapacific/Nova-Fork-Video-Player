package com.aakash.novafork.player

import kotlin.math.abs
import kotlin.math.min

/**
 * The gap between asking libVLC to seek and its clock getting there: until then the clock still
 * says the old place (0:00 right after a resume), over a network for a second or more. Meanwhile
 * the position is the target. The first time reported near it, or any one [SETTLE_MS] later,
 * hands over to the clock again, so a seek that never lands can't hold the position.
 */
internal class SeekTracker {
    private var targetMs: Long? = null
    private var tolerance = 0L
    private var askedAt = 0L

    /** A seek hasn't landed yet. */
    val pending: Boolean get() = targetMs != null

    fun onSeek(targetMs: Long, fromMs: Long, nowMs: Long) {
        this.targetMs = targetMs
        // Closer to the target than to where it came from, or the old time would pass for the new one.
        tolerance = min(LANDED_MS, abs(targetMs - fromMs) / 2)
        askedAt = nowMs
    }

    /** The clock's next time. True when the seek is over with it. */
    fun onTime(timeMs: Long, nowMs: Long): Boolean {
        val target = targetMs ?: return false
        if (abs(timeMs - target) > tolerance && nowMs - askedAt < SETTLE_MS) return false
        targetMs = null
        return true
    }

    /** Where playback is when the clock says [clockMs]. */
    fun position(clockMs: Long): Long = targetMs ?: clockMs

    fun clear() {
        targetMs = null
    }

    private companion object {
        /** A seek may land this far off: on the nearest whole picture. */
        const val LANDED_MS = 5_000L
        const val SETTLE_MS = 3_000L
    }
}
