package com.aakash.novafork.player

/**
 * Files that end or fail without having played at all, one after another: with repeat on, a damaged
 * file (or a whole queue that is gone) would otherwise be opened again and again for ever.
 */
internal class SilentRuns {
    private var played = false
    private var inRow = 0

    /** Something was picked by hand: what failed before it says nothing about it. */
    fun reset() {
        inRow = 0
    }

    /** A file is being opened. */
    fun onStart() {
        played = false
    }

    /** It really plays: its clock moves. */
    fun onPlayed() {
        played = true
        inRow = 0
    }

    /** It ended or failed. True when it is time to stop: everything in the queue of [queueSize] was tried. */
    fun giveUp(queueSize: Int): Boolean {
        if (played) return false
        inRow++
        if (inRow < maxOf(queueSize, MIN_TRIES)) return false
        inRow = 0
        return true
    }

    private companion object {
        /** A single file gets another chance or two: a very short sound can end before its clock moves. */
        const val MIN_TRIES = 3
    }
}
