package com.aakash.novafork.music

/** Where audiobooks, podcasts and other long files pick up. */
internal object LongAudio {
    /** Shorter songs always start at the beginning. */
    const val MIN_MS = 20 * 60_000L

    /** Left this close to the end, it was finished. */
    const val END_MS = 30_000L

    /**
     * Where to go on, 0 for the start. [keptMs] is only ever kept for long audio, so it holds when
     * [lengthMs] isn't known before it plays (many podcast feeds don't say).
     */
    fun resumeAt(keptMs: Long, lengthMs: Long?): Long {
        val length = lengthMs?.takeIf { it > 0L }
        return when {
            keptMs <= 0L -> 0L
            length == null -> keptMs
            length < MIN_MS || keptMs >= length - END_MS -> 0L
            else -> keptMs
        }
    }
}
