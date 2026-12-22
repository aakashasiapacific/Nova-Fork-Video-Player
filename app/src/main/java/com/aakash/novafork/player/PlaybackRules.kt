package com.aakash.novafork.player

import kotlin.math.abs
import kotlin.math.max

/** The player's decisions that need nothing but numbers. */
internal object PlaybackRules {
    /** What libVLC calls the end may be this far from the reported length and still be the end. */
    private const val END_SLACK_MS = 30_000L
    private const val END_SLACK_PERCENT = 3

    /** Two early ends this close together: the file really stops there. */
    private const val SAME_PLACE_MS = 15_000L

    /** A length that moves by more than this is an estimate (some streams), not a length. */
    private const val LENGTH_DRIFT_MS = 5_000L

    /**
     * Whether an "end reached" at [positionMs] is a connection that broke rather than the end.
     * libVLC reads a network file until a read brings nothing, which a lost server does as well.
     * Never for a file on the device, a live stream, or a length that isn't known for sure; nor
     * when the video ended early at the same place before ([lastEarlyEndMs]): a cut-off file.
     */
    fun endedEarly(
        network: Boolean,
        seekable: Boolean,
        lengthSteady: Boolean,
        durationMs: Long,
        positionMs: Long,
        lastEarlyEndMs: Long?,
    ): Boolean {
        if (!network || !seekable || !lengthSteady || durationMs <= 0L || positionMs <= 0L) return false
        if (durationMs - positionMs <= max(END_SLACK_MS, durationMs * END_SLACK_PERCENT / 100)) return false
        return lastEarlyEndMs == null || abs(positionMs - lastEarlyEndMs) > SAME_PLACE_MS
    }

    /** False when a length already known ([before]) changes by more than rounding. */
    fun lengthHolds(before: Long, now: Long): Boolean = before <= 0L || abs(now - before) <= max(LENGTH_DRIFT_MS, before / 100)
}
