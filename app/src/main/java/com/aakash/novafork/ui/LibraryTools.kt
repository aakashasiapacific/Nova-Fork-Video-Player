package com.aakash.novafork.ui

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.room.withTransaction
import com.aakash.novafork.core.library.LibraryKeys
import com.aakash.novafork.core.match.TitleMatcher
import com.aakash.novafork.core.watched.LibraryTitle
import com.aakash.novafork.core.watched.WatchedFileException
import com.aakash.novafork.core.watched.WatchedFiles
import com.aakash.novafork.core.watched.WatchedMatcher
import com.aakash.novafork.data.IdentifyType
import com.aakash.novafork.data.LibraryRepository
import com.aakash.novafork.data.TmdbSearchResult
import com.aakash.novafork.data.db.NovaDatabase
import com.aakash.novafork.ui.model.IdentifyResultUi
import com.aakash.novafork.ui.model.ImportWatchedUi
import com.aakash.novafork.ui.model.MatchFilesUi
import com.aakash.novafork.ui.model.MatchRowState
import com.aakash.novafork.ui.model.MatchRowUi
import com.aakash.novafork.ui.model.MediaKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "LibraryTools"

/** The library as the watched-list matcher compares it: films and episodes, hidden ones included. */
internal fun libraryTitles(index: LibraryIndex): List<LibraryTitle> = index.allVideos.mapNotNull { item ->
    val isShow = item.kind == MediaKind.EPISODE
    if (!isShow && item.kind != MediaKind.MOVIE) return@mapNotNull null
    val meta = item.meta
    LibraryTitle(
        videoId = item.id,
        isShow = isShow,
        key = if (isShow) item.showKey ?: return@mapNotNull null else meta?.key ?: "video:${item.id}",
        names = listOfNotNull(if (isShow) item.showTitle else item.title, meta?.title, meta?.originalTitle, item.video.parsedTitle).filter { it.isNotBlank() },
        year = meta?.year ?: item.video.parsedYear,
        tmdbId = meta?.tmdbId?.takeIf { it > 0 },
        imdbId = meta?.imdbId,
        season = item.video.season,
        episode = item.video.episode,
        episodeEnd = item.video.episodeEnd,
    )
}

/** What the Match Files page starts from: every film and show without details, copies of one film together. */
internal fun unmatchedRows(index: LibraryIndex): List<MatchRowUi> {
    val films = index.movies.filter { it.meta == null }
        .groupBy { LibraryKeys.matchQueryKey("movie", it.video.parsedTitle, it.video.parsedYear) }
        .map { (key, copies) ->
            val first = copies.first().video
            MatchRowUi(key, copies.map { it.id }, false, first.fileName, first.parsedTitle, first.parsedYear)
        }
    val shows = index.shows.filter { it.meta == null }.map { show ->
        val first = show.episodes.first().video
        MatchRowUi("show|${show.key}", listOf(first.id), true, first.fileName, first.parsedTitle, first.parsedYear)
    }
    return (films + shows).sortedWith(compareBy(NaturalOrder) { it.title })
}

/**
 * This row with TMDB's answers: the first with the file's year, else the first. Ticked only when
 * the name (and the year, when the file has one) agree; the rest are for the user to look at.
 */
internal fun MatchRowUi.withAnswers(found: List<IdentifyResultUi>): MatchRowUi {
    if (found.isEmpty()) return copy(state = MatchRowState.NOTHING_FOUND, options = emptyList(), choice = null, selected = false)
    val best = found.firstOrNull { year != null && it.year == year } ?: found.first()
    val sure = TitleMatcher.similarity(title, best.title) >= SURE_SIMILARITY && (year == null || year == best.year)
    val options = (listOf(best) + found.filter { it != best }).take(MAX_OPTIONS)
    return copy(state = MatchRowState.READY, options = options, choice = best, selected = sure)
}

private const val SURE_SIMILARITY = 0.85
private const val MAX_OPTIONS = 6

/** The work behind Import Watched and Match Files; it goes on when their page is left. */
internal class LibraryTools(
    private val resolver: ContentResolver,
    private val database: NovaDatabase,
    private val library: LibraryRepository,
    private val scope: CoroutineScope,
    private val index: () -> LibraryIndex?,
    /** The library read now, waiting for it if it must: Android may have closed the app behind the file picker. */
    private val freshIndex: suspend () -> LibraryIndex,
    private val errorText: (Throwable) -> String,
    private val toUi: (TmdbSearchResult) -> IdentifyResultUi,
    private val toResult: (IdentifyResultUi) -> TmdbSearchResult,
) {
    private val _imported = MutableStateFlow(ImportWatchedUi())
    val imported: StateFlow<ImportWatchedUi> = _imported.asStateFlow()

    private val _matching = MutableStateFlow(MatchFilesUi())
    val matching: StateFlow<MatchFilesUi> = _matching.asStateFlow()
    private var searchJob: Job? = null

    // Import Watched

    fun importWatched(uri: Uri) {
        if (_imported.value.working) return
        _imported.value = ImportWatchedUi(working = true)
        scope.launch {
            _imported.value = try {
                import(uri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: WatchedFileException) {
                ImportWatchedUi(error = e.message)
            } catch (e: Exception) {
                Log.w(TAG, "Importing a watched list failed", e)
                ImportWatchedUi(error = "The file couldn't be read.")
            }
        }
    }

    private suspend fun import(uri: Uri): ImportWatchedUi = withContext(Dispatchers.IO) {
        val name = displayName(uri)
        val titles = WatchedFiles.read(name, readBytes(uri))
        val current = freshIndex()
        val match = WatchedMatcher.match(titles, libraryTitles(current))
        val found = match.videoIds.mapNotNull(current.videosById::get).filter { !it.video.watched }
        // Being watched again: marking it would throw the resume point away.
        val (partway, toMark) = found.partition { it.video.positionMs > 0L }
        val (onServers, here) = toMark.partition { it.source?.type?.isMediaServer == true }
        // One write for them all, or the library would be built again for each.
        database.withTransaction { for (item in here) database.videoDao().setWatched(item.id, true) }
        // These also tell their server, as "Mark as Watched" does.
        for (item in onServers) library.setWatched(item.id, true)
        ImportWatchedUi(
            fileName = name,
            listed = titles.size,
            matched = match.matchedCount,
            marked = toMark.size,
            partway = partway.size,
            unmatched = match.unmatched,
        )
    }

    private fun displayName(uri: Uri): String =
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (e: RuntimeException) {
            // A provider may refuse the question; the file can still be read.
            null
        } ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()

    private fun readBytes(uri: Uri): ByteArray {
        val input = resolver.openInputStream(uri) ?: throw IOException("The file couldn't be opened")
        return input.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
                if (out.size() > MAX_IMPORT_BYTES) throw WatchedFileException("This file is too large to be a watched list.")
            }
            out.toByteArray()
        }
    }

    // Match Files

    /** Lists what has no details now and asks TMDB about each; what was already asked keeps its answer. */
    fun openMatching() {
        if (_matching.value.running) return
        searchJob?.cancel()
        searchJob = scope.launch {
            val current = index() ?: return@launch
            val known = _matching.value.rows.filter { it.state == MatchRowState.READY || it.state == MatchRowState.NOTHING_FOUND }.associateBy { it.key }
            val rows = unmatchedRows(current).map { row ->
                known[row.key]?.copy(videoIds = row.videoIds, fileName = row.fileName) ?: row
            }
            // What went wrong while matching stays readable when nothing has to be asked again.
            val error = _matching.value.error?.takeIf { rows.none { it.state == MatchRowState.SEARCHING } }
            _matching.value = MatchFilesUi(rows = rows, error = error)
            coroutineScope {
                val permits = Semaphore(SEARCHES)
                for (row in rows) if (row.state == MatchRowState.SEARCHING) launch { permits.withPermit { search(row) } }
            }
        }
    }

    private suspend fun search(row: MatchRowUi) {
        // One failure (offline, no key) is the same for all: the first says it, the rest don't ask.
        if (_matching.value.error != null) return
        try {
            val found = library.searchTmdb(row.title, if (row.isShow) IdentifyType.TV else IdentifyType.MOVIE)
            update(row.key) { it.withAnswers(found.map(toUi)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Searching for a file failed", e)
            _matching.update { it.copy(error = errorText(e)) }
        }
    }

    fun toggle(key: String) = update(key) { if (it.state == MatchRowState.READY) it.copy(selected = !it.selected) else it }

    fun selectAll(selected: Boolean) = _matching.update { state ->
        state.copy(rows = state.rows.map { if (it.state == MatchRowState.READY) it.copy(selected = selected) else it })
    }

    fun choose(key: String, choice: IdentifyResultUi) = update(key) { it.copy(choice = choice, selected = true) }

    /** Matches every ticked row to its choice, one after the other; a failure stops there and keeps the rest ticked. */
    fun matchSelected() {
        val picked = _matching.value.selected
        if (picked.isEmpty() || _matching.value.running) return
        _matching.update { it.copy(running = true, error = null) }
        scope.launch {
            try {
                for (row in picked) {
                    val choice = row.choice ?: continue
                    update(row.key) { it.copy(state = MatchRowState.MATCHING) }
                    for (id in row.videoIds) library.identify(id, toResult(choice))
                    update(row.key) { it.copy(state = MatchRowState.MATCHED, selected = false) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Matching files failed", e)
                _matching.update { it.copy(error = errorText(e)) }
            } finally {
                _matching.update { state ->
                    state.copy(
                        running = false,
                        rows = state.rows.map { if (it.state == MatchRowState.MATCHING) it.copy(state = MatchRowState.READY) else it },
                    )
                }
            }
        }
    }

    private fun update(key: String, change: (MatchRowUi) -> MatchRowUi) =
        _matching.update { state -> state.copy(rows = state.rows.map { if (it.key == key) change(it) else it }) }

    private companion object {
        const val MAX_IMPORT_BYTES = 32 * 1024 * 1024
        const val SEARCHES = 3
    }
}
