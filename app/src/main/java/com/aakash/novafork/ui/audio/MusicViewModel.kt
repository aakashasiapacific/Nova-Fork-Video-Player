package com.aakash.novafork.ui.audio

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aakash.novafork.NovaApp
import com.aakash.novafork.core.audio.PodcastFeed
import com.aakash.novafork.data.Settings
import com.aakash.novafork.data.StoragePermissions
import com.aakash.novafork.data.db.MusicPlaylistRow
import com.aakash.novafork.data.db.SongEntity
import com.aakash.novafork.data.music.MusicLibraryData
import com.aakash.novafork.data.music.MusicPicks
import com.aakash.novafork.data.music.MusicScanState
import com.aakash.novafork.data.music.PodcastShow
import com.aakash.novafork.data.music.RadioStation
import com.aakash.novafork.data.music.WebAudio
import com.aakash.novafork.music.MusicPlayerState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A playlist opened on the Audio tab, with its songs. */
data class OpenPlaylist(val id: Long, val name: String, val songs: List<SongEntity>)

/**
 * The temporary Audio tab's state and actions: the music library, the scan, playlists and the
 * player. The Apple Music-style screens will replace the screen; this stays as their source.
 */
class MusicViewModel(app: Application) : AndroidViewModel(app), AudioActions {
    private val graph = NovaApp.graph(app)
    private val music = graph.music
    private val player = graph.musicPlayer

    val library: StateFlow<MusicLibraryData> =
        music.observeLibrary().stateIn(viewModelScope, SharingStarted.Eagerly, MusicLibraryData())
    val scan: StateFlow<MusicScanState> = music.scanState
    val playlists: StateFlow<List<MusicPlaylistRow>> =
        music.observePlaylists().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    /**
     * The player without its position, which changes several times a second and would redraw every
     * page with it: its positionMs is left at 0 here and read from [position] where it shows.
     */
    val playerState: StateFlow<MusicPlayerState> =
        player.state.map { it.copy(positionMs = 0) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, player.state.value.copy(positionMs = 0))

    /** Where the playing song is, in ms. */
    val position: StateFlow<Long> =
        player.state.map { it.positionMs }.stateIn(viewModelScope, SharingStarted.Eagerly, player.state.value.positionMs)

    /** The app's settings: Now Playing's equaliser reads and changes them. */
    val settings: StateFlow<Settings> = graph.settings.settings

    fun updateSettings(transform: (Settings) -> Settings) = graph.settings.update(transform)

    /** Starred song ids, most recently starred first. */
    val favorites: StateFlow<List<Long>> =
        music.observeFavorites().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _hasAccess = MutableStateFlow(StoragePermissions.hasAudioAccess(app))
    val hasAccess: StateFlow<Boolean> = _hasAccess.asStateFlow()

    private val _openPlaylist = MutableStateFlow<OpenPlaylist?>(null)
    val openPlaylist: StateFlow<OpenPlaylist?> = _openPlaylist.asStateFlow()

    val permission: String get() = StoragePermissions.audioPermission()

    /** A page of the Audio tab asked for from elsewhere (Now Playing's Go to Album); null once shown. */
    private val _pageRequest = MutableStateFlow<String?>(null)
    val pageRequest: StateFlow<String?> = _pageRequest.asStateFlow()

    fun requestPage(page: String) {
        _openPlaylist.value = null
        _pageRequest.value = page
    }

    fun pageRequestHandled() {
        _pageRequest.value = null
    }

    /** After a permission prompt and when the app comes back: rescans once access was granted. */
    fun onAccessChecked() {
        val granted = StoragePermissions.hasAudioAccess(getApplication())
        val gained = granted && !_hasAccess.value
        _hasAccess.value = granted
        if (gained) music.rescanInBackground()
    }

    private val web = graph.webAudio

    /** Radio and podcasts played or queued lately, by id: Up Next shows them among the songs. */
    val webSongs: StateFlow<Map<Long, SongEntity>> = web.songs

    val extras: StateFlow<AudioExtras> = combine(graph.settings.settings, web.played) { s, played ->
        AudioExtras(
            albums = MusicPicks.lines(s.favoriteAlbums),
            artists = MusicPicks.lines(s.favoriteArtists),
            leftOutFolders = MusicPicks.lines(s.hiddenMusicFolders),
            stations = WebAudio.stations(s.radioStations),
            podcasts = WebAudio.podcasts(s.podcasts),
            playedEpisodes = played,
        )
    }.distinctUntilChanged().flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, AudioExtras())

    override fun toggleFavoriteAlbum(albumKey: String) = updateSettings { it.copy(favoriteAlbums = MusicPicks.toggled(it.favoriteAlbums, albumKey)) }

    override fun toggleFavoriteArtist(artistKey: String) = updateSettings { it.copy(favoriteArtists = MusicPicks.toggled(it.favoriteArtists, artistKey)) }

    override fun toggleFolderLeftOut(path: String) = updateSettings { it.copy(hiddenMusicFolders = MusicPicks.toggled(it.hiddenMusicFolders, path)) }

    override suspend fun findStations(words: String): Result<List<RadioStation>> = webResult {
        if ("://" in words) listOf(web.stationFromLink(words)) else web.searchStations(words)
    }

    override fun addStation(station: RadioStation) = web.addStation(station)

    override fun removeStation(url: String) = web.removeStation(url)

    override suspend fun followPodcast(link: String): Result<PodcastShow> = webResult { web.follow(link) }

    override fun unfollowPodcast(feedUrl: String) = web.unfollow(feedUrl)

    override suspend fun episodes(feedUrl: String, refresh: Boolean): Result<PodcastFeed?> =
        webResult { if (refresh) web.refresh(feedUrl) else web.kept(feedUrl) }

    override fun setEpisodePlayed(audioUrl: String, played: Boolean) = web.setPlayed(audioUrl, played)

    /** The playing song's lyrics [shiftMs] later; kept for this song. */
    fun shiftLyrics(song: SongEntity, shiftMs: Long) {
        updateSettings { it.copy(lyricsShifts = MusicPicks.withLyricsShift(it.lyricsShifts, song, shiftMs)) }
        player.showLyrics(shiftMs)
    }

    /** [block]'s result; a failed connection as a line to show. */
    private suspend fun <T> webResult(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: java.net.UnknownHostException) {
        Result.failure(java.io.IOException("Couldn't reach it. Check the link and your connection."))
    } catch (e: java.io.InterruptedIOException) {
        Result.failure(java.io.IOException("It took too long to answer."))
    } catch (e: java.io.IOException) {
        Result.failure(java.io.IOException(e.message?.takeIf { it.endsWith(".") } ?: "Couldn't open that link."))
    }

    override fun rescan() = music.rescanInBackground()

    override fun play(songs: List<SongEntity>, index: Int, shuffle: Boolean) {
        web.remember(songs)
        player.playSongs(
            songs.map { it.id }, index, shuffle,
            artists = songs.associate { it.id to it.artistKey },
            albums = songs.associate { it.id to it.albumKey },
        )
    }

    override fun enqueue(songs: List<SongEntity>, next: Boolean) {
        web.remember(songs)
        player.enqueue(songs.map { it.id }, next)
    }

    override fun skipAhead(ahead: Int) = player.skipTo(player.state.value.queueIndex + ahead)

    override fun moveUpNext(from: Int, to: Int) = player.moveUpNext(from, to)

    override fun clearUpNext() = player.clearUpNext()

    /** Now Playing's Fix Name: shown instead of the tags; the file is not changed. */
    fun renameSong(songId: Long, title: String, artist: String) {
        music.renameSong(songId, title, artist)
        player.onRenamed(songId)
        launchSafely { refreshOpenPlaylist() }
    }

    override fun saveQueueAsPlaylist() {
        // Playlists hold songs of the library; radio and podcasts aren't.
        val ids = player.queuedIds().filterNot(WebAudio::isWeb)
        if (ids.isEmpty()) return
        launchSafely {
            val day = java.time.LocalDate.now()
            val name = "Queue ${day.dayOfMonth} ${day.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())}"
            val id = music.createPlaylist(name)
            music.addToPlaylist(id, ids)
            refreshOpenPlaylist()
        }
    }

    override fun togglePlay() = player.togglePlay()

    override fun next() = player.next()

    override fun previous() = player.previous()

    override fun seekTo(positionMs: Long) = player.seekTo(positionMs)

    override fun toggleShuffle() = player.setShuffle(!player.state.value.shuffle)

    override fun cycleRepeat() = player.cycleRepeat()

    override fun setSleepTimer(minutes: Int) = player.setSleepTimer(minutes)

    override fun closePlayer() = player.close()

    override fun showPlaylist(row: MusicPlaylistRow) = launchSafely {
        _openPlaylist.value = OpenPlaylist(row.id, row.name, music.playlistSongs(row.id))
    }

    override fun closePlaylist() {
        _openPlaylist.value = null
    }

    /** Adds [song] to the playlist, or to a new one named [newName] when [playlistId] is null. */
    override fun addToPlaylist(song: SongEntity, playlistId: Long?, newName: String) = launchSafely {
        val id = playlistId ?: music.createPlaylist(newName)
        music.addToPlaylist(id, listOf(song.id))
        refreshOpenPlaylist()
    }

    override fun createPlaylist(name: String) = launchSafely {
        music.createPlaylist(name)
    }

    override fun removeFromPlaylist(song: SongEntity) = launchSafely {
        val open = _openPlaylist.value ?: return@launchSafely
        music.removeFromPlaylist(open.id, song.id)
        refreshOpenPlaylist()
    }

    override fun deletePlaylist(playlistId: Long) = launchSafely {
        music.deletePlaylist(playlistId)
        if (_openPlaylist.value?.id == playlistId) _openPlaylist.value = null
    }

    override fun toggleFavorite(songId: Long) = launchSafely {
        music.setFavorite(songId, favorite = songId !in favorites.value)
    }

    private suspend fun refreshOpenPlaylist() {
        val open = _openPlaylist.value ?: return
        _openPlaylist.value = open.copy(songs = music.playlistSongs(open.id))
    }

    private fun launchSafely(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Music action failed", e)
            }
        }
    }

    private companion object {
        const val TAG = "MusicViewModel"
    }
}
