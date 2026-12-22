package com.aakash.novafork.ui.audio

import com.aakash.novafork.data.db.MusicPlaylistRow
import com.aakash.novafork.data.db.SongEntity
import kotlin.random.Random

/** What the Audio tab can do (implemented by [MusicViewModel]; tests pass a no-op). */
interface AudioActions {
    fun rescan()

    /** Plays [songs] from [index]; with [shuffle] the rest in random order. */
    fun play(songs: List<SongEntity>, index: Int, shuffle: Boolean)
    fun togglePlay()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    fun toggleShuffle()
    fun cycleRepeat()
    fun closePlayer()
    fun showPlaylist(row: MusicPlaylistRow)
    fun closePlaylist()

    /** To the playlist [playlistId], or to a new one named [newName] when it is null. */
    fun addToPlaylist(song: SongEntity, playlistId: Long?, newName: String)
    fun removeFromPlaylist(song: SongEntity)
    fun deletePlaylist(playlistId: Long)

    /** Apple Music's star: adds the song to Favorites, or takes it out. */
    fun toggleFavorite(songId: Long)

    /** Apple Music's Play Next ([next]) / Play Last: queues [songs] without stopping this one. */
    fun enqueue(songs: List<SongEntity>, next: Boolean) = Unit

    /** Plays the song [ahead] places after the current one in Now Playing's queue. */
    fun skipAhead(ahead: Int) = Unit

    /** Up Next dragged into a new order: the song [from] places ahead goes to [to] places ahead. */
    fun moveUpNext(from: Int, to: Int) = Unit

    /** Now Playing's "Clear": the songs queued after the playing one are removed. */
    fun clearUpNext() = Unit

    /** Now Playing's "Save": the playing song and those queued after it become a new playlist. */
    fun saveQueueAsPlaylist() = Unit

    /** Playlists' "New Playlist…": an empty playlist named [name]. */
    fun createPlaylist(name: String) = Unit

    /** Now Playing's sleep timer: minutes from now, -1 for the end of the song, 0 off. */
    fun setSleepTimer(minutes: Int) = Unit
}

/** A Shuffle button: [songs] in random order, the first of them picked at random too. */
internal fun AudioActions.shuffle(songs: List<SongEntity>, random: Random = Random.Default) =
    play(songs, if (songs.isEmpty()) 0 else random.nextInt(songs.size), shuffle = true)
