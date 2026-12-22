package com.aakash.novafork.ui.model

import androidx.compose.runtime.Immutable

/** Import Watched: what the last file found in the library. */
@Immutable
data class ImportWatchedUi(
    val working: Boolean = false,
    /** The file read last; null before the first. */
    val fileName: String? = null,
    /** Films and episodes the file names. */
    val listed: Int = 0,
    /** Of those, the ones in the library. */
    val matched: Int = 0,
    /** Videos marked watched just now; the rest of the matched ones were already. */
    val marked: Int = 0,
    /** Matched videos being watched right now: their resume point stays, so they are not marked. */
    val partway: Int = 0,
    /** "Heat (1995)", "Lost (2004) · 12 episodes". */
    val unmatched: List<String> = emptyList(),
    val error: String? = null,
)

enum class MatchRowState { SEARCHING, READY, NOTHING_FOUND, MATCHING, MATCHED }

/** One unidentified film (all its copies) or show on the Match Files page, with TMDB's best answers. */
@Immutable
data class MatchRowUi(
    val key: String,
    /** What Identify is given: a file of it. More than one = copies of the same film. */
    val videoIds: List<Long>,
    val isShow: Boolean,
    val fileName: String,
    /** What the file name says: the title and year searched for. */
    val title: String,
    val year: Int? = null,
    val state: MatchRowState = MatchRowState.SEARCHING,
    val options: List<IdentifyResultUi> = emptyList(),
    val choice: IdentifyResultUi? = null,
    val selected: Boolean = false,
)

@Immutable
data class MatchFilesUi(
    val rows: List<MatchRowUi> = emptyList(),
    /** Matching the ticked ones. */
    val running: Boolean = false,
    val error: String? = null,
) {
    val selected: List<MatchRowUi> get() = rows.filter { it.selected && it.choice != null && it.state == MatchRowState.READY }
}

/** A film or show on the Year in Review page; [card] opens it, a show by [showKey]. */
@Immutable
data class YearTitleUi(val card: VideoCardUi, val showKey: String? = null, val stars: Int? = null)

/** One year, from each video's last viewing (see com.aakash.novafork.ui.yearReviews). */
@Immutable
data class YearReviewUi(
    val year: Int,
    val watchedMs: Long,
    val filmsFinished: Int,
    val episodesFinished: Int,
    /** Most episodes finished first. */
    val shows: List<YearTitleUi> = emptyList(),
    /** The user's best rated first, then the latest. */
    val films: List<YearTitleUi> = emptyList(),
)
