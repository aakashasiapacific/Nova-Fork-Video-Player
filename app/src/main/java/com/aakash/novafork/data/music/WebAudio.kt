package com.aakash.novafork.data.music

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import com.aakash.novafork.core.audio.FeedEpisode
import com.aakash.novafork.core.audio.PodcastFeed
import com.aakash.novafork.core.audio.PodcastFeedParser
import com.aakash.novafork.core.audio.StationPlaylist
import com.aakash.novafork.data.SettingsStore
import com.aakash.novafork.data.db.SongEntity
import java.io.File
import java.io.IOException
import java.nio.charset.Charset
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** An internet radio station kept in the Audio tab. */
@Serializable
data class RadioStation(val name: String, val url: String, val image: String? = null, val about: String? = null)

/** A podcast followed by its feed link. */
@Serializable
data class PodcastShow(val feedUrl: String, val title: String, val author: String? = null, val image: String? = null)

/**
 * Radio stations and podcasts. The lists live in the settings, so backups carry them. What plays is
 * handed to the music player as a [SongEntity] that isn't in the database: its id is negative and
 * made from its address ([idOf]), and the ones played lately are remembered here ([song]), so the
 * queue survives a restart. Stations are found in radio-browser.info, a free public directory:
 * only the words searched for are sent.
 */
class WebAudio(context: Context, private val settings: SettingsStore, http: OkHttpClient) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val feeds = File(appContext.filesDir, "podcasts")
    private val client = http.newBuilder().callTimeout(30, TimeUnit.SECONDS).build()

    private val _played = MutableStateFlow(prefs.getStringSet(KEY_PLAYED, null).orEmpty().toSet())

    /** Episodes heard to the end, by their audio's address. */
    val played: StateFlow<Set<String>> = _played.asStateFlow()

    private val _songs = MutableStateFlow(readSongs())

    /** What played or was queued lately, by its (negative) id. */
    val songs: StateFlow<Map<Long, SongEntity>> = _songs.asStateFlow()

    fun song(id: Long): SongEntity? = _songs.value[id]

    /** Keeps [added] so the player finds them by id, now and after a restart. */
    fun remember(added: List<SongEntity>) {
        val web = added.filter { isWeb(it.id) }
        if (web.isEmpty()) return
        synchronized(prefs) {
            val next = LinkedHashMap(_songs.value)
            web.forEach {
                next.remove(it.id)
                next[it.id] = it
            }
            while (next.size > KEPT_SONGS) next.remove(next.keys.first())
            _songs.value = next
            val text = json.encodeToString(ListSerializer(WebSong.serializer()), next.values.map(::webSong))
            prefs.edit { putString(KEY_SONGS, text) }
        }
    }

    fun markPlayed(id: Long) {
        val song = song(id)?.takeUnless(::isStation) ?: return
        setPlayed(song.uri, true)
    }

    fun setPlayed(audioUrl: String, on: Boolean) = synchronized(prefs) {
        _played.value = if (on) _played.value + audioUrl else _played.value - audioUrl
        prefs.edit { putStringSet(KEY_PLAYED, _played.value) }
    }

    // Radio

    fun addStation(station: RadioStation) = settings.update { s ->
        s.copy(radioStations = encodeStations(stations(s.radioStations).filterNot { it.url == station.url } + station))
    }

    fun removeStation(url: String) = settings.update { s ->
        s.copy(radioStations = encodeStations(stations(s.radioStations).filterNot { it.url == url }))
    }

    /** Stations named like [words], the best liked first. Throws [IOException] with a line to show. */
    suspend fun searchStations(words: String): List<RadioStation> {
        var failure: IOException? = null
        for (host in DIRECTORY_HOSTS) {
            val url = HttpUrl.Builder().scheme("https").host(host).addPathSegments("json/stations/byname").addPathSegment(words)
                .addQueryParameter("limit", "40").addQueryParameter("hidebroken", "true")
                .addQueryParameter("order", "votes").addQueryParameter("reverse", "true").build()
            try {
                return withContext(Dispatchers.IO) { readDirectory(fetch(url, MAX_LIST_BYTES)) }
            } catch (e: IOException) {
                failure = e
            }
        }
        Log.w(TAG, "No radio directory answered", failure)
        throw IOException("Couldn't reach the station list. Check your connection.")
    }

    /** The station at a link typed by hand; a .pls or .m3u is opened for the stream inside. */
    suspend fun stationFromLink(link: String): RadioStation {
        val url = httpUrl(link)
        val stream = if (StationPlaylist.isPlaylist(url.toString())) {
            withContext(Dispatchers.IO) { StationPlaylist.firstStream(fetch(url, MAX_LIST_BYTES)) }
                ?: throw IOException("There is no stream in that link.")
        } else {
            url.toString()
        }
        return RadioStation(name = url.host.removePrefix("www."), url = stream)
    }

    // Podcasts

    /** Follows the podcast at [link]. Throws [IOException] with a line to show. */
    suspend fun follow(link: String): PodcastShow {
        val url = httpUrl(link)
        val feed = download(url)
        val show = PodcastShow(url.toString(), feed.title, feed.author, feed.imageUrl)
        settings.update { s ->
            s.copy(podcasts = encodePodcasts(podcasts(s.podcasts).filterNot { it.feedUrl == show.feedUrl } + show))
        }
        return show
    }

    fun unfollow(feedUrl: String) {
        settings.update { s -> s.copy(podcasts = encodePodcasts(podcasts(s.podcasts).filterNot { it.feedUrl == feedUrl })) }
        fileOf(feedUrl).delete()
    }

    /** The feed as last read, without asking the internet; null when it was never read here. */
    suspend fun kept(feedUrl: String): PodcastFeed? = withContext(Dispatchers.IO) {
        try {
            fileOf(feedUrl).takeIf { it.isFile }?.readText()?.let(PodcastFeedParser::parse)
        } catch (e: IOException) {
            null
        }
    }

    suspend fun refresh(feedUrl: String): PodcastFeed = download(httpUrl(feedUrl))

    private suspend fun download(url: HttpUrl): PodcastFeed = withContext(Dispatchers.IO) {
        val text = fetch(url, MAX_FEED_BYTES)
        val feed = PodcastFeedParser.parse(text) ?: throw IOException("That link isn't a podcast feed.")
        try {
            feeds.mkdirs()
            fileOf(url.toString()).writeText(text)
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't keep a feed", e)
        }
        feed
    }

    private fun fetch(url: HttpUrl, limit: Long): String {
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("The server answered with an error (${response.code}).")
            val source = response.body?.source() ?: throw IOException("The server sent nothing.")
            if (source.request(limit + 1)) throw IOException("That page is too large.")
            return decodeText(source.buffer.readByteArray(), response.body?.contentType()?.charset())
        }
    }

    private fun httpUrl(link: String): HttpUrl {
        val text = link.trim().replaceFirst("feed://", "https://").replaceFirst("podcast://", "https://")
        return (if ("://" in text) text else "https://$text").toHttpUrlOrNull() ?: throw IOException("That isn't a web link.")
    }

    private fun fileOf(feedUrl: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(feedUrl.toByteArray()).take(16)
        return File(feeds, hash.joinToString("") { "%02x".format(it) } + ".xml")
    }

    private fun readSongs(): Map<Long, SongEntity> = decode(prefs.getString(KEY_SONGS, null).orEmpty(), WebSong.serializer())
        .map { songOf(it.title, it.artist, it.album, it.group, it.url, it.image, it.durationMs) }
        .associateBy { it.id }

    @Serializable
    private data class WebSong(
        val title: String,
        val artist: String?,
        val album: String?,
        val group: String,
        val url: String,
        val image: String?,
        val durationMs: Long?,
    )

    private fun webSong(song: SongEntity) =
        WebSong(song.title, song.artist, song.album, song.albumKey, song.uri, song.coverUri?.ifEmpty { null }, song.durationMs)

    companion object {
        private val XmlEncoding = Regex("^.{0,3}<\\?xml[^>]*encoding\\s*=\\s*[\"']([\\w.:-]+)[\"']")

        /** A page's text: in the encoding its server names, else the one its XML names, else UTF-8. */
        internal fun decodeText(bytes: ByteArray, named: Charset?): String {
            val head = String(bytes, 0, minOf(bytes.size, XML_HEAD), Charsets.ISO_8859_1)
            val charset = named ?: XmlEncoding.find(head)?.groupValues?.get(1)?.let { name ->
                try {
                    Charset.forName(name)
                } catch (e: IllegalArgumentException) {
                    // An encoding this phone doesn't know.
                    null
                }
            }
            return String(bytes, charset ?: Charsets.UTF_8)
        }

        private const val XML_HEAD = 200

        private const val TAG = "WebAudio"
        private const val PREFS = "web_audio"
        private const val KEY_PLAYED = "played"
        private const val KEY_SONGS = "songs"
        private const val KEPT_SONGS = 200
        private const val MAX_LIST_BYTES = 2L * 1024 * 1024
        private const val MAX_FEED_BYTES = 24L * 1024 * 1024
        private const val STATION_GROUP = "radio"
        private val DIRECTORY_HOSTS = listOf("de1.api.radio-browser.info", "fi1.api.radio-browser.info", "all.api.radio-browser.info")
        private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

        /** Radio and podcasts have negative ids; songs of the library never do. */
        fun isWeb(songId: Long): Boolean = songId < 0

        fun isStation(song: SongEntity): Boolean = isWeb(song.id) && song.albumKey == STATION_GROUP

        /** The same address always has the same id. */
        fun idOf(url: String): Long {
            val hash = MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).take(8)
                .fold(0L) { all, byte -> (all shl 8) or (byte.toLong() and 0xFF) }
            return (hash or Long.MIN_VALUE).coerceAtMost(-1L)
        }

        fun song(station: RadioStation): SongEntity =
            songOf(station.name, "Radio", null, STATION_GROUP, station.url, station.image, null)

        fun song(show: PodcastShow, episode: FeedEpisode): SongEntity =
            songOf(episode.title, show.title, show.title, "podcast:" + show.feedUrl, episode.audioUrl, episode.imageUrl ?: show.image, episode.durationMs)

        private fun songOf(title: String, artist: String?, album: String?, group: String, url: String, image: String?, durationMs: Long?) = SongEntity(
            id = idOf(url),
            sourceId = 0,
            uri = url,
            fileName = url.substringBefore('?').substringAfterLast('/'),
            folder = "",
            title = title,
            artist = artist,
            album = album,
            albumKey = group,
            artistKey = group,
            durationMs = durationMs,
            // Never null: the picture "inside the file" would be looked for on the internet.
            coverUri = image.orEmpty(),
        )

        fun stations(text: String): List<RadioStation> = decode(text, RadioStation.serializer())
        fun encodeStations(stations: List<RadioStation>): String = json.encodeToString(ListSerializer(RadioStation.serializer()), stations)
        fun podcasts(text: String): List<PodcastShow> = decode(text, PodcastShow.serializer())
        fun encodePodcasts(shows: List<PodcastShow>): String = json.encodeToString(ListSerializer(PodcastShow.serializer()), shows)

        private fun <T> decode(text: String, serializer: kotlinx.serialization.KSerializer<T>): List<T> {
            if (text.isBlank()) return emptyList()
            return try {
                json.decodeFromString(ListSerializer(serializer), text)
            } catch (e: SerializationException) {
                emptyList()
            } catch (e: IllegalArgumentException) {
                emptyList()
            }
        }

        @Serializable
        private data class DirectoryEntry(
            val name: String = "",
            val url: String = "",
            val url_resolved: String = "",
            val favicon: String = "",
            val country: String = "",
            val bitrate: Int = 0,
        )

        internal fun readDirectory(text: String): List<RadioStation> = decode(text, DirectoryEntry.serializer())
            .map { entry ->
                RadioStation(
                    name = entry.name.trim(),
                    url = entry.url_resolved.ifBlank { entry.url },
                    image = entry.favicon.takeIf { it.startsWith("http") },
                    about = listOfNotNull(entry.country.takeIf { it.isNotBlank() }, entry.bitrate.takeIf { it > 0 }?.let { "$it kbps" }).joinToString(" · ").ifEmpty { null },
                )
            }
            .filter { it.name.isNotEmpty() && it.url.startsWith("http") }
            .distinctBy { it.url }
    }
}
