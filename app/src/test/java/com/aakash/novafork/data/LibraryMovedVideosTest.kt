package com.aakash.novafork.data

import android.app.Application
import com.aakash.novafork.core.smb.SmbUris
import com.aakash.novafork.data.db.MatchState
import com.aakash.novafork.data.db.SourceEntity
import com.aakash.novafork.data.db.SourceType
import com.aakash.novafork.data.db.VideoFavoriteEntity
import com.aakash.novafork.data.db.VideoKind
import com.aakash.novafork.data.db.WatchlistEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What the user did with a video stays on it when its URI, its folder or its show's key changes:
 * the row keeps its id, and with it progress, match, stars and playlists.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LibraryMovedVideosTest {
    private lateinit var fx: RepositoryFixture
    private val repo: LibraryRepositoryImpl get() = fx.repository

    @Before
    fun setUp() {
        fx = RepositoryFixture()
    }

    @After
    fun tearDown() {
        fx.close()
    }

    private suspend fun saveShare(id: Long?, host: String, path: String = ""): Long = repo.saveSmbServer(
        id = id, name = "NAS", host = host, port = null, share = "media", path = path, username = null, password = null, domain = null,
    )

    private fun onShare(host: String, path: String, sizeBytes: Long? = 700_000_000L): ScannedVideo =
        scannedVideo(SmbUris.build(host, "media", path), path.substringAfterLast('/'), path.substringBeforeLast('/', ""), sizeBytes)

    private fun onDevice(id: Int, name: String, folder: String, sizeBytes: Long?): ScannedVideo =
        scannedVideo("content://media/external/video/media/$id", name, folder, sizeBytes)

    /** Device storage on, readable and scanned with [videos]. */
    private suspend fun scanDevice(vararg videos: ScannedVideo) {
        grantVideoAccess()
        fx.settings.update { it.copy(scanDeviceStorage = true) }
        fx.device.serve(DEVICE, *videos)
        repo.refreshAll()
    }

    // Finding 1: another address

    @Test
    fun aShareAtAnotherAddressKeepsEverything() = runTest {
        val source = saveShare(null, "nas.local")
        fx.shares.serve(SmbUris.build("nas.local", "media"), onShare("nas.local", HEAT), onShare("nas.local", RONIN))
        repo.scanSource(source)
        val heat = fx.videoAt(SmbUris.build("nas.local", "media", HEAT)).id
        repo.savePlayback(heat, 300_000, 6_000_000)
        fx.edit(SmbUris.build("nas.local", "media", HEAT)) { it.copy(metadataKey = "movie:949", matchState = MatchState.MANUAL) }
        fx.database.videoFavoriteDao().add(VideoFavoriteEntity("v:$heat", 1L))
        val playlist = repo.createPlaylist("Mann")
        repo.addToPlaylist(playlist, listOf(heat))

        saveShare(source, "192.168.1.20")

        // At once, before any scan, and after one.
        assertEquals(heat, fx.videoAt(SmbUris.build("192.168.1.20", "media", HEAT)).id)
        fx.shares.serve(SmbUris.build("192.168.1.20", "media"), onShare("192.168.1.20", HEAT), onShare("192.168.1.20", RONIN))
        repo.scanSource(source)
        assertEquals(2, fx.videosOf(source).size)
        val moved = fx.videoAt(SmbUris.build("192.168.1.20", "media", HEAT))
        assertEquals(heat, moved.id)
        assertTrue(moved.present)
        assertEquals(300_000L, moved.positionMs)
        assertEquals(MatchState.MANUAL, moved.matchState)
        assertEquals("movie:949", moved.metadataKey)
        assertEquals(listOf(heat), repo.playlistVideos(playlist).map { it.video.id })
    }

    @Test
    fun aShareScannedFromAnotherFolderLeavesItsUrisAlone() = runTest {
        val source = saveShare(null, "nas.local")
        fx.shares.serve(SmbUris.build("nas.local", "media"), onShare("nas.local", HEAT))
        repo.scanSource(source)

        saveShare(source, "nas.local", path = "Movies")

        assertEquals(SmbUris.build("nas.local", "media", HEAT), fx.videosOf(source).single().uri)
    }

    @Test
    fun anAddressWhoseUriIsTakenLeavesThatRowAlone() = runTest {
        val source = saveShare(null, "nas.local")
        fx.shares.serve(SmbUris.build("nas.local", "media"), onShare("nas.local", HEAT))
        repo.scanSource(source)
        val other = saveShare(null, "10.0.0.2")
        fx.shares.serve(SmbUris.build("10.0.0.2", "media"), onShare("10.0.0.2", HEAT))
        repo.scanSource(other)
        val taken = fx.videoAt(SmbUris.build("10.0.0.2", "media", HEAT)).id

        saveShare(source, "10.0.0.2")

        assertEquals(taken, fx.videoAt(SmbUris.build("10.0.0.2", "media", HEAT)).id)
        assertEquals(SmbUris.build("nas.local", "media", HEAT), fx.videosOf(source).single().uri)
    }

    @Test
    fun aFileMovedOnTheShareIsFoundByNameAndSize() = runTest {
        val source = saveShare(null, "nas.local")
        val root = SmbUris.build("nas.local", "media")
        fx.shares.serve(root, onShare("nas.local", "New/Heat (1995).mkv", 5_000L))
        repo.scanSource(source)
        val id = fx.videosOf(source).single().id
        repo.savePlayback(id, 300_000, 6_000_000)

        fx.shares.serve(root, onShare("nas.local", HEAT, 5_000L))
        repo.scanSource(source)

        val moved = fx.videosOf(source).single()
        assertEquals(id, moved.id)
        assertEquals(SmbUris.build("nas.local", "media", HEAT), moved.uri)
        assertEquals("Movies", moved.folder)
        assertEquals(300_000L, moved.positionMs)
        assertTrue(moved.present)
    }

    /** One folder that always times out: its videos stay as they are, and the rest is up to date. */
    @Test
    fun aFolderThatCouldNotBeReadKeepsItsVideos() = runTest {
        val source = saveShare(null, "nas.local")
        val root = SmbUris.build("nas.local", "media")
        val slow = onShare("nas.local", "Slow/Deep/Alien (1979).mkv", 1_000L)
        val heat = onShare("nas.local", HEAT, 2_000L)
        fx.shares.serve(root, slow, heat, onShare("nas.local", RONIN, 3_000L))
        repo.scanSource(source)
        val id = fx.videoAt(slow.uri).id

        val collateral = onShare("nas.local", "Movies/Collateral (2004).mkv", 4_000L)
        // The same film elsewhere: a copy, for all this scan knows.
        val copy = onShare("nas.local", "Movies/Alien (1979).mkv", 1_000L)
        fx.shares.servePartly(root, setOf("Slow"), heat, collateral, copy)
        repo.scanSource(source)

        assertEquals(setOf(slow.uri, heat.uri, collateral.uri, copy.uri), shownUris())
        assertEquals(id, fx.videoAt(slow.uri).id)
        assertNotEquals(id, fx.videoAt(copy.uri).id)
    }

    @Test
    fun aFileThatFitsTwoLostOnesIsNew() = runTest {
        val source = saveShare(null, "nas.local")
        val root = SmbUris.build("nas.local", "media")
        fx.shares.serve(root, onShare("nas.local", "A/clip.mp4", 5_000L), onShare("nas.local", "B/clip.mp4", 5_000L))
        repo.scanSource(source)
        val old = fx.videosOf(source).map { it.id }

        fx.shares.serve(root, onShare("nas.local", "C/clip.mp4", 5_000L), onShare("nas.local", "D/unsized.mp4", null))
        repo.scanSource(source)

        val shown = fx.videosOf(source).filter { it.present }
        assertEquals(2, shown.size)
        assertTrue(shown.none { it.id in old })
        assertEquals(4, fx.videosOf(source).size)
    }

    // Finding 2: MediaStore ids of another phone

    @Test
    fun rowsWhoseIdsWereSwappedFollowTheirFiles() = runTest {
        scanDevice(onDevice(1, "Heat (1995).mkv", "Movies", 100L), onDevice(2, "Ronin (1998).mkv", "Movies", 200L))
        val heat = fx.videoAt(MEDIA + 1).id
        val ronin = fx.videoAt(MEDIA + 2).id
        repo.savePlayback(heat, 300_000, 6_000_000)
        repo.setWatched(ronin, true)

        scanDevice(onDevice(2, "Heat (1995).mkv", "Movies", 100L), onDevice(1, "Ronin (1998).mkv", "Movies", 200L))

        assertEquals(heat, fx.videoAt(MEDIA + 2).id)
        assertEquals(300_000L, fx.videoAt(MEDIA + 2).positionMs)
        assertEquals("Heat", fx.videoAt(MEDIA + 2).parsedTitle)
        assertEquals(ronin, fx.videoAt(MEDIA + 1).id)
        assertTrue(fx.videoAt(MEDIA + 1).watched)
        assertEquals(2, repo.observeVideos().first().size)
    }

    @Test
    fun anotherFileUnderAKnownIdStartsFresh() = runTest {
        scanDevice(onDevice(1, "Heat (1995).mkv", "Movies", 100L))
        val heat = fx.videoAt(MEDIA + 1).id
        repo.savePlayback(heat, 300_000, 6_000_000)

        // The phone's own transfer: the library is there before the films are.
        scanDevice(onDevice(1, "Wedding.mp4", "DCIM", 900L))
        val wedding = fx.videoAt(MEDIA + 1)
        assertNotEquals(heat, wedding.id)
        assertEquals(0L, wedding.positionMs)
        assertEquals(listOf(wedding.id), repo.observeVideos().first().map { it.video.id })

        // The film arrives later, under an id of its own.
        scanDevice(onDevice(1, "Wedding.mp4", "DCIM", 900L), onDevice(7, "Heat (1995).mkv", "Movies", 100L))
        assertEquals(heat, fx.videoAt(MEDIA + 7).id)
        assertEquals(300_000L, fx.videoAt(MEDIA + 7).positionMs)
        assertTrue(fx.videoAt(MEDIA + 7).present)
    }

    @Test
    fun aRenamedDeviceFileIsStillItself() = runTest {
        scanDevice(onDevice(1, "movie.mkv", "Movies", 100L))
        val id = fx.videoAt(MEDIA + 1).id
        repo.savePlayback(id, 300_000, 6_000_000)

        scanDevice(onDevice(1, "Heat (1995).mkv", "Movies", 100L))

        assertEquals(id, fx.videoAt(MEDIA + 1).id)
        assertEquals("Heat", fx.videoAt(MEDIA + 1).parsedTitle)
        assertEquals(300_000L, fx.videoAt(MEDIA + 1).positionMs)
    }

    /** A card taken out and put back, or Android's media list rebuilt: every video is gone for a while, then has a new id. */
    @Test
    fun videosThatComeBackUnderNewIdsKeepTheirHistory() = runTest {
        val heat = onDevice(1, "Heat (1995).mkv", "Movies", 100L)
        val ronin = onDevice(2, "Ronin (1998).mkv", "Movies", 200L)
        scanDevice(heat, ronin)
        val id = fx.videoAt(MEDIA + 1).id
        repo.savePlayback(id, 300_000, 6_000_000)
        val playlist = repo.createPlaylist("Mann")
        repo.addToPlaylist(playlist, listOf(id))

        scanDevice(ronin)
        assertFalse(fx.videoAt(MEDIA + 1).present)
        scanDevice(ronin, onDevice(41, "Heat (1995).mkv", "Movies", 100L))

        val back = fx.videoAt(MEDIA + 41)
        assertEquals(id, back.id)
        assertEquals(300_000L, back.positionMs)
        assertTrue(back.present)
        assertEquals(listOf(id), repo.playlistVideos(playlist).map { it.video.id })
        assertEquals(setOf(MEDIA + 2, MEDIA + 41), shownUris())
    }

    /** In a picked folder and on a share the address holds the name, so a new name is a new address. */
    @Test
    fun aRenamedFileInAPickedFolderIsStillItself() = runTest {
        val source = repo.addFolder(TREE, "Movies")
        val other = inFolder("Ronin (1998).mkv", 200L).copy(dateModified = 7_000L)
        fx.folders.serve(TREE, inFolder("movie.mkv", 100L).copy(dateModified = 5_000L), other)
        repo.scanSource(source)
        val id = fx.videoAt(inFolder("movie.mkv", 100L).uri).id
        repo.savePlayback(id, 300_000, 6_000_000)

        val renamed = inFolder("Heat (1995).mkv", 100L)
        fx.folders.serve(TREE, renamed.copy(dateModified = 5_000L), other)
        repo.scanSource(source)

        val video = fx.videoAt(renamed.uri)
        assertEquals(id, video.id)
        assertEquals("Heat", video.parsedTitle)
        assertEquals(300_000L, video.positionMs)

        // The same size alone proves nothing.
        fx.folders.serve(TREE, inFolder("Collateral (2004).mkv", 100L).copy(dateModified = 9_000L), other)
        repo.scanSource(source)
        assertNotEquals(id, fx.videoAt(inFolder("Collateral (2004).mkv", 100L).uri).id)
    }

    // Finding 5: saved shows

    @Test
    fun aSavedShowFollowsItsIdentify() = runTest {
        fx.tmdb.route("tv/${TmdbJson.SEVERANCE_ID}", TmdbJson.severance)
        fx.tmdb.route("tv/${TmdbJson.SEVERANCE_ID}/season/1", TmdbJson.season(1, 9) { "Episode $it" })
        val source = saveShare(null, "nas.local")
        fx.shares.serve(
            SmbUris.build("nas.local", "media"),
            onShare("nas.local", "TV/Sevrance.S01E01.mkv"),
            onShare("nas.local", "TV/Sevrance.S01E02.mkv"),
        )
        repo.scanSource(source)
        val episode = fx.videosOf(source).first()
        fx.database.videoFavoriteDao().add(VideoFavoriteEntity("s:${episode.showKey}", 5L))
        fx.database.watchlistDao().add(WatchlistEntity("s:${episode.showKey}", 6L))

        repo.identify(episode.id, TmdbSearchResult(TmdbJson.SEVERANCE_ID, IdentifyType.TV, "Severance", 2022, null, null))

        val key = "s:tv:${TmdbJson.SEVERANCE_ID}"
        assertEquals(listOf(VideoFavoriteEntity(key, 5L)), fx.database.videoFavoriteDao().all())
        assertEquals(listOf(WatchlistEntity(key, 6L)), fx.database.watchlistDao().all())
    }

    @Test
    fun aSavedShowFollowsItsFirstMatchAndClearedMetadata() = runBlocking<Unit> {
        setNetwork(validated = true)
        val live = LiveScope()
        val matched = RepositoryFixture(live.scope)
        try {
            matched.tmdb.route("search/tv", SEVERANCE_SEARCH)
            matched.tmdb.route("tv/${TmdbJson.SEVERANCE_ID}", TmdbJson.severance)
            matched.tmdb.route("tv/${TmdbJson.SEVERANCE_ID}/season/1", TmdbJson.season(1, 9) { "Episode $it" })
            matched.database.videoFavoriteDao().add(VideoFavoriteEntity("s:name:severance", 5L))
            val source = matched.repository.addFolder(TREE, "Library")
            matched.folders.serve(TREE, scannedVideo("$TREE/document/1", "Severance.S01E01.mkv", "TV"), scannedVideo("$TREE/document/2", "Severance.S01E02.mkv", "TV"))
            matched.repository.scanSource(source)
            awaitUntil("the match") { matched.videosOf(source).let { all -> all.size == 2 && all.all { it.matchState == MatchState.MATCHED } } }
            assertEquals(listOf("s:tv:${TmdbJson.SEVERANCE_ID}"), matched.database.videoFavoriteDao().all().map { it.itemKey })
        } finally {
            live.close()
            matched.close()
        }

        // Cleared and never matched again: the star is on the show as it is listed now.
        fx.database.videoFavoriteDao().add(VideoFavoriteEntity("s:tv:1", 5L))
        val source = repo.addFolder(TREE, "Library")
        fx.folders.serve(TREE, scannedVideo("$TREE/document/1", "Severance.S01E01.mkv", "TV"))
        repo.scanSource(source)
        fx.edit("$TREE/document/1") { it.copy(metadataKey = "tv:1", showKey = "tv:1", matchState = MatchState.MATCHED) }
        repo.clearMetadata()
        assertEquals(listOf("s:name:severance"), fx.database.videoFavoriteDao().all().map { it.itemKey })
    }

    // Finding 6: one file on the device and in a picked folder

    @Test
    fun aPickedFolderDoesNotListDeviceVideosTwice() = runTest {
        scanDevice(onDevice(1, "Heat (1995).mkv", "Movies", 100L))
        val source = repo.addFolder(TREE, "Movies")
        fx.folders.serve(TREE, inFolder("Heat (1995).mkv", 100L), inFolder("Ronin (1998).mkv", 200L))
        repo.scanSource(source)

        assertEquals(setOf(MEDIA + 1, inFolder("Ronin (1998).mkv", 200L).uri), shownUris())

        // With device storage off the folder shows all of its videos.
        fx.settings.update { it.copy(scanDeviceStorage = false) }
        repo.refreshAll()
        repo.scanSource(source)
        assertEquals(setOf(inFolder("Heat (1995).mkv", 100L).uri, inFolder("Ronin (1998).mkv", 200L).uri), shownUris())
    }

    @Test
    fun turningDeviceStorageOffListsTheFoldersCopiesAgain() = runBlocking<Unit> {
        grantVideoAccess()
        val live = LiveScope()
        val it = RepositoryFixture(live.scope, Settings(scanDeviceStorage = true))
        try {
            it.device.serve(DEVICE, onDevice(1, "Heat (1995).mkv", "Movies", 100L))
            it.folders.serve(TREE, inFolder("Heat (1995).mkv", 100L))
            it.repository.refreshAll()
            it.repository.scanSource(it.repository.addFolder(TREE, "Movies"))
            assertEquals(listOf(MEDIA + 1), it.repository.observeVideos().first().map { row -> row.video.uri })

            // Watched on the device's row; the folder's copy takes that over with the list.
            it.repository.savePlayback(it.videoAt(MEDIA + 1).id, 300_000, 6_000_000)

            it.settings.update { settings -> settings.copy(scanDeviceStorage = false) }
            awaitUntil("the folder's copy") {
                it.repository.observeVideos().first().map { row -> row.video.uri } == listOf(inFolder("Heat (1995).mkv", 100L).uri)
            }
            assertEquals(300_000L, it.videoAt(inFolder("Heat (1995).mkv", 100L).uri).positionMs)
        } finally {
            live.close()
            it.close()
        }
    }

    @Test
    fun theDevicesRowTakesOverWhatTheFoldersHad() = runTest {
        val source = repo.addFolder(TREE, "Movies")
        fx.folders.serve(TREE, inFolder("Heat (1995).mkv", 100L), inFolder("Ronin (1998).mkv", 200L))
        repo.scanSource(source)
        val heat = fx.videoAt(inFolder("Heat (1995).mkv", 100L).uri).id
        val ronin = fx.videoAt(inFolder("Ronin (1998).mkv", 200L).uri).id
        repo.savePlayback(heat, 300_000, 6_000_000)
        fx.edit(inFolder("Heat (1995).mkv", 100L).uri) { it.copy(metadataKey = "movie:949", matchState = MatchState.MANUAL) }
        fx.database.videoFavoriteDao().add(VideoFavoriteEntity("v:$heat", 1L))
        val playlist = repo.createPlaylist("Mann")
        repo.addToPlaylist(playlist, listOf(heat, ronin))

        scanDevice(onDevice(1, "Heat (1995).mkv", "Movies", 100L))

        val kept = fx.videoAt(MEDIA + 1)
        assertEquals(300_000L, kept.positionMs)
        assertEquals("movie:949", kept.metadataKey)
        assertEquals(MatchState.MANUAL, kept.matchState)
        assertFalse(fx.videoAt(inFolder("Heat (1995).mkv", 100L).uri).present)
        assertEquals(listOf("v:${kept.id}"), fx.database.videoFavoriteDao().all().map { it.itemKey })
        assertEquals(listOf(kept.id, ronin), repo.playlistVideos(playlist).map { it.video.id })

        // Once only: what happens on the device's row afterwards is not undone.
        repo.savePlayback(kept.id, 900_000, 6_000_000)
        repo.refreshAll()
        assertEquals(900_000L, fx.videoAt(MEDIA + 1).positionMs)
        assertEquals(1, shownUris().count { it.startsWith(MEDIA) })
    }

    // Finding 8: reading names again

    @Test
    fun aFileMovedIntoItsShowsFolderIsReadAgain() = runTest {
        scanDevice(onDevice(1, "05.mkv", "Download", 100L), onDevice(2, "Heat (1995).mkv", "Download", 200L), onDevice(3, "06.mkv", "Download", 300L))
        assertEquals(VideoKind.VIDEO, fx.videoAt(MEDIA + 1).kind)
        fx.edit(MEDIA + 2) { it.copy(metadataKey = "movie:949", matchState = MatchState.MATCHED) }
        fx.edit(MEDIA + 3) { it.copy(kind = VideoKind.MOVIE, metadataKey = "movie:1", matchState = MatchState.MANUAL) }

        scanDevice(
            onDevice(1, "05.mkv", "Movies/Severance/Season 1", 100L),
            onDevice(2, "Heat (1995).mkv", "Movies/Heat (1995)", 200L),
            onDevice(3, "06.mkv", "Movies/Severance/Season 1", 300L),
        )

        val episode = fx.videoAt(MEDIA + 1)
        assertEquals(VideoKind.EPISODE, episode.kind)
        assertEquals("Severance", episode.parsedTitle)
        assertEquals(5, episode.episode)
        assertEquals(MatchState.PENDING, episode.matchState)
        // The same reading keeps its match, and Identify outranks any.
        assertEquals("movie:949", fx.videoAt(MEDIA + 2).metadataKey)
        assertEquals(MatchState.MATCHED, fx.videoAt(MEDIA + 2).matchState)
        assertEquals("movie:1", fx.videoAt(MEDIA + 3).metadataKey)
    }

    @Test
    fun videosWithoutAMatchAreReadAgainByANewerVersion() = runTest {
        val source = repo.addFolder(TREE, "Library")
        val file = scannedVideo("$TREE/document/1", "01 - Iron Man (2008).mkv", "Marvel")
        val matched = scannedVideo("$TREE/document/2", "02 - Hulk (2008).mkv", "Marvel")
        fx.folders.serve(TREE, file, matched)
        // As the version before stored them.
        for ((video, state) in listOf(file to MatchState.UNMATCHED, matched to MatchState.MATCHED)) {
            fx.database.videoDao().insert(
                com.aakash.novafork.data.db.VideoEntity(
                    sourceId = source, uri = video.uri, fileName = video.fileName, folder = video.folder, sizeBytes = video.sizeBytes,
                    kind = VideoKind.EPISODE, parsedTitle = "Marvel", episode = 1, showKey = "name:marvel", matchState = state,
                    matchAttemptAt = 9L, positionMs = 7_000L,
                ),
            )
        }

        repo.scanSource(source)

        val read = fx.videoAt(file.uri)
        assertEquals(VideoKind.MOVIE, read.kind)
        assertEquals("Iron Man", read.parsedTitle)
        assertEquals(MatchState.PENDING, read.matchState)
        assertNull(read.showKey)
        assertEquals(7_000L, read.positionMs)
        assertEquals("Marvel", fx.videoAt(matched.uri).parsedTitle)
    }

    private suspend fun shownUris(): Set<String> = repo.observeVideos().first().map { it.video.uri }.toSet()

    private fun inFolder(name: String, sizeBytes: Long) = scannedVideo("$TREE/document/$name", name, "Movies", sizeBytes)

    private companion object {
        const val DEVICE = "device"
        const val MEDIA = "content://media/external/video/media/"
        const val TREE = "content://com.android.externalstorage.documents/tree/primary%3AMovies"
        const val HEAT = "Movies/Heat (1995).mkv"
        const val RONIN = "Movies/Ronin (1998).mkv"
        val SEVERANCE_SEARCH = """
            {"page":1,"total_results":1,"total_pages":1,
             "results":[{"id":95396,"name":"Severance","original_name":"Severance",
                         "first_air_date":"2022-02-17","popularity":120.5,"origin_country":["US"]}]}
        """.trimIndent()
    }
}

/** Network sources other than SMB, and the pure rules of [MovedVideos]. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class NetworkAddressChangeTest {
    @Test
    fun aMediaServerAtAnotherAddressKeepsItsHistory() = runTest {
        val fx = NetworkRepositoryFixture()
        try {
            val input = NetworkSourceInput(type = SourceType.JELLYFIN, address = "http://jelly.local:8096", username = "bob", password = "pw")
            val source = fx.repository.saveNetworkSource(null, input)
            fun item(server: String, id: String) = scannedVideo("$server/Videos/$id/stream?static=true&MediaSourceId=$id", "$id.mkv", "Movies", sizeBytes = null).copy(remoteId = id)
            fx.servers.serve("http://jelly.local:8096", item("http://jelly.local:8096", "abc"))
            fx.repository.scanSource(source)
            val id = fx.videoAt(item("http://jelly.local:8096", "abc").uri).id
            fx.repository.savePlayback(id, 300_000, 6_000_000)

            fx.repository.saveNetworkSource(source, input.copy(address = "https://Example.com/jellyfin"))
            assertEquals(id, fx.videoAt(item("https://example.com/jellyfin", "abc").uri).id)

            // An address written in a way the rewrite can't foresee: the server's own id finds it.
            val location = fx.source(source).location
            fx.servers.serve(location, item("https://example.com/other", "abc"))
            fx.repository.scanSource(source)
            val found = fx.videoAt(item("https://example.com/other", "abc").uri)
            assertEquals(id, found.id)
            assertEquals(300_000L, found.positionMs)
        } finally {
            fx.close()
        }
    }

    @Test
    fun urisFollowTheAddressForEveryNetworkType() {
        fun moved(type: SourceType, old: String, new: String, uri: String) = MovedVideos.relocation(type, old, new)?.invoke(uri)

        assertEquals("ftp://10.0.0.2:2121/a/My%20Film.mkv", moved(SourceType.FTP, "ftp://nas/a", "ftp://10.0.0.2:2121/a", "ftp://nas/a/My%20Film.mkv"))
        assertEquals("sftp://nas/new/x.mkv", moved(SourceType.SFTP, "sftp://nas/old", "sftp://nas/new", "sftp://nas/old/x.mkv"))
        assertEquals("nfs://b/export/x.mkv", moved(SourceType.NFS, "nfs://a/export", "nfs://b/export", "nfs://a/export/x.mkv"))
        assertEquals("https://b/dav/x.mkv", moved(SourceType.WEBDAV, "http://a/dav", "https://b/dav", "http://a/dav/x.mkv"))
        assertEquals("http://b:32400/library/parts/1/2/f.mkv", moved(SourceType.PLEX, "http://a:32400", "http://b:32400", "http://a:32400/library/parts/1/2/f.mkv"))
        assertEquals("http://e/emby/Videos/1/stream", moved(SourceType.EMBY, "http://a", "http://e", "http://a/emby/Videos/1/stream"))
        assertEquals("http://b:8200/MediaItems/22.mkv", moved(SourceType.UPNP, "http://a:8200/rootDesc.xml", "http://b:8200/rootDesc.xml", "http://a:8200/MediaItems/22.mkv"))
        assertEquals("smb://b/media/x.mkv", moved(SourceType.SMB, "smb://a/media/TV", "smb://b/media", "smb://a/media/x.mkv"))
        // Nothing below the old address, a neighbour with a longer name, or no change at all.
        assertNull(moved(SourceType.FTP, "ftp://nas/a", "ftp://nas/b", "ftp://nas/ab/x.mkv"))
        assertNull(moved(SourceType.FTP, "ftp://nas/a", "ftp://nas/a/b", "ftp://nas/a/b/x.mkv"))
        assertNull(moved(SourceType.FOLDER, "content://a", "content://b", "content://a/x"))
    }

    @Test
    fun anotherServersNumbersProveNothing() {
        val row = videoRow(1, "http://a:32400/library/parts/1/1/heat.mkv", "heat.mkv", 100L, "7")
        val same = scannedVideo("http://a:32400/library/parts/9/9/heat-4k.mkv", "heat-4k.mkv", "Movies", 900L).copy(remoteId = "7")
        val foreign = scannedVideo("http://b:32400/library/parts/1/1/ronin.mkv", "ronin.mkv", "Movies", 200L).copy(remoteId = "7")
        assertEquals(1L, MovedVideos.match(SourceType.PLEX, listOf(same), listOf(row))[same.uri]?.id)
        assertTrue(MovedVideos.match(SourceType.PLEX, listOf(foreign), listOf(row)).isEmpty())
    }

    private fun videoRow(id: Long, uri: String, name: String, size: Long, remoteId: String) = com.aakash.novafork.data.db.VideoEntity(
        id = id, sourceId = 1, uri = uri, fileName = name, folder = "", sizeBytes = size, parsedTitle = name, remoteId = remoteId,
    )
}
