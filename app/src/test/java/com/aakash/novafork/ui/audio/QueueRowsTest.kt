package com.aakash.novafork.ui.audio

import com.aakash.novafork.data.db.SongEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class QueueRowsTest {
    private fun song(id: Long) = SongEntity(
        id = id,
        sourceId = 1,
        uri = "content://song/$id",
        fileName = "$id.mp3",
        folder = "Music",
        title = "Song $id",
        albumKey = "album",
        artistKey = "artist",
    )

    @Test
    fun rowsAfterAHiddenSongKeepTheirRealPlace() {
        // 20 is a clip Shortest Song leaves out of the library: it still plays second.
        val rows = queueRows(listOf(10L, 20L, 30L, 40L), listOf(song(40), song(30), song(10)))
        assertEquals(listOf(10L, 30L, 40L), rows.map { it.song.id })
        assertEquals(listOf(1, 3, 4), rows.map { it.ahead })
    }

    @Test
    fun aSongQueuedTwiceHasTwoRows() {
        val rows = queueRows(listOf(10L, 10L), listOf(song(10)))
        assertEquals(listOf(1, 2), rows.map { it.ahead })
    }
}
