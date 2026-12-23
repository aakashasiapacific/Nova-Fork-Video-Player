package com.aakash.novafork.ui.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aakash.novafork.R
import com.aakash.novafork.core.parse.NameExample
import com.aakash.novafork.core.parse.NameExamples
import com.aakash.novafork.core.parse.ParsedKind
import com.aakash.novafork.core.parse.ParsedName
import com.aakash.novafork.ui.adaptive.LocalNovaDimens
import com.aakash.novafork.ui.common.EndOfListGap
import com.aakash.novafork.ui.common.FadingText
import com.aakash.novafork.ui.common.GreyCaption
import com.aakash.novafork.ui.common.IosButton
import com.aakash.novafork.ui.common.IosColors
import com.aakash.novafork.ui.common.IosSheet
import com.aakash.novafork.ui.common.IosSpinner
import com.aakash.novafork.ui.common.IosTextButton
import com.aakash.novafork.ui.common.LocalBottomBarSpace
import com.aakash.novafork.ui.common.NovaIcon
import com.aakash.novafork.ui.common.PosterArt
import com.aakash.novafork.ui.common.Stars
import com.aakash.novafork.ui.model.AppActions
import com.aakash.novafork.ui.model.AppUiState
import com.aakash.novafork.ui.model.Artwork
import com.aakash.novafork.ui.model.IdentifyResultUi
import com.aakash.novafork.ui.model.ImportWatchedUi
import com.aakash.novafork.ui.model.MatchRowState
import com.aakash.novafork.ui.model.MatchRowUi
import com.aakash.novafork.ui.model.Route
import com.aakash.novafork.ui.model.YearReviewUi
import com.aakash.novafork.ui.model.YearTitleUi
import com.aakash.novafork.ui.model.watchTimeLabel
import com.aakash.novafork.ui.settings.CardCorner
import com.aakash.novafork.ui.settings.ChoiceRow
import com.aakash.novafork.ui.settings.GroupFooter
import com.aakash.novafork.ui.settings.GroupHeader
import com.aakash.novafork.ui.settings.InfoRow
import com.aakash.novafork.ui.settings.Option
import com.aakash.novafork.ui.settings.RowSeparator
import com.aakash.novafork.ui.settings.RowSurface
import com.aakash.novafork.ui.settings.RowTitle
import com.aakash.novafork.ui.settings.SettingsCard
import com.aakash.novafork.ui.theme.NovaColors

/** Lines stay a readable length on a tablet. */
private val PageWidth = 720.dp

/** Pages of grouped cards keep Preferences' margin, which they are opened from; pages of posters the library's. */
private val CardMargin = 16.dp
private val PageButtonHeight = 50.dp
private val PosterShape = RoundedCornerShape(8.dp)

/** The library's small pages under Preferences, the same on phone and tablet. */
@Composable
internal fun LibraryToolPage(state: AppUiState, actions: AppActions, modifier: Modifier = Modifier) {
    when (state.route) {
        Route.NameHelp -> NameHelpPage(actions, modifier)
        Route.ImportWatched -> ImportWatchedPage(actions, modifier)
        Route.MatchFiles -> MatchFilesPage(state, actions, modifier)
        Route.YearInReview -> YearInReviewPage(state.yearReviews, actions, modifier)
        else -> Unit
    }
}

@Composable
private fun ToolPage(title: String, actions: AppActions, modifier: Modifier, margin: Dp = LocalNovaDimens.current.gutter, content: LazyListScope.() -> Unit) {
    Column(modifier.fillMaxSize()) {
        PhoneTopBar(title = title, onBack = actions::back)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = PageWidth).fillMaxSize(),
                contentPadding = PaddingValues(
                    start = margin,
                    end = margin,
                    top = 12.dp,
                    bottom = EndOfListGap + LocalBottomBarSpace.current,
                ),
                content = content,
            )
        }
    }
}

// File Names

@Composable
private fun NameHelpPage(actions: AppActions, modifier: Modifier) = ToolPage("File Names", actions, modifier, CardMargin) {
    items(NameExamples.groups, key = { it.title }) { group ->
        Column(Modifier.padding(bottom = 24.dp)) {
            GroupHeader(group.title)
            SettingsCard {
                group.examples.forEachIndexed { index, example ->
                    if (index > 0) RowSeparator(start = 16.dp)
                    ExampleRow(example)
                }
            }
            GroupFooter(group.tip)
        }
    }
}

@Composable
private fun ExampleRow(example: NameExample) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(example.path, style = MaterialTheme.typography.bodyMedium, color = IosColors.SecondaryLabel)
        Spacer(Modifier.height(2.dp))
        Text(readingOf(example.reads), style = MaterialTheme.typography.bodyLarge)
    }
}

/** "Heat · 1995", "The Office · Season 1, Episode 2 · Diversity Day". */
internal fun readingOf(name: ParsedName): String {
    if (name.kind == ParsedKind.UNKNOWN) return "Home video"
    val season = name.season
    val episode = name.episode
    val end = name.episodeEnd
    return listOfNotNull(
        name.title,
        name.year?.toString(),
        when {
            name.absoluteEpisode != null -> "Episode ${name.absoluteEpisode}"
            season == null || episode == null -> null
            end != null -> "Season $season, Episodes $episode to $end"
            else -> "Season $season, Episode $episode"
        },
        name.airDate?.let { "Aired $it" },
        name.episodeTitle,
    ).joinToString(" · ")
}

// Import Watched

@Composable
private fun ImportWatchedPage(actions: AppActions, modifier: Modifier) {
    val state by actions.importWatchedState().collectAsState()
    ToolPage("Import Watched", actions, modifier, CardMargin) {
        item(key = "about") {
            GreyCaption(
                "Marks as watched what a Letterboxd or Trakt export lists: Letterboxd's CSV or zip, Trakt's JSON of watched " +
                    "movies, watched shows or history. Nothing is ever marked unwatched.",
            )
            Spacer(Modifier.height(16.dp))
            IosButton(onClick = actions::importWatched, enabled = !state.working, modifier = Modifier.fillMaxWidth().height(PageButtonHeight)) {
                if (state.working) IosSpinner(Modifier.size(20.dp)) else Text("Choose a File")
            }
            val error = state.error
            if (error != null) {
                Spacer(Modifier.height(12.dp))
                Text(error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
        }
        if (state.fileName != null) importResult(state)
    }
}

private fun LazyListScope.importResult(state: ImportWatchedUi) {
    item(key = "result") {
        Column(Modifier.padding(top = 24.dp)) {
            GroupHeader(state.fileName.orEmpty().ifBlank { "Result" })
            SettingsCard {
                InfoRow(RectangleShape, R.drawable.ic_check_circle, "In Your Library", "${state.matched} of ${state.listed}")
                RowSeparator()
                InfoRow(RectangleShape, R.drawable.ic_done_all, "Marked as Watched", state.marked.toString())
            }
            GroupFooter(
                when (state.partway) {
                    0 -> "What was watched already stayed as it was."
                    1 -> "1 video you are partway through was left alone, so it still resumes."
                    else -> "${state.partway} videos you are partway through were left alone, so they still resume."
                },
            )
        }
    }
    if (state.unmatched.isEmpty()) return
    item(key = "missing") {
        Box(Modifier.padding(top = 24.dp)) { GroupHeader("Not Found · ${state.unmatched.size}") }
    }
    itemsIndexed(state.unmatched) { index, line ->
        // One card like the others, built row by row: the list can run to hundreds.
        val top = if (index == 0) CardCorner else 0.dp
        val bottom = if (index == state.unmatched.lastIndex) CardCorner else 0.dp
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
                .background(IosColors.GroupedCard),
        ) {
            if (index > 0) RowSeparator(start = 16.dp)
            Text(line, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp))
        }
    }
}

// Match Files

@Composable
private fun MatchFilesPage(state: AppUiState, actions: AppActions, modifier: Modifier) {
    val matching by actions.matchFilesState().collectAsState()
    // Identifying one by hand, or a scan, changes what is left to match.
    LaunchedEffect(state.health.matchable) { actions.openMatchFiles() }
    var choosing by rememberSaveable { mutableStateOf<String?>(null) }
    if (matching.rows.isEmpty()) {
        Column(modifier.fillMaxSize()) {
            PhoneTopBar(title = "Match Files", onBack = actions::back)
            CenteredScrollable { PhoneEmptyLine("Every movie and show has its details") }
        }
        return
    }
    val selected = matching.selected
    val ready = matching.rows.count { it.state == MatchRowState.READY }
    ToolPage("Match Files", actions, modifier) {
        item(key = "about") {
            GreyCaption("TMDB's best answer for each file. Those that agree with the file's name are ticked; check the rest.")
            val error = matching.error
            if (error != null) {
                Text(
                    error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IosButton(
                    onClick = actions::matchSelected,
                    enabled = selected.isNotEmpty() && !matching.running,
                    modifier = Modifier.weight(1f).height(PageButtonHeight),
                ) {
                    if (matching.running) IosSpinner(Modifier.size(20.dp)) else Text(if (selected.isEmpty()) "Match" else "Match ${selected.size}")
                }
                Spacer(Modifier.width(8.dp))
                val all = ready > 0 && selected.size == ready
                IosTextButton(onClick = { actions.selectAllMatches(!all) }, enabled = ready > 0 && !matching.running) {
                    Text(if (all) "Deselect All" else "Select All")
                }
            }
        }
        items(matching.rows, key = { it.key }) { row ->
            MatchRow(
                row = row,
                waiting = matching.error == null,
                enabled = !matching.running,
                onToggle = { actions.toggleMatch(row.key) },
                onOther = { if (row.options.isEmpty()) actions.identify(row.videoIds.first()) else choosing = row.key },
            )
        }
    }
    val open = matching.rows.firstOrNull { it.key == choosing } ?: return
    IosSheet(onDismissRequest = { choosing = null }, title = "Choose a Match", subtitle = open.fileName) { close ->
        LazyColumn(Modifier.heightIn(max = 480.dp), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            items(open.options, key = { "${it.isTv}:${it.tmdbId}" }) { option ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            actions.chooseMatch(open.key, option)
                            close()
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChoicePoster(option)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(nameOf(option), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        option.overview?.takeIf { it.isNotBlank() }?.let {
                            FadingText(it, MaterialTheme.typography.bodySmall, IosColors.SecondaryLabel, lines = 2)
                        }
                    }
                    if (option == open.choice) NovaIcon(R.drawable.ic_check, contentDescription = "Selected", tint = NovaColors.IosBlue, modifier = Modifier.size(18.dp))
                }
            }
            item(key = "search") {
                IosTextButton(
                    onClick = {
                        choosing = null
                        actions.identify(open.videoIds.first())
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Search for Another") }
            }
        }
    }
}

@Composable
private fun MatchRow(row: MatchRowUi, waiting: Boolean, enabled: Boolean, onToggle: () -> Unit, onOther: () -> Unit) {
    val choice = row.choice
    val ready = row.state == MatchRowState.READY
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .toggleable(value = row.selected, enabled = enabled && ready, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            when {
                row.state == MatchRowState.MATCHING || (row.state == MatchRowState.SEARCHING && waiting) -> IosSpinner(Modifier.size(18.dp))
                row.state == MatchRowState.MATCHED ->
                    NovaIcon(R.drawable.ic_check, contentDescription = "Matched", tint = IosColors.SecondaryLabel, modifier = Modifier.size(20.dp))
                ready -> SelectionCircle(row.selected)
            }
        }
        Spacer(Modifier.width(10.dp))
        if (choice != null) ChoicePoster(choice) else EmptyPoster()
        Column(Modifier.weight(1f).padding(start = 12.dp, end = 4.dp)) {
            Text(
                text = when {
                    choice != null -> nameOf(choice)
                    row.state == MatchRowState.NOTHING_FOUND -> "Nothing found"
                    else -> row.year?.let { "${row.title} ($it)" } ?: row.title
                },
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                // Whole: the name is what a match is judged by.
                text = row.fileName,
                style = MaterialTheme.typography.bodySmall,
                color = IosColors.SecondaryLabel,
            )
        }
        if (ready || row.state == MatchRowState.NOTHING_FOUND) {
            IosTextButton(onClick = onOther, enabled = enabled) { Text(if (ready) "Change" else "Search") }
        }
    }
}

@Composable
private fun SelectionCircle(selected: Boolean) {
    if (selected) {
        NovaIcon(R.drawable.ic_check_circle, contentDescription = null, tint = NovaColors.IosBlue, modifier = Modifier.size(24.dp))
    } else {
        NovaIcon(R.drawable.ic_circle_outline, contentDescription = null, tint = IosColors.TertiaryLabel, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun ChoicePoster(option: IdentifyResultUi) = PosterArt(
    artwork = Artwork(posterUrl = option.posterUrl, seed = option.title),
    title = option.title,
    modifier = Modifier.size(width = 46.dp, height = 69.dp).clip(PosterShape),
    showTitleOnPlaceholder = false,
)

/** Where a poster will be, or none was found: a quiet dark one, so the row has no hole. */
@Composable
private fun EmptyPoster() = Box(
    Modifier.size(width = 46.dp, height = 69.dp).clip(PosterShape).background(IosColors.GroupedCard),
    contentAlignment = Alignment.Center,
) {
    NovaIcon(R.drawable.ic_movie, contentDescription = null, tint = IosColors.TertiaryLabel, modifier = Modifier.size(20.dp))
}

private fun nameOf(option: IdentifyResultUi): String = option.year?.let { "${option.title} ($it)" } ?: option.title

// Year in Review

@Composable
private fun YearInReviewPage(reviews: List<YearReviewUi>, actions: AppActions, modifier: Modifier) {
    var year by rememberSaveable { mutableStateOf<Int?>(null) }
    val review = reviews.firstOrNull { it.year == year } ?: reviews.firstOrNull()
    if (review == null) {
        Column(modifier.fillMaxSize()) {
            PhoneTopBar(title = "Year in Review", onBack = actions::back)
            CenteredScrollable { PhoneEmptyLine("Nothing played yet") }
        }
        return
    }
    val years = remember(reviews) { reviews.map { Option(it.year, it.year.toString()) } }
    ToolPage("Year in Review", actions, modifier) {
        item(key = "numbers") {
            SettingsCard {
                if (years.size > 1) {
                    ChoiceRow(RectangleShape, R.drawable.ic_event, "Year", years, review.year, onSelect = { year = it })
                } else {
                    InfoRow(RectangleShape, R.drawable.ic_event, "Year", review.year.toString())
                }
                RowSeparator()
                InfoRow(RectangleShape, R.drawable.ic_timer, "Watched", watchTimeLabel(review.watchedMs))
                RowSeparator()
                InfoRow(RectangleShape, R.drawable.ic_movie, "Movies Finished", review.filmsFinished.toString())
                RowSeparator()
                InfoRow(RectangleShape, R.drawable.ic_tv, "Episodes Finished", review.episodesFinished.toString())
            }
            GroupFooter(
                "Each video counts once, in the year you last played it: the app keeps the last time, not every time. " +
                    "Titles you only marked as watched are not counted.",
            )
        }
        if (review.shows.isNotEmpty()) item(key = "shows") { YearRow("Top Shows", review.shows, actions) }
        if (review.films.isNotEmpty()) {
            item(key = "films") { YearRow(if (review.films.any { it.stars != null }) "Top Movies" else "Movies", review.films, actions) }
        }
    }
}

@Composable
private fun YearRow(title: String, titles: List<YearTitleUi>, actions: AppActions) {
    Column(Modifier.padding(top = 28.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(10.dp))
        // Out to the page's edges, as every other shelf scrolls.
        val gutter = LocalNovaDimens.current.gutter
        LazyRow(
            modifier = Modifier.layout { measurable, constraints ->
                val side = gutter.roundToPx()
                val wide = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + side * 2))
                layout(constraints.maxWidth, wide.height) { wide.place(-side, 0) }
            },
            contentPadding = PaddingValues(horizontal = gutter),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(titles, key = { it.showKey ?: it.card.id.toString() }) { item ->
                Column(Modifier.width(112.dp)) {
                    PhonePosterCard(
                        card = item.card,
                        onClick = { item.showKey?.let(actions::openShow) ?: actions.openVideo(item.card.id) },
                        terse = true,
                    )
                    item.stars?.let { Stars(it, 12.dp, Modifier.padding(top = 4.dp)) }
                }
            }
        }
    }
}
