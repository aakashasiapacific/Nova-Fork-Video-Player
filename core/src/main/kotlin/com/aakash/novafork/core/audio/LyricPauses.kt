package com.aakash.novafork.core.audio

/** Lyrics made ready to show: the music's pauses marked, and the owner's own timing added. */
object LyricPauses {
    /** A wait shorter than this between two lines gets no dots. */
    const val MIN_PAUSE_MS = 7_000L

    /** Sung at about this pace, plus a breath, when a line doesn't say where it ends. */
    private const val MS_PER_CHAR = 90L
    private const val BREATH_MS = 1_500L
    private const val SHORTEST_LINE_MS = 3_000L

    /**
     * [lyrics] with a [LyricLine.pause] line wherever nobody sings for a while: before the first
     * line, where the file has an empty line, or after a line that must be over long before the
     * next one. Empty lines too short for a pause go. Lyrics without times stay as they are.
     */
    fun mark(lyrics: Lyrics): Lyrics {
        if (!lyrics.synced) return lyrics
        val out = ArrayList<LyricLine>(lyrics.lines.size + 4)
        val sung = lyrics.lines
        val firstAt = sung.firstOrNull { it.text.isNotEmpty() }?.timeMs ?: return lyrics
        if (firstAt >= MIN_PAUSE_MS) out += LyricLine(0L, "", pause = true)
        sung.forEachIndexed { index, line ->
            val start = line.timeMs ?: return@forEachIndexed
            val next = sung.drop(index + 1).firstOrNull { it.text.isNotEmpty() }?.timeMs
            if (line.text.isEmpty()) {
                if (start < firstAt || out.lastOrNull()?.pause == true) return@forEachIndexed
                // The music playing out after the last line gets none: nothing comes back in.
                if (next != null && next - start >= MIN_PAUSE_MS) out += LyricLine(start, "", pause = true)
                return@forEachIndexed
            }
            out += line
            val following = sung.getOrNull(index + 1)?.timeMs ?: return@forEachIndexed
            if (sung[index + 1].text.isEmpty() || next == null) return@forEachIndexed
            val end = line.words.lastOrNull()?.let { it.timeMs + BREATH_MS }
                ?: (start + maxOf(line.text.length * MS_PER_CHAR + BREATH_MS, SHORTEST_LINE_MS))
            if (following - end >= MIN_PAUSE_MS) out += LyricLine(end, "", pause = true)
        }
        return lyrics.copy(lines = out)
    }

    /** [lyrics] shown [byMs] later (negative: sooner), words and all; never before the song starts. */
    fun shift(lyrics: Lyrics, byMs: Long): Lyrics {
        if (byMs == 0L || !lyrics.synced) return lyrics
        fun moved(timeMs: Long) = (timeMs + byMs).coerceAtLeast(0L)
        return lyrics.copy(
            lines = lyrics.lines.map { line ->
                line.copy(timeMs = line.timeMs?.let(::moved), words = line.words.map { it.copy(timeMs = moved(it.timeMs)) })
            },
        )
    }
}
