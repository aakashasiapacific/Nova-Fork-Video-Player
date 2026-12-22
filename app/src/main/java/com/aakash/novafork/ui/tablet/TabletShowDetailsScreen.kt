package com.aakash.novafork.ui.tablet

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aakash.novafork.R
import com.aakash.novafork.ui.adaptive.DeviceLayout
import com.aakash.novafork.ui.adaptive.LocalNovaDimens
import com.aakash.novafork.data.DetailsHeaderStyle
import com.aakash.novafork.ui.common.IosFilledTonalButton
import com.aakash.novafork.ui.common.LocalDetailsHeaderStyle
import com.aakash.novafork.ui.common.CastRow
import com.aakash.novafork.ui.common.GlassCircle
import com.aakash.novafork.ui.common.GreyCaption
import com.aakash.novafork.ui.common.NovaMenuDivider
import com.aakash.novafork.ui.common.RenameTitleDialog
import com.aakash.novafork.ui.common.TitlePersonalRow
import com.aakash.novafork.ui.common.TrailerPill
import com.aakash.novafork.ui.common.MetaBadges
import com.aakash.novafork.ui.common.NovaChip
import com.aakash.novafork.ui.common.NovaDropdownMenu
import com.aakash.novafork.ui.common.NovaIcon
import com.aakash.novafork.ui.common.NovaMenuItem
import com.aakash.novafork.ui.common.EpisodeView
import com.aakash.novafork.ui.common.RatingPill
import com.aakash.novafork.ui.common.VideoMenuBox
import com.aakash.novafork.ui.common.isSet
import com.aakash.novafork.ui.common.WatchedRing
import com.aakash.novafork.ui.common.metaLine
import com.aakash.novafork.ui.model.AppActions
import com.aakash.novafork.ui.model.EpisodeUi
import com.aakash.novafork.ui.model.SeasonUi
import com.aakash.novafork.ui.model.ShowDetailsUi
import com.aakash.novafork.ui.phone.Credits
import com.aakash.novafork.ui.phone.SeasonOptionItems
import com.aakash.novafork.ui.phone.ShowMenuItems

private val EpisodeCellMin = 280.dp
private const val SideBySideMinWidthDp = 720
private val InfoColumnWidth = 380.dp
private val SideBySidePosterWidth = 180.dp

/**
 * The show page on a wide screen: a left column with the poster, info, Play and the season list
 * (scrolls on its own), and the selected season's episodes on the right.
 */
@Composable
private fun ShowSideBySide(
    details: ShowDetailsUi,
    season: SeasonUi?,
    nextUpId: Long?,
    playId: Long?,
    onSelectSeason: (Int) -> Unit,
    onRename: () -> Unit,
    actions: AppActions,
    modifier: Modifier = Modifier,
) {
    val dims = LocalNovaDimens.current
    val seasons = details.seasons
    // Backdrop (Preferences › Appearance › Title page header): no poster above the title.
    val withPoster = LocalDetailsHeaderStyle.current == DetailsHeaderStyle.POSTER_AND_BACKDROP
    Box(modifier.fillMaxSize()) {
        TabletDetailsBackdrop(details.artwork)
        Row(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .width(InfoColumnWidth + dims.gutter)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = dims.gutter,
                        top = statusBarTop() + 12.dp,
                        bottom = navigationBarBottom() + dims.sectionSpacing,
                    ),
            ) {
                TabletBackButton(onClick = actions::back)
                Spacer(Modifier.height(20.dp))
                if (withPoster) {
                    TabletDetailsPoster(details.artwork, details.title, SideBySidePosterWidth)
                    Spacer(Modifier.height(20.dp))
                }
                ShowHeadline(details, actions)
                Spacer(Modifier.height(20.dp))
                ShowActions(details, actions, onRename, onPlay = playId?.let { id -> { actions.play(id) } })
                NextUpLine(details, Modifier.padding(top = 10.dp))
                Spacer(Modifier.height(20.dp))
                ShowText(details, actions)
                if (seasons.size > 1) {
                    Spacer(Modifier.height(28.dp))
                    Text("Seasons", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    seasons.forEach { item ->
                        SeasonListRow(item, selected = item.number == season?.number, onClick = { onSelectSeason(item.number) })
                    }
                }
                // Under the seasons, so a long cast never pushes them out of reach.
                CastRow(details.cast, onPerson = actions::openPerson, gutter = 0.dp, modifier = Modifier.padding(top = 28.dp))
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(EpisodeCellMin),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentPadding = PaddingValues(
                    start = 24.dp,
                    // Clear of the tab bar on the right: the page's picture runs under it, its episodes do not.
                    end = TabletSideBarSpace,
                    top = statusBarTop() + 12.dp,
                    bottom = navigationBarBottom() + dims.sectionSpacing,
                ),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                if (season != null) {
                    item(key = "seasonTitle", span = { GridItemSpan(maxLineSpan) }, contentType = "seasons") {
                        // The seasons are listed on the left; this menu keeps the phone's options for the one shown.
                        SeasonSelector(
                            seasons = seasons,
                            current = season,
                            onSelect = null,
                            actions = actions,
                            modifier = Modifier.padding(top = 2.dp),
                            titleStyle = MaterialTheme.typography.headlineSmall,
                        )
                    }
                    if (season.episodes.isNotEmpty()) {
                        item(key = "playSeason", span = { GridItemSpan(maxLineSpan) }, contentType = "playSeason") {
                            // In portrait the two do not fit side by side: Shuffle goes under Play.
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                AccentPill(onClick = { actions.playSeason(details.key, season.number) }) {
                                    ButtonLabel(R.drawable.ic_play_arrow, if (seasons.size > 1) "Play Season" else "Play All")
                                }
                                AccentPill(onClick = { actions.playSeason(details.key, season.number, shuffle = true) }) {
                                    ButtonLabel(R.drawable.ic_shuffle, "Shuffle")
                                }
                            }
                        }
                    }
                    items(season.listedEpisodes(), key = { "${it.season}:${it.episode}:${it.videoId}" }, contentType = { "episode" }) { episode ->
                        VideoMenuBox(
                            videoId = episode.videoId,
                            title = metaLine(details.title, episode.code, episode.title),
                            actions = actions,
                        ) { openMenu ->
                            TabletEpisodeCard(
                                episode = episode,
                                onClick = { actions.play(episode.videoId) },
                                onLongClick = openMenu,
                                isNextUp = episode.videoId == nextUpId,
                            )
                        }
                    }
                } else {
                    item(key = "noEpisodes", span = { GridItemSpan(maxLineSpan) }, contentType = "empty") {
                        Text(
                            text = "No episodes found for this show.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SeasonListRow(season: SeasonUi, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClickLabel = "Show ${season.title}", onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(season.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            text = season.episodes.size.toString(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        WatchedRing(season, Modifier.padding(start = 12.dp))
    }
}

/**
 * TV show page: full-screen artwork behind a heavy scrim, a header with poster, info and Play
 * next-up, a season selector, and the season's episodes as a grid of 16:9 cards.
 */
@Composable
internal fun TabletShowDetailsScreen(
    details: ShowDetailsUi,
    layout: DeviceLayout,
    actions: AppActions,
    modifier: Modifier = Modifier,
) {
    val dims = LocalNovaDimens.current
    val seasons = details.seasons
    var selectedSeason by rememberSaveable(details.key) {
        mutableIntStateOf(details.nextUp?.season ?: seasons.firstOrNull()?.number ?: 0)
    }
    val season = seasons.firstOrNull { it.number == selectedSeason } ?: seasons.firstOrNull()
    val nextUpId = details.nextUp?.videoId
    val playId = nextUpId ?: seasons.firstOrNull()?.episodes?.firstOrNull()?.videoId

    var renamingTitle by remember { mutableStateOf(false) }
    if (renamingTitle) {
        RenameTitleDialog(
            title = details.title,
            onRename = { actions.setTitleOverride(details.titleKey, it) },
            onDismiss = { renamingTitle = false },
        )
    }
    // Wide screens (tablets in landscape): info and seasons on the left, the season's episodes beside them.
    if (layout.isTablet && LocalConfiguration.current.screenWidthDp >= SideBySideMinWidthDp) {
        ShowSideBySide(
            details = details,
            season = season,
            nextUpId = nextUpId,
            playId = playId,
            onSelectSeason = { selectedSeason = it },
            onRename = { renamingTitle = true },
            actions = actions,
            modifier = modifier,
        )
        return
    }

    Box(modifier.fillMaxSize()) {
        TabletDetailsBackdrop(details.artwork)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(EpisodeCellMin),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = dims.gutter,
                end = TabletSideBarSpace,
                top = statusBarTop() + 12.dp,
                bottom = navigationBarBottom() + dims.sectionSpacing,
            ),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            item(key = "header", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                ShowHeader(
                    details = details,
                    layout = layout,
                    actions = actions,
                    onRename = { renamingTitle = true },
                    onPlay = playId?.let { id -> { actions.play(id) } },
                )
            }
            if (details.cast.isNotEmpty()) {
                item(key = "cast", span = { GridItemSpan(maxLineSpan) }, contentType = "cast") {
                    CastRow(details.cast, onPerson = actions::openPerson, gutter = 0.dp)
                }
            }
            if (season != null) {
                item(key = "seasons", span = { GridItemSpan(maxLineSpan) }, contentType = "seasons") {
                    SeasonSelector(
                        seasons = seasons,
                        current = season,
                        onSelect = { selectedSeason = it },
                        actions = actions,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                if (season.episodes.isNotEmpty()) {
                    item(key = "playSeason", span = { GridItemSpan(maxLineSpan) }, contentType = "playSeason") {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            AccentPill(onClick = { actions.playSeason(details.key, season.number) }) {
                                ButtonLabel(R.drawable.ic_play_arrow, if (seasons.size > 1) "Play Season" else "Play All")
                            }
                            AccentPill(onClick = { actions.playSeason(details.key, season.number, shuffle = true) }) {
                                ButtonLabel(R.drawable.ic_shuffle, "Shuffle")
                            }
                        }
                    }
                }
                items(season.listedEpisodes(), key = { "${it.season}:${it.episode}:${it.videoId}" }, contentType = { "episode" }) { episode ->
                    VideoMenuBox(
                        videoId = episode.videoId,
                        title = metaLine(details.title, episode.code, episode.title),
                        actions = actions,
                    ) { openMenu ->
                        TabletEpisodeCard(
                            episode = episode,
                            onClick = { actions.play(episode.videoId) },
                            onLongClick = openMenu,
                            isNextUp = episode.videoId == nextUpId,
                        )
                    }
                }
            } else {
                item(key = "noEpisodes", span = { GridItemSpan(maxLineSpan) }, contentType = "empty") {
                    Text(
                        text = "No episodes found for this show.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ShowHeader(
    details: ShowDetailsUi,
    layout: DeviceLayout,
    actions: AppActions,
    onRename: () -> Unit,
    onPlay: (() -> Unit)?,
) {
    val dims = LocalNovaDimens.current
    // Backdrop (Preferences › Appearance › Title page header): no poster beside the title.
    val withPoster = LocalDetailsHeaderStyle.current == DetailsHeaderStyle.POSTER_AND_BACKDROP
    Column {
        TabletBackButton(onClick = actions::back)
        Spacer(Modifier.height(if (withPoster) 20.dp else 96.dp))
        if (layout.isExpanded) {
            Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                if (withPoster) TabletDetailsPoster(details.artwork, details.title, dims.detailPosterWidth)
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .widthIn(max = 760.dp),
                ) {
                    ShowHeadline(details, actions)
                    Spacer(Modifier.height(24.dp))
                    ShowActions(details, actions, onRename, onPlay)
                    NextUpLine(details, Modifier.padding(top = 10.dp))
                    Spacer(Modifier.height(24.dp))
                    ShowText(details, actions)
                }
            }
        } else {
            Row(verticalAlignment = Alignment.Bottom) {
                if (withPoster) {
                    TabletDetailsPoster(details.artwork, details.title, CompactDetailPosterWidth)
                    Spacer(Modifier.width(28.dp))
                }
                Column(Modifier.weight(1f)) {
                    ShowHeadline(details, actions)
                    Spacer(Modifier.height(20.dp))
                    ShowActions(details, actions, onRename, onPlay)
                    NextUpLine(details, Modifier.padding(top = 10.dp))
                }
            }
            Spacer(Modifier.height(24.dp))
            ShowText(details, actions)
        }
    }
}

@Composable
private fun ShowHeadline(details: ShowDetailsUi, actions: AppActions) {
    val episodeCount = details.seasons.sumOf { it.episodes.size }
    Column {
        Text(
            text = details.title,
            style = MaterialTheme.typography.displaySmall,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        val meta = metaLine(
            details.year?.toString(),
            if (details.seasons.isNotEmpty()) countLabel(details.seasons.size, "season") else null,
            if (episodeCount > 0) countLabel(episodeCount, "episode") else null,
        )
        val badges = listOfNotNull(details.ageRating)
        if (meta.isNotEmpty() || badges.isNotEmpty() || (details.rating ?: 0f) > 0f) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (meta.isNotEmpty()) {
                    // Gives way to the badges: with large text it wraps, not the rating.
                    Text(
                        meta,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                MetaBadges(badges)
                RatingPill(details.rating)
            }
        }
        if (details.genres.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                details.genres.forEach { TabletTag(it, onClick = { actions.openGenre(it) }) }
            }
        }
        val next = details.nextEpisodeLabel
        if (!next.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(next, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** Play, Trailer and the round "…" with the phone's menu, on one line where they fit. */
@Composable
private fun ShowActions(details: ShowDetailsUi, actions: AppActions, onRename: () -> Unit, onPlay: (() -> Unit)?) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (onPlay != null) {
            TabletPlayButton(label = details.playLabel, onClick = onPlay, progress = details.nextUp?.progress)
        }
        details.trailerUrl?.let { TrailerPill(it, onOpen = actions::openWebPage, modifier = Modifier.align(Alignment.CenterVertically)) }
        var menuOpen by remember { mutableStateOf(false) }
        Box {
            GlassCircle(onClick = { menuOpen = true }, description = "More options", size = 48.dp) {
                NovaIcon(R.drawable.ic_more_vert, contentDescription = null, tint = Color.White)
            }
            NovaDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                ShowMenuItems(details, actions, close = { menuOpen = false }, onRename = onRename)
            }
        }
    }
}

/** Which episode Play plays ("E4 · Woe's Hollow"), small under it as on the phone. */
@Composable
private fun NextUpLine(details: ShowDetailsUi, modifier: Modifier = Modifier) {
    val next = details.nextUp ?: return
    if (next.title.isBlank()) return
    Text(
        text = metaLine(next.code, next.title),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
private fun ShowText(details: ShowDetailsUi, actions: AppActions) {
    Column(Modifier.widthIn(max = 760.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (!details.tagline.isNullOrBlank()) {
            Text(
                text = details.tagline,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (!details.overview.isNullOrBlank()) {
            Text(details.overview, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.widthIn(max = ReadableWidth))
        }
        Credits(
            lines = listOf("Starring" to details.starring, "Created by" to details.createdBy),
            modifier = Modifier.widthIn(max = ReadableWidth),
            onName = actions::openPerson,
        )
        val personal = details.personal
        if (personal.isSet()) TitlePersonalRow(details.title, personal, actions, Modifier.widthIn(max = ReadableWidth))
        details.originalLanguage?.let { GreyCaption("Original language: $it") }
    }
}

/** The episodes as the season menu asks for them; a file listed twice must not crash the grid. */
private fun SeasonUi.listedEpisodes(): List<EpisodeUi> = EpisodeView.arrange(episodes.distinctBy { it.videoId }) { it.watched }

/**
 * Apple TV's season picker, "Season 2 ⌄", opening a menu of the seasons and how their episodes are
 * listed. Without [onSelect], or with one season, the menu has only the options.
 */
@Composable
private fun SeasonSelector(
    seasons: List<SeasonUi>,
    current: SeasonUi,
    onSelect: ((Int) -> Unit)?,
    actions: AppActions,
    modifier: Modifier = Modifier,
    titleStyle: TextStyle = MaterialTheme.typography.titleLarge,
) {
    val pick = onSelect?.takeIf { seasons.size > 1 }
    var open by remember { mutableStateOf(false) }
    Column(modifier) {
        Box {
            Row(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClickLabel = if (pick != null) "Choose a season" else "Episode options") { open = true }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(current.title, style = titleStyle)
                NovaIcon(
                    R.drawable.ic_expand_more,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp).size(20.dp),
                )
            }
            NovaDropdownMenu(expanded = open, onDismissRequest = { open = false }, title = if (pick != null) "Seasons" else null) {
                if (pick != null) {
                    seasons.forEach { season ->
                        NovaMenuItem(
                            text = { Text("${season.title} · ${season.episodes.size}") },
                            trailingIcon = { WatchedRing(season) },
                            checked = season.number == current.number,
                            onClick = {
                                open = false
                                pick(season.number)
                            },
                        )
                    }
                    if (current.episodes.isNotEmpty()) NovaMenuDivider()
                }
                if (current.episodes.isNotEmpty()) SeasonOptionItems(current, actions, close = { open = false })
            }
        }
        GreyCaption(current.summaryCaption)
    }
}

/** Overview text stays at a readable line length (about 70 characters) on a wide screen. */
private val ReadableWidth = 640.dp

/** The season's Play and Shuffle: a grey pill with the accent on icon and label, as on the phone. */
@Composable
private fun AccentPill(onClick: () -> Unit, content: @Composable RowScope.() -> Unit) = IosFilledTonalButton(
    onClick = onClick,
    colors = ButtonDefaults.filledTonalButtonColors(contentColor = MaterialTheme.colorScheme.primary),
    content = content,
)
