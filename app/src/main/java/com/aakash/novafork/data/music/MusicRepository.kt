package com.aakash.novafork.data.music

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.room.withTransaction
import com.aakash.novafork.core.audio.AudioFiles
import com.aakash.novafork.core.audio.LrcParser
import com.aakash.novafork.core.audio.Lyrics
import com.aakash.novafork.core.audio.MusicKeys
import com.aakash.novafork.data.MusicDiagnostics
import com.aakash.novafork.data.MusicSourceCount
import com.aakash.novafork.data.StoragePermissions
import com.aakash.novafork.data.db.FavoriteSongEntity
import com.aakash.novafork.data.db.MusicPlaylistRow
import com.aakash.novafork.data.db.NovaDatabase
import com.aakash.novafork.data.db.PlaylistEntity
import com.aakash.novafork.data.db.PlaylistSongEntity
import com.aakash.novafork.data.db.SQL_CHUNK
import com.aakash.novafork.data.db.SongEntity
import com.aakash.novafork.data.db.SourceEntity
import com.aakash.novafork.data.db.SourceType
import com.aakash.novafork.data.db.VideoFavoriteEntity
import com.aakash.novafork.data.db.WatchlistEntity
import com.aakash.novafork.data.plainMessage
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** How the music scan is doing, for the Audio tab. */
data class MusicScanState(
    val scanning: Boolean = false,
    /** Epoch ms of the last finished scan; null before the first. */
    val lastScanAt: Long? = null,
    /** Why the last scan of a source failed ("Allow access to music …"); null when every source scanned. */
    val error: String? = null,
)

/**
 * The music library: songs of the local sources (the DEVICE row and picked FOLDERs, the ones the
 * video library has), grouped into albums and artists by [MusicLibrary]; songs in playlists;
 * synced lyrics; and the watchlist the hero's "+" button fills. Scans run when a local source is
 * added, removed or turned on or off, and on [rescan].
 */
class MusicRepository(
    private val context: Context,
    private val database: NovaDatabase,
    private val scanners: Map<SourceType, MusicScanner>,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
    /** Runs after every scan: a restored backup's song entries are applied then (see AppGraph). */
    private val afterScan: suspend () -> Unit = {},
    /** The shortest song the library shows, in ms (0 shows all); songs of unknown length always show. */
    private val minSongMs: Flow<Long> = kotlinx.coroutines.flow.flowOf(0L),
    /** Folders whose songs stay out of the library ([MusicPicks.isLeftOut]). */
    private val leftOutFolders: Flow<List<String>> = kotlinx.coroutines.flow.flowOf(emptyList()),
    /** Radio and podcasts, whose ids are negative and not in the database. */
    private val web: WebAudio? = null,
) {
    private val songDao = database.songDao()
    private val playlistSongDao = database.playlistSongDao()
    private val playlistDao = database.playlistDao()
    private val watchlistDao = database.watchlistDao()
    private val favoriteDao = database.favoriteSongDao()
    private val videoFavoriteDao = database.videoFavoriteDao()
    private val sourceDao = database.sourceDao()

    private val scanMutex = Mutex()
    private val _scanState = MutableStateFlow(MusicScanState())
    val scanState: StateFlow<MusicScanState> = _scanState.asStateFlow()

    private var sourceWatch: Job? = null

    /** Shown songs grouped for the Audio tab; regrouped off the main thread on every change. */
    fun observeLibrary(): Flow<MusicLibraryData> =
        kotlinx.coroutines.flow.combine(songDao.observeShown(), names.changes, minSongMs, leftOutFolders) { songs, _, minMs, leftOut ->
            MusicLibrary.build(longEnough(songs, minMs).filterNot { MusicPicks.isLeftOut(it, leftOut) }.map(names::apply))
        }
            .flowOn(Dispatchers.Default)

    /** Names fixed in the app, shown instead of the file's tags (the files are never changed). */
    private val names = SongNames(context)

    /** Shows [title] and [artist] for the song instead of its tags; blank fields go back to the tags. */
    fun renameSong(songId: Long, title: String, artist: String) = names.set(songId, title, artist)

    /** The songs the library shows right now, once (Autoplay chooses from them). */
    suspend fun shownSongs(): List<SongEntity> = leftOutFolders.first().let { leftOut ->
        longEnough(songDao.observeShown().first(), minSongMs.first()).filterNot { MusicPicks.isLeftOut(it, leftOut) }.map(names::apply)
    }

    /** [songs] without the ones under Shortest Song's [minMs]. */
    private fun longEnough(songs: List<SongEntity>, minMs: Long): List<SongEntity> =
        if (minMs <= 0L) songs else songs.filter { (it.durationMs ?: Long.MAX_VALUE) >= minMs }

    /**
     * Rescans whenever the local sources change (one added, removed, turned on or off), starting
     * with a scan now. Idempotent.
     */
    fun watchSources() {
        if (sourceWatch != null) return
        sourceWatch = scope.launch {
            sourceDao.observeEnabled()
                .map { sources -> sources.filter { it.type in scanners }.map { Triple(it.id, it.type, it.location) } }
                .distinctUntilChanged()
                .collect { rescan() }
        }
    }

    fun rescanInBackground() {
        scope.launch { rescan() }
    }

    /**
     * Scans every local source that is turned on. A source that fails keeps its songs as they
     * were; its error shows in [scanState]. A song found on the device and in a picked folder of
     * the same storage is kept once, from the device.
     */
    suspend fun rescan() {
        scanMutex.withLock {
            _scanState.update { it.copy(scanning = true) }
            val errors = ArrayList<String>()
            try {
                songDao.deleteOrphans()
                val sources = sourceDao.all().filter { it.enabled && it.type in scanners }
                    .sortedBy { if (it.type == SourceType.DEVICE) 0 else 1 }
                var deviceFiles: Set<String> = emptySet()
                for (source in sources) {
                    val scanned = scanSource(source, errors) ?: continue
                    if (source.type == SourceType.DEVICE) {
                        deviceFiles = scanned.mapTo(HashSet()) { sameFileKey(it.fileName, it.sizeBytes) }
                        store(source, scanned)
                    } else {
                        store(source, scanned.filter { sameFileKey(it.fileName, it.sizeBytes) !in deviceFiles })
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Music scan failed", e)
                errors += e.plainMessage("The music couldn't be read")
            } finally {
                _scanState.value = MusicScanState(scanning = false, lastScanAt = now(), error = errors.firstOrNull())
            }
        }
        try {
            afterScan()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "After a music scan", e)
        }
    }

    private suspend fun scanSource(source: SourceEntity, errors: MutableList<String>): List<ScannedSong>? {
        val scanner = scanners[source.type] ?: return null
        val known = songDao.bySource(source.id).associate { it.uri to KnownSong(it.sizeBytes, it.dateModified, it.album) }
        val timeout = if (source.type == SourceType.DEVICE) DEVICE_TIMEOUT_MS else FOLDER_TIMEOUT_MS
        return try {
            withTimeoutOrNull(timeout) { scanner.scan(source, known) }
                ?: run {
                    errors += "Scanning ${source.name} took too long"
                    null
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            errors += e.plainMessage("Couldn't read ${source.name}")
            null
        } catch (e: Exception) {
            Log.w(TAG, "Music scan of a ${source.type} source failed", e)
            errors += "Couldn't read ${source.name}"
            null
        }
    }

    /** Stores what one source's scan found: new songs, changed tags, and files no longer there. */
    internal suspend fun store(source: SourceEntity, scanned: List<ScannedSong>) {
        val existing = songDao.bySource(source.id).associateBy { it.uri }
        val seen = HashSet<String>(scanned.size)
        val inserts = ArrayList<SongEntity>()
        val updates = ArrayList<SongEntity>()
        for (file in scanned) {
            if (!seen.add(file.uri)) continue
            val old = existing[file.uri]
            if (old == null) {
                inserts += songOf(source.id, file)
            } else {
                val updated = refreshed(old, file)
                if (updated != old) updates += updated
            }
        }
        val missing = existing.values.filter { it.present && it.uri !in seen }.map { it.id }
        database.withTransaction {
            inserts.chunked(SQL_CHUNK).forEach { songDao.insertAll(it) }
            updates.chunked(SQL_CHUNK).forEach { songDao.updateAll(it) }
            missing.chunked(SQL_CHUNK).forEach { songDao.markMissing(it) }
        }
    }

    private fun songOf(sourceId: Long, file: ScannedSong): SongEntity = SongEntity(
        sourceId = sourceId,
        uri = file.uri,
        fileName = file.fileName,
        folder = file.folder,
        title = file.title ?: AudioFiles.titleFromFileName(file.fileName),
        artist = file.artist,
        albumArtist = file.albumArtist,
        album = file.album,
        albumKey = MusicKeys.albumKey(file.albumArtist, file.album, file.folder),
        artistKey = MusicKeys.artistKey(file.albumArtist, file.artist),
        trackNumber = file.trackNumber,
        discNumber = file.discNumber,
        year = file.year,
        genre = file.genre,
        durationMs = file.durationMs,
        sizeBytes = file.sizeBytes,
        dateAdded = file.dateAdded,
        dateModified = file.dateModified,
        coverUri = file.coverUri,
        lyricsUri = file.lyricsUri,
    )

    /** The stored song brought up to date; play counts stay, and so do its tags when the file is unchanged. */
    private fun refreshed(old: SongEntity, file: ScannedSong): SongEntity {
        val base = if (file.tagsUnchanged) {
            old.copy(fileName = file.fileName, folder = file.folder)
        } else {
            songOf(old.sourceId, file).copy(
                id = old.id,
                dateAdded = old.dateAdded,
                // A duration the player measured stays when the tags have none.
                durationMs = file.durationMs ?: old.durationMs,
            )
        }
        return base.copy(
            coverUri = file.coverUri,
            lyricsUri = file.lyricsUri,
            sizeBytes = file.sizeBytes ?: old.sizeBytes,
            dateModified = file.dateModified ?: old.dateModified,
            playCount = old.playCount,
            lastPlayedAt = old.lastPlayedAt,
            present = true,
        )
    }

    private fun sameFileKey(fileName: String, sizeBytes: Long?): String = "${fileName.lowercase()}|${sizeBytes ?: -1}"

    /** Songs per source for Library diagnostics: names and counts, never file names. */
    suspend fun diagnostics(): MusicDiagnostics {
        val sources = sourceDao.all().associateBy { it.id }
        val counts = songDao.countsBySource().groupBy { it.sourceId }
        val state = _scanState.value
        return MusicDiagnostics(
            hasAccess = StoragePermissions.hasAudioAccess(context),
            sources = counts.mapNotNull { (sourceId, rows) ->
                val source = sources[sourceId] ?: return@mapNotNull null
                MusicSourceCount(
                    name = source.name,
                    type = source.type.name,
                    shown = rows.filter { it.present }.sumOf { it.count },
                    hidden = rows.filterNot { it.present }.sumOf { it.count },
                )
            }.sortedBy { it.name },
            lastScanAt = state.lastScanAt,
            scanning = state.scanning,
            error = state.error,
        )
    }

    // Songs

    suspend fun song(id: Long): SongEntity? =
        if (WebAudio.isWeb(id)) web?.song(id) else songDao.byId(id)?.let(names::apply)

    /** The songs of [ids] that still exist, in the order given. */
    suspend fun songs(ids: List<Long>): List<SongEntity> {
        val byId = ids.filterNot(WebAudio::isWeb).distinct().chunked(SQL_CHUNK).flatMap { songDao.byIds(it) }.associateBy { it.id }
        return ids.mapNotNull { if (WebAudio.isWeb(it)) web?.song(it) else byId[it]?.let(names::apply) }
    }

    suspend fun markPlayed(songId: Long) {
        if (WebAudio.isWeb(songId)) web?.markPlayed(songId) else songDao.markPlayed(songId, now())
    }

    suspend fun fillDuration(songId: Long, durationMs: Long) {
        if (durationMs > 0 && !WebAudio.isWeb(songId)) songDao.fillDuration(songId, durationMs)
    }

    /** Lyric lines read so far, by .lrc uri, so a library change doesn't reread every file. */
    private val lyricsTextCache = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    /** The plain lyric lines of [songs] that have lyrics, by song id (for lyrics search). */
    suspend fun lyricsText(songs: List<SongEntity>): Map<Long, List<String>> {
        val out = HashMap<Long, List<String>>()
        for (song in songs) {
            val uri = song.lyricsUri ?: continue
            val lines = lyricsTextCache[uri]
                ?: fileLyrics(song)?.lines.orEmpty().map { it.text.trim() }.filter { it.isNotEmpty() }.also { lyricsTextCache[uri] = it }
            if (lines.isNotEmpty()) out[song.id] = lines
        }
        return out
    }

    /** The song's lyrics: its .lrc file's, else the ones stored inside the song; null when it has neither. */
    suspend fun lyrics(song: SongEntity): Lyrics? {
        if (WebAudio.isWeb(song.id)) return null
        return fileLyrics(song) ?: withContext(Dispatchers.IO) {
            SongFile.lyrics(context, song.uri)?.let(LrcParser::parse)?.takeUnless { it.isEmpty }
        }
    }

    private suspend fun fileLyrics(song: SongEntity): Lyrics? {
        val uri = song.lyricsUri ?: return null
        return withContext(Dispatchers.IO) {
            try {
                val bytes = context.contentResolver.openInputStream(Uri.parse(uri))?.use { input ->
                    val buffer = ByteArray(MAX_LYRICS_BYTES + 1)
                    var total = 0
                    while (total < buffer.size) {
                        val read = input.read(buffer, total, buffer.size - total)
                        if (read < 0) break
                        total += read
                    }
                    if (total > MAX_LYRICS_BYTES) null else buffer.copyOf(total)
                } ?: return@withContext null
                LrcParser.parse(String(bytes, Charsets.UTF_8)).takeUnless { it.isEmpty }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't read lyrics", e)
                null
            }
        }
    }

    // Playlists

    fun observePlaylists(): Flow<List<MusicPlaylistRow>> = playlistSongDao.observePlaylists()

    suspend fun playlistSongs(playlistId: Long): List<SongEntity> = playlistSongDao.shownSongs(playlistId).map(names::apply)

    /** A new, empty playlist; its id. */
    suspend fun createPlaylist(name: String): Long {
        val time = now()
        return playlistDao.insert(PlaylistEntity(name = name.trim().ifEmpty { "Playlist" }, createdAt = time, updatedAt = time))
    }

    /** Appends [songIds] to the playlist; songs already in it stay where they are. */
    suspend fun addToPlaylist(playlistId: Long, songIds: List<Long>) {
        database.withTransaction {
            if (playlistDao.byId(playlistId) == null) return@withTransaction
            val items = playlistSongDao.items(playlistId)
            val already = items.mapTo(HashSet()) { it.songId }
            var position = (items.maxOfOrNull { it.position } ?: -1) + 1
            val added = songIds.distinct().filter { it !in already }.map { PlaylistSongEntity(playlistId = playlistId, songId = it, position = position++) }
            if (added.isEmpty()) return@withTransaction
            playlistSongDao.insertItems(added)
            playlistDao.touch(playlistId, now())
        }
    }

    suspend fun removeFromPlaylist(playlistId: Long, songId: Long) {
        database.withTransaction {
            playlistSongDao.removeSong(playlistId, songId)
            playlistDao.touch(playlistId, now())
        }
    }

    suspend fun deletePlaylist(playlistId: Long) = playlistDao.delete(playlistId)

    // Watchlist (the hero's "+" button)

    fun observeWatchlist(): Flow<List<String>> = watchlistDao.observe().map { rows -> rows.map { it.itemKey } }

    suspend fun addToWatchlist(itemKey: String) = watchlistDao.add(WatchlistEntity(itemKey = itemKey, addedAt = now()))

    suspend fun removeFromWatchlist(itemKey: String) = watchlistDao.remove(itemKey)

    suspend fun isOnWatchlist(itemKey: String): Boolean = watchlistDao.count(itemKey) > 0

    // Video favorites (the hero's star)

    fun observeVideoFavorites(): Flow<List<String>> = videoFavoriteDao.observeKeys()

    suspend fun setVideoFavorite(itemKey: String, favorite: Boolean) {
        if (favorite) {
            videoFavoriteDao.add(VideoFavoriteEntity(itemKey = itemKey, addedAt = now()))
        } else {
            videoFavoriteDao.remove(itemKey)
        }
    }

    // Favorites (Apple Music's star)

    fun observeFavorites(): Flow<List<Long>> = favoriteDao.observeIds()

    suspend fun setFavorite(songId: Long, favorite: Boolean) {
        if (favorite) favoriteDao.add(FavoriteSongEntity(songId = songId, addedAt = now())) else favoriteDao.remove(songId)
    }

    private companion object {
        const val TAG = "MusicRepository"
        const val DEVICE_TIMEOUT_MS = 5 * 60_000L
        const val FOLDER_TIMEOUT_MS = 30 * 60_000L
        const val MAX_LYRICS_BYTES = 512 * 1024
    }
}
