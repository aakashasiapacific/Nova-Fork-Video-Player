package com.aakash.novafork.data

import android.app.Application
import com.aakash.novafork.core.tmdb.TmdbException
import com.aakash.novafork.data.db.MatchState
import com.aakash.novafork.data.db.MetadataEntity
import com.aakash.novafork.data.db.VideoKind
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The user's own ratings, notes and details languages, and how they stay with their titles. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TitleNotesTest {
    private val fx = RepositoryFixture()
    private val dao get() = fx.database.titleNoteDao()

    @After
    fun tearDown() = fx.close()

    private suspend fun scan(vararg videos: ScannedVideo) {
        val id = fx.repository.saveSmbServer(null, "NAS", "nas.local", null, "Media", "", "alice", "pw", null)
        fx.shares.serve(requireNotNull(fx.database.sourceDao().byId(id)).location, *videos)
        fx.repository.scanSource(id)
    }

    @Test
    fun aRowWithNothingLeftIsRemoved() = runBlocking<Unit> {
        fx.titleNotes.save("movie:603", "video:1", rating = 4, note = "  Great  ")
        assertEquals("Great", dao.get("movie:603")?.note)
        fx.titleNotes.save("movie:603", "video:1", rating = null, note = " ")
        assertTrue(dao.all().isEmpty())
    }

    @Test
    fun aNoteFromBeforeTheMatchMovesToTheTitle() = runBlocking<Unit> {
        fx.titleNotes.save("video:7", "video:7", rating = 2, note = "Old")
        fx.titleNotes.save("movie:603", "video:7", rating = 3, note = "Old")
        assertEquals(listOf("movie:603"), dao.all().map { it.titleKey })
        assertEquals(3, dao.all().single().rating)
    }

    @Test
    fun aMovieIsShownInItsOwnLanguage() = runBlocking<Unit> {
        fx.tmdb.route("movie/27205", TmdbJson.inception)
        fx.tmdb.route("movie/27205?language=hi-IN", """{"id":27205,"title":"इन्सेप्शन","original_title":"Inception","original_language":"en","imdb_id":"tt1375666"}""")
        fx.titleNotes.setLanguage("movie:27205", "", "hi-IN")
        val row = fx.database.metadataDao().get("movie:27205")
        assertEquals("इन्सेप्शन", row?.title)
        assertEquals("en", row?.originalLanguage)
        assertEquals("tt1375666", row?.imdbId)
        // Every other way the title is fetched asks in that language too.
        assertEquals("इन्सेप्शन", fx.tmdb.client().movie(27205).title)

        fx.titleNotes.setLanguage("movie:27205", "", null)
        assertEquals("Inception", fx.database.metadataDao().get("movie:27205")?.title)
        assertTrue(dao.all().isEmpty())
    }

    /** After an upgrade the whole library is fetched again, for minutes: a title may get its own language meanwhile. */
    @Test
    fun aRefreshUnderWayDoesNotBringTheOldLanguageBack() = runBlocking<Unit> {
        val live = LiveScope()
        val app = RepositoryFixture(live.scope)
        try {
            setNetwork(validated = true)
            val metas = app.database.metadataDao()
            metas.upsert(MetadataEntity(key = "movie:27205", tmdbId = 27205, type = "movie", title = "Inception"))
            app.tmdb.route("movie/27205", TmdbJson.inception)
            app.tmdb.route("movie/27205?language=hi-IN", """{"id":27205,"title":"इन्सेप्शन"}""")
            var chosen = false
            app.tmdb.onRequest = { path ->
                if (path == "movie/27205" && !chosen) {
                    chosen = true
                    runBlocking { app.titleNotes.setLanguage("movie:27205", "", "hi-IN") }
                }
            }
            app.repository.retryMatching()
            awaitUntil("the refresh") { chosen && !app.repository.scanState.value.enriching && metas.keysWithoutDetails().isEmpty() }
            delay(300)
            assertEquals("इन्सेप्शन", metas.get("movie:27205")?.title)
        } finally {
            live.close()
            app.close()
        }
    }

    @Test
    fun aFailedFetchChangesNothing() = runBlocking<Unit> {
        fx.tmdb.route("movie/27205", TmdbJson.UNAVAILABLE, code = 503)
        assertThrows(TmdbException::class.java) { runBlocking { fx.titleNotes.setLanguage("movie:27205", "", "hi-IN") } }
        assertNull(dao.language("movie:27205"))
    }

    @Test
    fun aShowsEpisodesFollowItsLanguage() = runBlocking<Unit> {
        scan(EPISODE)
        fx.edit(EPISODE.uri) {
            it.copy(kind = VideoKind.EPISODE, metadataKey = "tv:95396", showKey = "tv:95396", season = 1, episode = 1, episodeTitle = "Good News", matchState = MatchState.MATCHED)
        }
        fx.tmdb.route("tv/95396", TmdbJson.severance)
        fx.tmdb.route("tv/95396/season/1?language=fr-FR", TmdbJson.season(1, 2) { "Épisode $it" })
        fx.titleNotes.setLanguage("tv:95396", "", "fr-FR")
        assertEquals("Épisode 1", fx.videoAt(EPISODE.uri).episodeTitle)
    }

    @Test
    fun identifyTakesTheNoteToTheNewTitle() = runBlocking<Unit> {
        fx.tmdb.route("movie/27205", TmdbJson.inception)
        scan(MOVIE, EPISODE)
        fx.edit(MOVIE.uri) { it.copy(metadataKey = "movie:1", matchState = MatchState.MATCHED) }
        fx.titleNotes.save("movie:1", "", rating = 5, note = "Mine")
        fx.repository.identify(fx.videoAt(MOVIE.uri).id, TmdbSearchResult(27205, IdentifyType.MOVIE, "Inception", 2010, null, null))
        assertEquals(5, dao.get("movie:27205")?.rating)
        assertNull(dao.get("movie:1"))

        // A show known by its file names only, then matched.
        fx.tmdb.route("tv/95396", TmdbJson.severance)
        fx.tmdb.route("tv/95396/season/1", TmdbJson.season(1, 2) { "Episode $it" })
        val episode = fx.videoAt(EPISODE.uri)
        fx.titleNotes.save(TitleNotes.showKey(requireNotNull(episode.showKey)), "", rating = 4, note = null)
        fx.repository.identify(episode.id, TmdbSearchResult(95396, IdentifyType.TV, "Severance", 2022, null, null))
        assertEquals(4, dao.get("tv:95396")?.rating)

        // Clearing the details keeps the note under TMDB's key for when the match comes back.
        fx.edit(EPISODE.uri) { it.copy(matchState = MatchState.MATCHED) }
        fx.repository.clearMetadata()
        assertEquals(4, dao.get("tv:95396")?.rating)
    }

    private companion object {
        val MOVIE = scannedVideo("smb://nas.local/Media/Movies/Inception.2010.mkv", "Inception.2010.mkv", "Media/Movies")
        val EPISODE = scannedVideo("smb://nas.local/Media/TV/Severance.S01E01.mkv", "Severance.S01E01.mkv", "Media/TV")
    }
}
