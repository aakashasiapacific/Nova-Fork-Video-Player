package com.aakash.novafork.data.music

import com.aakash.novafork.core.audio.MusicKeys
import com.aakash.novafork.data.db.SongEntity
import kotlin.math.abs

/** The owner's choices about the music library, kept as lines of text in the settings (unit-tested). */
object MusicPicks {
    fun lines(text: String): List<String> = text.split('\n').filter { it.isNotBlank() }

    /** [key] put first in the list, or taken out when it was there. */
    fun toggled(text: String, key: String): String {
        val now = lines(text)
        return (if (key in now) now - key else listOf(key) + now).joinToString("\n")
    }

    // Folders left out of Music

    /** [song] lies in one of [folders] or in a folder inside it. */
    fun isLeftOut(song: SongEntity, folders: Collection<String>): Boolean {
        if (folders.isEmpty()) return false
        val folder = song.folder.trim().trim('/')
        return folders.any { folder == it || folder.startsWith("$it/") }
    }

    // Lyrics timing, by the song's name so it travels in a backup

    private fun lyricsKey(title: String, artist: String?): String =
        MusicKeys.normalize(artist.orEmpty()) + "|" + MusicKeys.normalize(title)

    fun lyricsShift(text: String, song: SongEntity): Long {
        val key = lyricsKey(song.title, song.artist)
        return lines(text).firstOrNull { it.substringAfter('\t') == key }?.substringBefore('\t')?.toLongOrNull() ?: 0L
    }

    fun withLyricsShift(text: String, song: SongEntity, shiftMs: Long): String {
        val key = lyricsKey(song.title, song.artist)
        val others = lines(text).filter { it.substringAfter('\t') != key }
        return (if (shiftMs == 0L) others else others + "$shiftMs\t$key").joinToString("\n")
    }

    // The same song more than once

    private const val SAME_LENGTH_MS = 3_000L

    /** Songs there more than once: same title and artist, and within three seconds of the same length. Best file first. */
    fun duplicates(songs: List<SongEntity>): List<List<SongEntity>> =
        songs.groupBy { MusicKeys.normalize(it.title) to MusicKeys.normalize(it.artist.orEmpty()) }
            .values
            .filter { it.size > 1 }
            .flatMap(::sameLength)
            .filter { it.size > 1 }
            .map { copies -> copies.sortedWith(compareByDescending<SongEntity> { it.sizeBytes ?: 0L }.thenBy { it.id }) }
            .sortedBy { MusicKeys.sortKey(it.first().title) }

    private fun sameLength(songs: List<SongEntity>): List<List<SongEntity>> {
        val groups = ArrayList<MutableList<SongEntity>>()
        for (song in songs.sortedBy { it.durationMs ?: 0L }) {
            // Measured against the group's first song, so a chain of small steps doesn't join a live version.
            val group = groups.lastOrNull()?.takeIf { abs((it.first().durationMs ?: 0L) - (song.durationMs ?: 0L)) <= SAME_LENGTH_MS }
            if (group != null) group += song else groups += mutableListOf(song)
        }
        return groups
    }
}
