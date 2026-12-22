package com.aakash.novafork.ui

import com.aakash.novafork.data.TitleNotes
import com.aakash.novafork.data.db.TitleNoteEntity
import com.aakash.novafork.ui.model.MediaKind
import com.aakash.novafork.ui.model.VideoCardUi
import com.aakash.novafork.ui.model.YearReviewUi
import com.aakash.novafork.ui.model.YearTitleUi
import java.time.Instant
import java.time.ZoneId

private const val TOP_TITLES = 10

/** Shown as "0 min" below this. */
private const val LEAST_WATCHED_MS = 30_000L

/**
 * Year in Review, newest year first. The app stores when each video was last played, not every
 * time it was, so a video belongs to the year of its last viewing and counts once: its whole
 * length when that viewing finished it, else how far it got. A video only marked watched by hand
 * (or by an import) was not played here and is not counted.
 */
internal fun yearReviews(
    index: LibraryIndex,
    notes: Map<String, TitleNoteEntity>,
    zone: ZoneId = ZoneId.systemDefault(),
): List<YearReviewUi> = index.videos
    .mapNotNull { item ->
        val playedAt = item.video.lastPlayedAt?.takeIf { it > 0 } ?: return@mapNotNull null
        Instant.ofEpochMilli(playedAt).atZone(zone).year to item
    }
    .groupBy({ it.first }, { it.second })
    .toSortedMap(reverseOrder())
    .map { (year, played) -> reviewOf(year, played, index, notes) }
    // Only opened for a moment, or marked unwatched since: nothing to look back on.
    .filter { it.watchedMs >= LEAST_WATCHED_MS || it.filmsFinished > 0 || it.episodesFinished > 0 }

private fun reviewOf(year: Int, played: List<IndexedVideo>, index: LibraryIndex, notes: Map<String, TitleNoteEntity>): YearReviewUi {
    fun stars(key: String, fallback: String) = (notes[key] ?: notes[fallback])?.rating
    val finished = played.filter { it.video.watched && it.video.positionMs == 0L }
    // Two copies of one film are one film.
    val films = finished.filter { it.kind == MediaKind.MOVIE }
        .sortedByDescending { it.video.lastPlayedAt }
        .distinctBy { TitleNotes.keyOf(it.video) }
    val episodes = finished.filter { it.kind == MediaKind.EPISODE }
        .distinctBy { if (it.video.episode == null) it.id else Triple(it.showKey, it.video.season, it.video.episode) }
    val shows = episodes.groupBy { it.showKey }.mapNotNull { (key, seen) ->
        val show = key?.let(index.showsByKey::get) ?: return@mapNotNull null
        val fallback = TitleNotes.showKey(show.key)
        YearTitleUi(
            card = VideoCardUi(
                id = seen.first().id,
                title = show.title,
                subtitle = if (seen.size == 1) "1 episode" else "${seen.size} episodes",
                artwork = show.card.artwork,
            ),
            showKey = show.key,
            stars = stars(show.meta?.key ?: fallback, fallback),
        ) to seen.size
    }
    return YearReviewUi(
        year = year,
        watchedMs = played.sumOf { item ->
            val length = (item.video.durationMs ?: 0L).coerceAtLeast(0L)
            if (item.video.positionMs > 0L) item.video.positionMs.coerceAtMost(length) else if (item.video.watched) length else 0L
        },
        filmsFinished = films.size,
        episodesFinished = episodes.size,
        shows = shows.sortedWith(compareByDescending<Pair<YearTitleUi, Int>> { it.second }.thenBy { it.first.card.title.lowercase() })
            .take(TOP_TITLES).map { it.first },
        films = films
            .map { film ->
                YearTitleUi(
                    card = film.card.copy(subtitle = film.card.year?.toString().orEmpty(), progress = null, watched = false),
                    stars = stars(TitleNotes.keyOf(film.video), TitleNotes.videoKey(film.id)),
                )
            }
            .sortedByDescending { it.stars ?: 0 }
            .take(TOP_TITLES),
    )
}
