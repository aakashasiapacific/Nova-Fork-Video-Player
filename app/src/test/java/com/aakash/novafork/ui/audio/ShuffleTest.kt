package com.aakash.novafork.ui.audio

import com.aakash.novafork.data.db.MusicPlaylistRow
import com.aakash.novafork.data.db.SongEntity
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShuffleTest {
    private val songs = (1L..5L).map {
        SongEntity(id = it, sourceId = 1, uri = "u$it", fileName = "$it.mp3", folder = "", title = "$it", albumKey = "a", artistKey = "b")
    }

    @Test
    fun aShuffleStartsWithAnyOfTheSongs() {
        val actions = Recorder()
        repeat(200) { actions.shuffle(songs, Random(it)) }
        assertEquals(songs.indices.toSet(), actions.starts.toSet())
        assertTrue(actions.shuffled)
    }

    @Test
    fun anEmptyListIsHarmless() {
        val actions = Recorder()
        actions.shuffle(emptyList())
        assertEquals(listOf(0), actions.starts)
    }

    private class Recorder : AudioActions {
        val starts = ArrayList<Int>()
        var shuffled = true

        override fun play(songs: List<SongEntity>, index: Int, shuffle: Boolean) {
            starts += index
            shuffled = shuffled && shuffle
        }

        override fun rescan() = Unit
        override fun togglePlay() = Unit
        override fun next() = Unit
        override fun previous() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun toggleShuffle() = Unit
        override fun cycleRepeat() = Unit
        override fun closePlayer() = Unit
        override fun showPlaylist(row: MusicPlaylistRow) = Unit
        override fun closePlaylist() = Unit
        override fun addToPlaylist(song: SongEntity, playlistId: Long?, newName: String) = Unit
        override fun removeFromPlaylist(song: SongEntity) = Unit
        override fun deletePlaylist(playlistId: Long) = Unit
        override fun toggleFavorite(songId: Long) = Unit
    }
}
