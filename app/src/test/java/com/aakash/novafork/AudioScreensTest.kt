package com.aakash.novafork

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.core.audio.FeedEpisode
import com.aakash.novafork.core.audio.LrcParser
import com.aakash.novafork.core.audio.LyricPauses
import com.aakash.novafork.core.audio.MusicKeys
import com.aakash.novafork.core.audio.PodcastFeed
import com.aakash.novafork.data.db.MusicPlaylistRow
import com.aakash.novafork.data.db.SongEntity
import com.aakash.novafork.data.music.MusicLibrary
import com.aakash.novafork.data.music.MusicScanState
import com.aakash.novafork.data.music.PodcastShow
import com.aakash.novafork.data.music.RadioStation
import com.aakash.novafork.music.MusicPlayerState
import com.aakash.novafork.music.NowPlaying
import com.aakash.novafork.ui.audio.AudioActions
import com.aakash.novafork.ui.audio.AudioContent
import com.aakash.novafork.ui.audio.AudioExtras
import com.aakash.novafork.ui.audio.LyricsTimingControls
import com.aakash.novafork.ui.audio.MiniPlayerBar
import com.aakash.novafork.ui.audio.NowPlayingScreen
import com.aakash.novafork.ui.model.RepeatMode
import com.aakash.novafork.ui.theme.AudioTheme
import com.aakash.novafork.ui.theme.NovaTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders the Audio tab, Now Playing and the mini player to build/screens/audio_*.png with a fake music library. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-420dpi")
class AudioScreensTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun installImages() {
        FakeImages.install(ApplicationProvider.getApplicationContext())
    }

    @After
    fun resetImages() {
        FakeImages.reset()
    }

    private val songs = listOf(
        song(1, "Bohemian Rhapsody", "Queen", "A Night at the Opera", 11, 354_000),
        song(2, "Love of My Life", "Queen", "A Night at the Opera", 9, 219_000),
        song(3, "Yesterday", "The Beatles", "Help!", 13, 125_000),
        song(4, "Angie", "The Rolling Stones", "Goats Head Soup", 5, 273_000),
        song(5, "Clocks", "Coldplay", "A Rush of Blood to the Head", 5, 307_000),
    )

    @Test
    fun songsWithThePlayer() {
        val library = MusicLibrary.build(songs)
        val player = MusicPlayerState(
            active = true,
            nowPlaying = NowPlaying(1, "Bohemian Rhapsody", "Queen", "A Night at the Opera", MusicLibrary.artUri(songs[0])),
            isPlaying = true,
            positionMs = 75_000,
            durationMs = 354_000,
            shuffle = true,
            repeat = RepeatMode.ALL,
            hasNext = true,
            hasPrevious = true,
            queueIndex = 0,
            queueSize = 5,
            lyrics = LrcParser.parse("[01:10.00]Is this the real life?\n[01:14.00]Is this just fantasy?"),
        )
        compose.captureScreen("audio_songs") {
            NovaTheme { AudioTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AudioContent(
                        library = library,
                        scan = MusicScanState(lastScanAt = 1L),
                        playlists = listOf(MusicPlaylistRow(1, "Road trip", 1L, 3, 1)),
                        player = player,
                        hasAccess = true,
                        openPlaylist = null,
                        actions = NoOpAudioActions,
                        onRequestAccess = {},
                    )
                }
            } }
        }
    }

    private fun playing(lyrics: Boolean = false) = MusicPlayerState(
        active = true,
        nowPlaying = NowPlaying(1, "Bohemian Rhapsody", "Queen", "A Night at the Opera", MusicLibrary.artUri(songs[0])),
        isPlaying = true,
        positionMs = 75_000,
        durationMs = 354_000,
        hasNext = true,
        hasPrevious = true,
        queueIndex = 0,
        queueSize = 5,
        lyrics = if (lyrics) LrcParser.parse("[01:10.00]Is this the real life?\n[01:14.00]Is this just fantasy?\n[01:18.00]Caught in a landslide") else null,
    )

    @Test
    fun nowPlaying() {
        compose.captureScreen("audio_now_playing") {
            NovaTheme {
                NowPlayingScreen(player = playing(), actions = NoOpAudioActions, onDismiss = {}, favorite = true)
            }
        }
    }

    @Test
    fun miniPlayer() {
        compose.captureScreen("audio_mini_player") {
            NovaTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.BottomCenter) {
                        MiniPlayerBar(player = playing(), actions = NoOpAudioActions, onOpen = {})
                    }
                }
            }
        }
    }

    @Test
    fun noAccessYet() {
        compose.captureScreen("audio_no_access") {
            NovaTheme { AudioTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AudioContent(
                        library = MusicLibrary.build(emptyList()),
                        scan = MusicScanState(error = "Allow access to music to scan this device"),
                        playlists = emptyList(),
                        player = MusicPlayerState(),
                        hasAccess = false,
                        openPlaylist = null,
                        actions = NoOpAudioActions,
                        onRequestAccess = {},
                    )
                }
            } }
        }
    }

    private val show = PodcastShow("https://a/feed", "The Night Desk", "Ann Lee")
    private val extras = AudioExtras(
        albums = listOf(songs[4].albumKey),
        artists = listOf(songs[0].artistKey),
        leftOutFolders = listOf("WhatsApp/Media/WhatsApp Voice Notes"),
        stations = listOf(RadioStation("101 Smooth Jazz", "http://a/1", null, "United States · 192 kbps"), RadioStation("Radio Paradise", "http://a/2")),
        podcasts = listOf(show),
        playedEpisodes = setOf("https://a/2.mp3"),
    )

    private fun page(name: String, page: String?, songs: List<SongEntity> = this.songs, player: MusicPlayerState = playing()) = compose.captureScreen(name) {
        NovaTheme { AudioTheme {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                AudioContent(
                    library = MusicLibrary.build(songs), scan = MusicScanState(lastScanAt = 1L), playlists = emptyList(), player = player,
                    hasAccess = true, openPlaylist = null, actions = Podcasts, onRequestAccess = {}, favorites = listOf(3L), pageRequest = page, extras = extras,
                )
            }
        } }
    }

    @Test fun libraryWithRadioAndPodcasts() = page("audio_library", null)
    @Test fun oneSong() = page("audio_one_song", null, songs.take(1))
    @Test fun oneSongsPage() = page("audio_one_song_list", "songs", songs.take(1))
    @Test fun noSongs() = page("audio_no_songs", null, emptyList(), MusicPlayerState())
    @Test fun favoritesOfEveryKind() = page("audio_favorites", "favorites")
    @Test fun foldersLeftOut() = page("audio_folders", "folders")
    @Test fun duplicateSongs() = page("audio_duplicates", "duplicates", songs + songs[0].copy(id = 9, folder = "Download", fileName = "a.flac", sizeBytes = 31_000_000))
    @Test fun albumsApartFromSingles() = page("audio_artist", "artist:" + songs[0].artistKey, songs + (1..9).map { song(20L + it, "Track $it", "Queen", "News of the World", it, 260_000) })
    @Test fun radio() = page("audio_radio", "radio")
    @Test fun addStation() = page("audio_add_station", "radio:add")
    @Test fun podcasts() = page("audio_podcasts", "podcasts")
    @Test fun podcast() = page("audio_podcast", "podcast:" + show.feedUrl)

    @Test
    fun lyricsWithPauseDots() {
        val lyrics = LyricPauses.mark(LrcParser.parse("[01:00.00]Is this the real life?\n[01:04.00]\n[01:20.00]Caught in a landslide\n[01:24.00]No escape from reality"))
        compose.captureScreen("audio_lyrics_dots") {
            NovaTheme { NowPlayingScreen(player = playing().copy(lyrics = lyrics), actions = NoOpAudioActions, onDismiss = {}) }
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port-320dpi")
    fun tabletUprightHasLyricsBesideTheCover() {
        compose.captureScreen("audio_now_playing_tablet_port") {
            NovaTheme { NowPlayingScreen(player = playing(lyrics = true), actions = NoOpAudioActions, onDismiss = {}) }
        }
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-420dpi")
    fun lyricsDotsSideways() {
        val lyrics = LyricPauses.mark(LrcParser.parse("[01:00.00]Is this the real life?\n[01:04.00]\n[01:20.00]Caught in a landslide"))
        compose.captureScreen("audio_lyrics_dots_side") {
            NovaTheme { NowPlayingScreen(player = playing().copy(lyrics = lyrics), actions = NoOpAudioActions, onDismiss = {}) }
        }
    }

    @Test
    fun liveRadioPlaying() {
        compose.captureScreen("audio_live") {
            NovaTheme { NowPlayingScreen(player = playing().copy(nowPlaying = NowPlaying(-5, "Radio Paradise", "Radio", null, ""), durationMs = 0), actions = NoOpAudioActions, onDismiss = {}) }
        }
    }

    @Test
    fun lyricsTiming() {
        var shift by mutableStateOf(-750L)
        compose.captureScreen("audio_lyrics_timing") {
            NovaTheme { AudioTheme { Surface { LyricsTimingControls(shift, onShift = { shift = it }) } } }
        }
        compose.onNodeWithText("Later").performClick()
        assertEquals(-500L, shift)
        compose.onNodeWithText("Reset").performClick()
        assertEquals(0L, shift)
    }

    private object Podcasts : AudioActions by NoOpAudioActions {
        override suspend fun episodes(feedUrl: String, refresh: Boolean) = Result.success(
            PodcastFeed("The Night Desk", "Ann Lee", null, (3 downTo 1).map { FeedEpisode("$it", "Episode $it: What the city sounds like after dark", "https://a/$it.mp3", 1_709_632_800_000 + it * 604_800_000L, it * 1_900_000L, null, null) }),
        )
    }

    private fun song(id: Long, title: String, artist: String, album: String, track: Int, durationMs: Long) = SongEntity(
        id = id,
        sourceId = 1,
        uri = "content://media/external/audio/media/$id",
        fileName = "$track $title.mp3",
        folder = "Music/$artist/$album",
        title = title,
        artist = artist,
        album = album,
        albumKey = MusicKeys.albumKey(null, album, "Music/$artist/$album"),
        artistKey = MusicKeys.artistKey(null, artist),
        trackNumber = track,
        genre = "Rock",
        durationMs = durationMs,
        dateAdded = id,
    )

    private object NoOpAudioActions : AudioActions {
        override fun rescan() = Unit
        override fun toggleFavorite(songId: Long) = Unit
        override fun play(songs: List<SongEntity>, index: Int, shuffle: Boolean) = Unit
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
    }
}
