package com.aakash.novafork.data

import androidx.room.withTransaction
import com.aakash.novafork.core.library.LibraryKeys
import com.aakash.novafork.core.tmdb.TmdbClient
import com.aakash.novafork.core.tmdb.TmdbException
import com.aakash.novafork.core.tmdb.TmdbSeasonDetails
import com.aakash.novafork.data.db.NovaDatabase
import com.aakash.novafork.data.db.TitleNoteEntity
import com.aakash.novafork.data.db.VideoEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/**
 * The user's own star rating and private note on a title, and the language its TMDB details are
 * shown in ([TitleNoteEntity]). A title with TMDB details (or a media server's) is keyed by its
 * metadata key ("movie:603", "tv:1396"), any other video by "video:<id>" and an unidentified show
 * by "show:<showKey>". What was set before a title was matched still shows after, through the
 * fallback key, and moves to the metadata key the next time it is changed.
 */
class TitleNotes(
    private val database: NovaDatabase,
    private val tmdb: TmdbClient,
    scope: CoroutineScope,
    private val defaultLanguage: () -> String,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = database.titleNoteDao()

    val notes: StateFlow<Map<String, TitleNoteEntity>> = dao.observeAll()
        .map { rows -> rows.associateBy { it.titleKey } }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** Sets both; null (or a blank note) clears one. [fallback] is the title's key from before it was matched. */
    suspend fun save(key: String, fallback: String, rating: Int?, note: String?) {
        change(key, fallback) { it.copy(rating = rating?.coerceIn(1, MAX_STARS), note = note?.trim()?.take(MAX_NOTE)?.ifEmpty { null }) }
    }

    /**
     * Shows a TMDB title's details in [language] from now on (null = the one in Preferences): they
     * are fetched first and stored together with the choice, so a failed fetch (an IOException)
     * leaves everything as it was. The files, and what the user renamed, stay as they are.
     */
    suspend fun setLanguage(key: String, fallback: String, language: String?) {
        val id = LibraryKeys.tmdbId(key) ?: return
        val used = language ?: defaultLanguage()
        val now = clock()
        if (key.startsWith("movie:")) {
            val row = tmdb.movie(id, used).toMetadata(now)
            database.withTransaction {
                change(key, fallback) { it.copy(language = language) }
                database.metadataDao().upsert(row)
            }
            return
        }
        val row = tmdb.tv(id, used).toMetadata(now)
        val episodes = withContext(Dispatchers.IO) { database.videoDao().byMetadataKey(key) }
        val seasons = HashMap<Int, TmdbSeasonDetails?>()
        for (number in episodes.mapNotNull { it.season }.distinct()) {
            seasons[number] = try {
                tmdb.season(id, number, used)
            } catch (e: TmdbException) {
                if (e.code == 404) null else throw e
            }
        }
        database.withTransaction {
            change(key, fallback) { it.copy(language = language) }
            database.metadataDao().upsert(row)
            for (video in episodes) {
                val episode = seasons[video.season]?.episodes?.firstOrNull { it.episodeNumber == video.episode } ?: continue
                database.videoDao().setEpisodeDetails(
                    id = video.id,
                    episodeTitle = episode.name.nonBlank(),
                    episodeOverview = episode.overview.nonBlank(),
                    episodeStillPath = episode.stillPath.nonBlank(),
                    episodeAirDate = episode.airDate.nonBlank(),
                )
            }
        }
    }

    private suspend fun change(key: String, fallback: String, edit: (TitleNoteEntity) -> TitleNoteEntity) {
        if (key.isBlank()) return
        database.withTransaction {
            val old = dao.get(key) ?: dao.get(fallback) ?: TitleNoteEntity(key)
            val new = edit(old).copy(titleKey = key, updatedAt = clock())
            if (fallback != key) dao.delete(fallback)
            if (new.isEmpty) dao.delete(key) else dao.upsert(new)
        }
    }

    companion object {
        const val MAX_STARS = 5

        /** Longer than any note, short enough for a database row. */
        const val MAX_NOTE = 10_000

        fun videoKey(id: Any): String = "video:$id"

        /** A matched show's library key is its metadata key; one known by its file names only gets "show:". */
        fun showKey(showKey: String): String =
            if (showKey.startsWith("tv:") || ServerMetadata.isServerKey(showKey)) showKey else "show:$showKey"

        /** The key [video] keeps its note under now. */
        fun keyOf(video: VideoEntity): String = video.metadataKey ?: videoKey(video.id)
    }
}

/** This note with what only [other] has filled in. */
internal fun TitleNoteEntity.mergedWith(other: TitleNoteEntity?): TitleNoteEntity =
    if (other == null) {
        this
    } else {
        copy(
            rating = rating ?: other.rating,
            note = note.nonBlank() ?: other.note,
            language = language ?: other.language,
            updatedAt = maxOf(updatedAt, other.updatedAt),
        )
    }
