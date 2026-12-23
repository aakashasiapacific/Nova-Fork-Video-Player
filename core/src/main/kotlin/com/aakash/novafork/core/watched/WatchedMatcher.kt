package com.aakash.novafork.core.watched

import com.aakash.novafork.core.match.TitleMatcher
import kotlin.math.abs

/** A film or an episode of the library, as [WatchedMatcher] compares it. */
data class LibraryTitle(
    val videoId: Long,
    val isShow: Boolean,
    /** The same for every copy of a film and every episode of a show. */
    val key: String,
    /** The names it goes by: shown, original, from the file. */
    val names: List<String>,
    val year: Int?,
    val tmdbId: Int? = null,
    val imdbId: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    /** Last episode of a file that holds several. */
    val episodeEnd: Int? = null,
)

/** What a watched list found in the library. */
class WatchedMatch(
    /** Every video named by the list, whether or not it is marked watched already. */
    val videoIds: Set<Long>,
    /** Films and episodes of the list that are in the library. */
    val matchedCount: Int,
    /** The rest, for people: "Heat (1995)", "Lost (2004) · 12 episodes". */
    val unmatched: List<String>,
)

/**
 * Finds a watched list's titles in the library: by TMDB id, then IMDb id, then the same title with
 * the same year (one off is accepted when no other film of that name is closer: release dates
 * differ by country). A title without a year counts only when the library has one of that name.
 * Two ids that differ are two titles, whatever their names.
 */
object WatchedMatcher {
    fun match(watched: List<WatchedTitle>, library: List<LibraryTitle>): WatchedMatch {
        val movies = Shelf(library.filter { !it.isShow })
        val shows = Shelf(library.filter { it.isShow })
        val ids = LinkedHashSet<Long>()
        var matched = 0
        val missing = LinkedHashMap<String, Int?>()
        for (item in watched) {
            val found = (if (item.isShow) shows else movies).find(item)
            val videos = if (item.isShow) episodesOf(found, item) else found
            if (videos.isNotEmpty()) {
                matched++
                videos.mapTo(ids) { it.videoId }
            } else {
                val name = if (item.year != null) "${item.title} (${item.year})" else item.title
                missing[name] = if (item.episode == null) missing[name] else (missing[name] ?: 0) + 1
            }
        }
        val lines = missing.map { (name, episodes) ->
            if (episodes == null) name else "$name · $episodes ${if (episodes == 1) "episode" else "episodes"}"
        }
        return WatchedMatch(ids, matched, lines.sortedBy { it.lowercase() })
    }

    /**
     * The files of [show] with the episode [wanted]. Files numbered through ("Frieren - 12", no
     * season) are compared by that number, only when all the show's files are and one file has it.
     */
    private fun episodesOf(show: List<LibraryTitle>, wanted: WatchedTitle): List<LibraryTitle> {
        val placed = show.filter { it.holds(wanted.season, wanted.episode) }
        val number = wanted.absolute
        if (placed.isNotEmpty() || number == null || show.any { it.season != null }) return placed
        return show.filter { file -> file.episode?.let { number in it..(file.episodeEnd ?: it) } == true }.takeIf { it.size == 1 }.orEmpty()
    }

    private fun LibraryTitle.holds(wantedSeason: Int?, wantedEpisode: Int?): Boolean {
        val first = episode ?: return false
        return wantedSeason != null && wantedEpisode != null && season == wantedSeason && wantedEpisode in first..(episodeEnd ?: first)
    }

    private class Shelf(items: List<LibraryTitle>) {
        private val byKey = items.groupBy { it.key }
        private val byTmdb = items.filter { it.tmdbId != null }.groupBy { it.tmdbId }
        private val byImdb = items.filter { it.imdbId != null }.groupBy { it.imdbId }
        private val byName: Map<String, List<LibraryTitle>> = HashMap<String, MutableList<LibraryTitle>>().also { map ->
            for (item in items) {
                for (name in item.names.map(TitleMatcher::normalize).filter { it.isNotEmpty() }.distinct()) {
                    map.getOrPut(name) { ArrayList() }.add(item)
                }
            }
        }

        /** Every copy of the film, or episode of the show, [wanted] names. */
        fun find(wanted: WatchedTitle): List<LibraryTitle> {
            wanted.tmdbId?.let { byTmdb[it] }?.let { return it }
            wanted.imdbId?.let { byImdb[it] }?.let { return it }
            val named = byName[TitleMatcher.normalize(wanted.title)].orEmpty().filterNot { it.contradicts(wanted) }
            val year = wanted.year
            val exact = if (year == null) emptyList() else named.filter { it.year == year }
            val chosen = exact.ifEmpty {
                named.filter { other -> year == null || other.year == null || abs(other.year - year) <= 1 }
            }
            // Unmatched copies of one film each have a key of their own; two TMDB films of one name and
            // year can't be told apart, nor can films of one name from two years.
            val key = chosen.mapTo(HashSet()) { it.key }.singleOrNull()
                ?: return chosen.takeIf { films -> films.mapNotNull { it.tmdbId }.distinct().size <= 1 && films.distinctBy { it.year }.size <= 1 }.orEmpty()
            return byKey.getValue(key)
        }

        private fun LibraryTitle.contradicts(wanted: WatchedTitle): Boolean =
            (tmdbId != null && wanted.tmdbId != null) || (imdbId != null && wanted.imdbId != null)
    }
}
