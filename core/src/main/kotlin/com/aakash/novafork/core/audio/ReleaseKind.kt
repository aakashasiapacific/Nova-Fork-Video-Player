package com.aakash.novafork.core.audio

/** Which shelf of an artist's page a release belongs on, by Apple Music's own rules. */
object ReleaseKind {
    private const val HALF_HOUR_MS = 30 * 60_000L
    private const val LONG_TRACK_MS = 10 * 60_000L

    /**
     * A single or an EP rather than an album: named so (" - Single", " - EP", "… EP"), or up to six
     * songs lasting under half an hour, none of them ten minutes long. [songs] is how many the library
     * has of it and [lastTrack] the highest track number, as an album may be there only in part.
     * One of unknown length counts as an album unless its name says otherwise.
     */
    fun isSingleOrEp(title: String, durationsMs: List<Long?>, lastTrack: Int?): Boolean {
        val name = MusicKeys.normalize(title).trimEnd(')', ']')
        if (name.endsWith(" - single") || name.endsWith(" - ep") || name.endsWith(" ep") || name.endsWith("(ep") || name.endsWith("(single")) return true
        if (MusicKeys.normalize(MusicKeys.UNKNOWN_ALBUM) == name) return false
        val songs = maxOf(durationsMs.size, lastTrack ?: 0)
        if (songs == 0 || songs > 6) return false
        val known = durationsMs.filterNotNull()
        if (known.size < durationsMs.size) return false
        return known.sum() < HALF_HOUR_MS && known.none { it >= LONG_TRACK_MS }
    }
}
