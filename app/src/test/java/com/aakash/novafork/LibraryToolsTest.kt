package com.aakash.novafork

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.core.watched.WatchedMatcher
import com.aakash.novafork.core.watched.WatchedTitle
import com.aakash.novafork.data.IdentifyType
import com.aakash.novafork.data.FakeTmdb
import com.aakash.novafork.data.RepositoryFixture
import com.aakash.novafork.data.ScannedVideo
import com.aakash.novafork.data.TitleExtras
import com.aakash.novafork.data.TmdbJson
import com.aakash.novafork.data.TmdbSearchResult
import com.aakash.novafork.data.awaitUntil
import com.aakash.novafork.data.db.MatchState
import com.aakash.novafork.data.db.MetadataEntity
import com.aakash.novafork.data.db.SourceEntity
import com.aakash.novafork.data.db.SourceType
import com.aakash.novafork.data.db.TitleNoteEntity
import com.aakash.novafork.data.db.VideoEntity
import com.aakash.novafork.data.db.VideoKind
import com.aakash.novafork.data.db.VideoWithMeta
import com.aakash.novafork.data.scannedVideo
import com.aakash.novafork.ui.LibraryIndex
import com.aakash.novafork.ui.LibraryTools
import com.aakash.novafork.ui.libraryTitles
import com.aakash.novafork.ui.model.IdentifyResultUi
import com.aakash.novafork.ui.model.MatchRowState
import com.aakash.novafork.ui.unmatchedRows
import com.aakash.novafork.ui.withAnswers
import com.aakash.novafork.ui.yearReviews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneOffset

/** Import Watched, Match Files, Year in Review and the age rating's country. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LibraryToolsTest {
    private val fx = RepositoryFixture()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var index: LibraryIndex? = null
    private val tools = LibraryTools(
        resolver = fx.context.contentResolver,
        database = fx.database,
        library = fx.repository,
        scope = scope,
        index = { index },
        freshIndex = {
            awaitUntil("the library") { index != null }
            requireNotNull(index)
        },
        errorText = { it.message.orEmpty() },
        toUi = { IdentifyResultUi(it.tmdbId, it.type == IdentifyType.TV, it.title, it.year) },
        toResult = { TmdbSearchResult(it.tmdbId, if (it.isTv) IdentifyType.TV else IdentifyType.MOVIE, it.title, it.year, null, null) },
    )

    @After
    fun tearDown() {
        scope.cancel()
        fx.close()
    }

    private suspend fun scan(vararg videos: ScannedVideo) {
        val id = fx.repository.saveSmbServer(null, "NAS", "nas.local", null, "Media", "", "alice", "pw", null)
        val source = requireNotNull(fx.database.sourceDao().byId(id))
        fx.shares.serve(source.location, *videos)
        fx.repository.scanSource(id)
        reindex()
    }

    private suspend fun reindex() {
        val metas = fx.database.metadataDao()
        val sources = fx.database.sourceDao().all()
        val rows = sources.flatMap { fx.videosOf(it.id) }.map { video -> VideoWithMeta(video, video.metadataKey?.let { metas.get(it) }) }
        index = LibraryIndex.build(rows, sources, preferLocalArtwork = false)
    }

    private fun file(name: String, text: String): Uri = Uri.parse("content://files/$name").also {
        shadowOf(fx.context.contentResolver).registerInputStream(it, text.byteInputStream())
    }

    @Test
    fun importMarksWatchedAndNeverUnmarks() = runBlocking<Unit> {
        scan(HEAT, ALIEN, DUNE, INCEPTION)
        fx.edit(DUNE.uri) { it.copy(watched = true) }
        fx.edit(ALIEN.uri) { it.copy(positionMs = 60_000L) }
        reindex()
        tools.importWatched(file("watched.csv", "Date,Name,Year,Letterboxd URI\n2024-01-01,Heat,1995,x\n2024-01-01,Alien,1979,x\n2024-01-01,Tenet,2020,x"))
        awaitUntil("the import") { !tools.imported.value.working }

        val result = tools.imported.value
        assertNull(result.error)
        assertEquals(listOf(3, 2, 1, 1), listOf(result.listed, result.matched, result.marked, result.partway))
        assertEquals(listOf("Tenet (2020)"), result.unmatched)
        assertTrue(fx.videoAt(HEAT.uri).watched)
        assertEquals("its resume point stays", 60_000L, fx.videoAt(ALIEN.uri).positionMs)
        assertFalse(fx.videoAt(ALIEN.uri).watched)
        assertTrue("not in the file, still watched", fx.videoAt(DUNE.uri).watched)
        assertFalse(fx.videoAt(INCEPTION.uri).watched)
    }

    /** Android may close the app behind the file picker: the file arrives before the library has been read again. */
    @Test
    fun aFilePickedWhileTheLibraryIsStillBeingReadIsImported() = runBlocking<Unit> {
        scan(HEAT)
        val read = requireNotNull(index)
        index = null
        tools.importWatched(file("watched.csv", "Date,Name,Year\n2024-01-01,Heat,1995"))
        delay(300)
        index = read
        awaitUntil("the import") { !tools.imported.value.working }
        assertNull(tools.imported.value.error)
        assertTrue(fx.videoAt(HEAT.uri).watched)
    }

    @Test
    fun aFileThatIsNoWatchedListSaysSo() = runBlocking<Unit> {
        scan(HEAT)
        tools.importWatched(file("notes.txt", "hello"))
        awaitUntil("the import") { !tools.imported.value.working }
        assertEquals("This file is not a Letterboxd CSV or a Trakt JSON export.", tools.imported.value.error)
    }

    @Test
    fun severalFilesAreMatchedAtOnce() = runBlocking<Unit> {
        fx.tmdb.route("search/movie", TmdbJson.inceptionSearch)
        fx.tmdb.route("search/tv", TmdbJson.NO_RESULTS)
        fx.tmdb.route("movie/27205", TmdbJson.inception)
        scan(INCEPTION, HEAT, SHOW)
        tools.openMatching()
        awaitUntil("the answers") { tools.matching.value.rows.run { size == 3 && none { it.state == MatchRowState.SEARCHING } } }
        val rows = tools.matching.value.rows.associateBy { it.title }
        assertTrue("name and year agree", rows.getValue("Inception").selected)
        assertFalse("TMDB answered with another film", rows.getValue("Heat").selected)
        assertEquals(MatchRowState.NOTHING_FOUND, rows.getValue("Some Show").state)

        tools.matchSelected()
        awaitUntil("the matching") { !tools.matching.value.running }
        assertEquals("movie:27205", fx.videoAt(INCEPTION.uri).metadataKey)
        assertEquals(MatchState.MANUAL, fx.videoAt(INCEPTION.uri).matchState)
        assertNull("not ticked", fx.videoAt(HEAT.uri).metadataKey)

        // Opened again: what is matched is gone, what was asked is not asked again.
        reindex()
        val asked = fx.tmdb.requestCount("search/movie")
        tools.openMatching()
        awaitUntil("the new list") { tools.matching.value.rows.size == 2 }
        assertEquals(asked, fx.tmdb.requestCount("search/movie"))
    }

    @Test
    fun aFailureStopsAndKeepsTheRestTicked() = runBlocking<Unit> {
        fx.tmdb.route("search/movie", TmdbJson.inceptionSearch)
        fx.tmdb.route("movie/27205", TmdbJson.UNAVAILABLE, code = 503)
        scan(INCEPTION)
        tools.openMatching()
        awaitUntil("the answer") { tools.matching.value.rows.firstOrNull()?.state == MatchRowState.READY }
        tools.matchSelected()
        awaitUntil("the failure") { tools.matching.value.error != null && !tools.matching.value.running }
        assertEquals(1, tools.matching.value.selected.size)
        assertNull(fx.videoAt(INCEPTION.uri).metadataKey)
    }

    @Test
    fun theFilesYearPicksTheAnswer() {
        val row = unmatchedRows(build(film(1, "Dune", 2021), film(2, "Dune", 2021))).single()
        assertEquals("both copies", setOf(1L, 2L), row.videoIds.toSet())
        val old = IdentifyResultUi(1, false, "Dune", 1984)
        val new = IdentifyResultUi(2, false, "Dune", 2021)
        assertEquals(new, row.withAnswers(listOf(old, new)).choice)
        assertTrue(row.withAnswers(listOf(old, new)).selected)
        assertFalse("another year", row.withAnswers(listOf(old)).selected)
    }

    @Test
    fun aTitleIsFoundUnderItsOriginalName() {
        val meta = MetadataEntity(key = "movie:129", tmdbId = 129, type = "movie", title = "Spirited Away", originalTitle = "Sen to Chihiro no Kamikakushi", year = 2001)
        val index = LibraryIndex.build(listOf(VideoWithMeta(film(1, "spirited", null), meta)), SOURCES, preferLocalArtwork = false)
        val match = WatchedMatcher.match(listOf(WatchedTitle(false, "Sen to Chihiro no Kamikakushi", 2001)), libraryTitles(index))
        assertEquals(setOf(1L), match.videoIds)
    }

    @Test
    fun aYearCountsEachVideoOnceByItsLastViewing() {
        val index = build(
            film(1, "Heat", 1995).played("2025-03-01", watched = true),
            film(2, "Alien", 1979).played("2025-12-31", watched = true),
            film(3, "Dune", 2021).played("2025-05-01", positionMs = 10 * MINUTE),
            film(4, "Tenet", 2020).played("2024-05-01", watched = true),
            // Marked by hand: never played here.
            film(5, "Jaws", 1975).copy(watched = true),
            episode(6, 1).played("2025-01-01", watched = true),
            episode(7, 2).played("2025-01-02", watched = true),
        )
        val reviews = yearReviews(index, mapOf("video:1" to TitleNoteEntity("video:1", rating = 5)), ZoneOffset.UTC)
        assertEquals(listOf(2025, 2024), reviews.map { it.year })
        val year = reviews.first()
        assertEquals(4 * 100 * MINUTE + 10 * MINUTE, year.watchedMs)
        assertEquals(2 to 2, year.filmsFinished to year.episodesFinished)
        assertEquals("own rating first", listOf("Heat", "Alien"), year.films.map { it.card.title })
        assertEquals("2 episodes", year.shows.single().card.subtitle)
        assertTrue(yearReviews(build(film(1, "Heat", 1995)), emptyMap(), ZoneOffset.UTC).isEmpty())
        // Opened for a moment, then marked unwatched: nothing to look back on.
        val glance = build(film(1, "Heat", 1995).played("2023-05-01"), film(2, "Alien", 1979).played("2022-05-01", positionMs = 9_000))
        assertTrue(yearReviews(glance, emptyMap(), ZoneOffset.UTC).isEmpty())
    }

    @Test
    fun ageRatingsFollowTheCountryPicked() = runBlocking<Unit> {
        val tmdb = FakeTmdb()
        tmdb.route(
            "movie/27205/release_dates",
            """{"id":27205,"results":[{"iso_3166_1":"IN","release_dates":[{"certification":"UA","type":3}]},
                {"iso_3166_1":"US","release_dates":[{"certification":"PG-13","type":3}]}]}""",
        )
        var country = "IN"
        var clock = 1_760_000_000_000L
        val extras = TitleExtras(ApplicationProvider.getApplicationContext(), tmdb.client(), scope, now = { clock }, ratingsCountry = { country })
        extras.request("movie:27205")
        awaitUntil("India's rating") { extras.certification("movie:27205") == "UA" }
        country = "FR"
        // The trailer and cast this fake TMDB doesn't have hold the title back for a while.
        awaitUntil("the US rating where France has none") {
            clock += 60 * MINUTE
            extras.request("movie:27205")
            extras.certification("movie:27205") == "PG-13"
        }
    }

    /** Coming Up asks for dozens of ratings, which take a while; the country may be changed meanwhile. */
    @Test
    fun aRatingArrivingAfterTheCountryChangedIsKeptForItsOwn() = runBlocking<Unit> {
        val tmdb = FakeTmdb()
        tmdb.route("tv/1396/content_ratings", """{"id":1396,"results":[{"iso_3166_1":"IN","rating":"A"},{"iso_3166_1":"US","rating":"TV-MA"}]}""")
        var country = "IN"
        tmdb.onRequest = { path -> if (path.endsWith("content_ratings")) country = "US" }
        val extras = TitleExtras(ApplicationProvider.getApplicationContext(), tmdb.client(), scope, ratingsCountry = { country })
        extras.request("tv:1396")
        awaitUntil("the rating") { extras.changes.value > 0 }
        assertNull("India's rating is not the US one", extras.certification("tv:1396"))
        country = "IN"
        assertEquals("A", extras.certification("tv:1396"))
    }

    private fun build(vararg videos: VideoEntity) = LibraryIndex.build(videos.map { VideoWithMeta(it, null) }, SOURCES, preferLocalArtwork = false)

    private fun film(id: Long, title: String, year: Int?) = VideoEntity(
        id = id, sourceId = 1, uri = "content://$id", fileName = "$title.mkv", folder = "Movies", dateAdded = id,
        kind = VideoKind.MOVIE, parsedTitle = title, parsedYear = year, durationMs = 100 * MINUTE,
    )

    private fun episode(id: Long, number: Int) = film(id, "Lost", null).copy(kind = VideoKind.EPISODE, showKey = "name:lost", season = 1, episode = number)

    private fun VideoEntity.played(day: String, watched: Boolean = false, positionMs: Long = 0L) =
        copy(lastPlayedAt = Instant.parse("${day}T12:00:00Z").toEpochMilli(), watched = watched, positionMs = positionMs, playCount = 1)

    private companion object {
        const val MINUTE = 60_000L
        val SOURCES = listOf(SourceEntity(id = 1, type = SourceType.DEVICE, name = "Device Storage", location = "device"))
        val HEAT = movie("Heat.1995.mkv")
        val ALIEN = movie("Alien (1979).mkv")
        val DUNE = movie("Dune.2021.mkv")
        val INCEPTION = movie("Inception.2010.mkv")
        val SHOW = movie("Some.Show.S01E01.mkv")

        fun movie(name: String) = scannedVideo("smb://nas.local/Media/Movies/$name", name, "Media/Movies")
    }
}
