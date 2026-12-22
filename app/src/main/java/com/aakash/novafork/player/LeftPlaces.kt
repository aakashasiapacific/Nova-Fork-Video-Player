package com.aakash.novafork.player

import kotlin.math.abs

/**
 * The places jumped away from in each video, newest first, so a slip on the seek bar (or a look
 * at another scene) can be taken back. Kept while the player runs, per video.
 */
internal class LeftPlaces {
    private val byVideo = HashMap<String, List<Long>>()

    fun of(videoKey: String): List<Long> = byVideo[videoKey].orEmpty()

    /** Playback of [videoKey] jumped from [fromMs] to [toMs]; small steps are not remembered. */
    fun onJump(videoKey: String, fromMs: Long, toMs: Long): List<Long> {
        val before = of(videoKey)
        if (fromMs < MIN_PLACE_MS || abs(toMs - fromMs) < MIN_JUMP_MS) return before
        val after = (listOf(fromMs) + before.filter { abs(it - fromMs) >= SAME_PLACE_MS }).take(MAX_PLACES)
        byVideo[videoKey] = after
        return after
    }

    companion object {
        const val MAX_PLACES = 5

        /** Shorter jumps are steps back and forth around the same scene. */
        const val MIN_JUMP_MS = 30_000L

        /** The very start is always one drag away. */
        private const val MIN_PLACE_MS = 5_000L
        private const val SAME_PLACE_MS = 10_000L
    }
}
