package com.aakash.novafork.data.music

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.core.audio.FeedEpisode
import com.aakash.novafork.data.PrefsSettingsStore
import com.aakash.novafork.data.backup.SettingsBackup
import com.aakash.novafork.data.db.SongEntity
import com.aakash.novafork.ui.audio.episodeLine
import com.aakash.novafork.ui.audio.lyricsShiftLabel
import java.time.LocalDate
import java.time.ZoneOffset
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MusicChoicesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun song(id: Long, title: String, length: Long? = 200_000, artist: String? = "Queen", folder: String = "Music", size: Long = 1) = SongEntity(
        id = id, sourceId = 1, uri = "file:///$id.mp3", fileName = "$id.mp3", folder = folder, title = title, artist = artist,
        albumKey = "a", artistKey = "q", durationMs = length, sizeBytes = size,
    )

    @Test
    fun aFolderLeftOutTakesWhatIsInsideItToo() {
        val out = listOf("WhatsApp/Voice Notes")
        assertTrue(MusicPicks.isLeftOut(song(1, "A", folder = "WhatsApp/Voice Notes/202651"), out))
        assertTrue(MusicPicks.isLeftOut(song(1, "A", folder = "/WhatsApp/Voice Notes/"), out))
        assertFalse(MusicPicks.isLeftOut(song(1, "A", folder = "WhatsApp/Voice Notes 2"), out))
        assertEquals("b\na", MusicPicks.toggled("a", "b"))
        assertEquals("a", MusicPicks.toggled("b\na", "b"))
    }

    @Test
    fun duplicatesAreTheSameSongAtTheSameLength() {
        val found = MusicPicks.duplicates(
            listOf(song(1, "Angie", size = 5), song(2, " angie", 201_500, size = 9), song(3, "Angie", 290_000), song(4, "Angie", artist = "Other"), song(5, "Clocks")),
        )
        assertEquals("best file first; the live one and another artist's are not copies", listOf(listOf(2L, 1L)), found.map { copies -> copies.map { it.id } })
    }

    @Test
    fun lyricsTimingIsKeptPerSong() {
        val kept = MusicPicks.withLyricsShift(MusicPicks.withLyricsShift("", song(1, "Angie"), 500), song(2, "Clocks"), -250)
        assertEquals("found again under another id", 500L, MusicPicks.lyricsShift(kept, song(9, "Angie")))
        assertEquals(-250L, MusicPicks.lyricsShift(kept, song(2, "Clocks")))
        assertEquals(0L, MusicPicks.lyricsShift(kept, song(3, "Help!")))
        assertEquals("reset is forgotten", 1, MusicPicks.lines(MusicPicks.withLyricsShift(kept, song(1, "Angie"), 0)).size)
        assertEquals(listOf("As in the file", "0.25 s later", "1 s sooner"), listOf(0L, 250L, -1_000L).map(::lyricsShiftLabel))
    }

    private val show = PodcastShow("https://a/feed", "Night")
    private fun episode(url: String) = FeedEpisode(url, "First", url, 1_709_632_800_000, 3_723_000, null, null)

    @Test
    fun radioAndPodcastsAreRememberedForTheQueue() {
        val store = PrefsSettingsStore(context)
        val web = WebAudio(context, store, OkHttpClient())
        val first = WebAudio.song(show, episode("https://a/1.mp3"))
        val radio = WebAudio.song(RadioStation("Jazz", "http://j/live"))
        assertTrue(first.id < 0 && radio.id < 0 && first.id != radio.id)
        web.remember(listOf(first, radio, song(7, "Library song")))
        val again = WebAudio(context, store, OkHttpClient())
        assertEquals("after a restart", setOf(first, radio), again.songs.value.values.toSet())
        again.markPlayed(first.id)
        again.markPlayed(radio.id)
        assertEquals("a station is never finished", setOf("https://a/1.mp3"), WebAudio(context, store, OkHttpClient()).played.value)
        again.addStation(RadioStation("Jazz", "http://j/live"))
        again.addStation(RadioStation("Jazz FM", "http://j/live"))
        assertEquals(listOf("Jazz FM"), WebAudio.stations(PrefsSettingsStore(context).settings.value.radioStations).map { it.name })
    }

    @Test
    fun theStationDirectoryIsRead() {
        val found = WebAudio.readDirectory(
            """[{"name":" Jazz ","url":"http://a/x.m3u","url_resolved":"http://a/x","favicon":"","country":"India","bitrate":128,"extra":1},
               {"name":"Same","url":"http://a/x","url_resolved":"","favicon":null},{"name":"","url":"http://b"}]""",
        )
        assertEquals(listOf(RadioStation("Jazz", "http://a/x", null, "India · 128 kbps")), found)
        assertEquals(emptyList<RadioStation>(), WebAudio.readDirectory("<html>"))
    }

    @Test
    fun aBackupWithoutPasswordsLeavesOutLinksThatHoldOne() {
        val prefs = context.getSharedPreferences("links", Context.MODE_PRIVATE)
        val open = PodcastShow("https://a/feed", "Open")
        val paid = PodcastShow("https://a/feed?token=abc123", "Paid")
        prefs.edit().putString(PrefsSettingsStore.KEY_PODCASTS, WebAudio.encodePodcasts(listOf(open, paid))).commit()
        fun kept(secrets: Boolean) = WebAudio.podcasts((SettingsBackup.export(prefs, secrets).single().value as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals(listOf(open), kept(false))
        assertEquals(listOf(open, paid), kept(true))
    }

    @Test
    fun aFeedIsReadInTheEncodingItNames() {
        val latin = "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><rss>Caf\u00E9</rss>"
        assertTrue(WebAudio.decodeText(latin.toByteArray(Charsets.ISO_8859_1), null).contains("Caf\u00E9"))
        assertTrue("the server says", WebAudio.decodeText(latin.toByteArray(), Charsets.UTF_8).contains("Caf\u00E9"))
        assertEquals("<rss>\u00E9</rss>", WebAudio.decodeText("<rss>\u00E9</rss>".toByteArray(), null))
        assertTrue(WebAudio.decodeText(latin.replace("ISO-8859-1", "no-such one").toByteArray(), null).contains("Caf\u00E9"))
    }

    @Test
    fun anEpisodesLine() {
        val today = LocalDate.of(2024, 12, 1)
        assertEquals("5 Mar · 1 hr 2 min · Played", episodeLine(episode("x"), true, today, ZoneOffset.UTC))
        assertEquals("5 Mar 2024 · 20 min", episodeLine(episode("x").copy(durationMs = 1_200_000), false, today.plusYears(1), ZoneOffset.UTC))
        assertNull(episodeLine(episode("x").copy(durationMs = null, publishedAt = null), false, today))
    }
}
