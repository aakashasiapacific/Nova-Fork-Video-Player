package com.aakash.novafork.ui.tablet

import com.aakash.novafork.ui.common.TitlePersonalMenuItems
import com.aakash.novafork.ui.common.TitlePersonalRow
import com.aakash.novafork.ui.common.breakableName
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aakash.novafork.R
import com.aakash.novafork.ui.adaptive.DeviceLayout
import com.aakash.novafork.ui.adaptive.LocalNovaDimens
import com.aakash.novafork.data.DetailsHeaderStyle
import com.aakash.novafork.ui.common.GlassCircle
import com.aakash.novafork.ui.common.IosFilledTonalButton
import com.aakash.novafork.ui.common.IosTextButton
import com.aakash.novafork.ui.common.LocalDetailsHeaderStyle
import com.aakash.novafork.ui.common.MetaBadges
import com.aakash.novafork.ui.common.NovaDropdownMenu
import com.aakash.novafork.ui.common.NovaIcon
import com.aakash.novafork.ui.common.NovaMenuItem
import com.aakash.novafork.ui.common.RatingPill
import com.aakash.novafork.ui.common.CastRow
import com.aakash.novafork.ui.common.GreyCaption
import com.aakash.novafork.ui.common.RenameFileDialog
import com.aakash.novafork.ui.common.RenameInLibraryMenuItems
import com.aakash.novafork.ui.common.RenameTitleDialog
import com.aakash.novafork.ui.common.TrailerPill
import com.aakash.novafork.ui.common.RenameFileMenuItem
import com.aakash.novafork.ui.common.RollingText
import com.aakash.novafork.ui.common.isSet
import com.aakash.novafork.ui.common.metaLine
import com.aakash.novafork.ui.common.rememberEndsAt
import com.aakash.novafork.ui.model.AppActions
import com.aakash.novafork.ui.model.MediaKind
import com.aakash.novafork.ui.model.VideoDetailsUi
import com.aakash.novafork.ui.phone.CollectionRow
import com.aakash.novafork.ui.phone.Credits
import com.aakash.novafork.ui.phone.DownloadMenuItem
import com.aakash.novafork.ui.phone.DownloadStatus
import com.aakash.novafork.ui.phone.SharePosterCardItem

/** Compact (portrait) poster width; landscape uses [com.aakash.novafork.ui.adaptive.NovaDimens.detailPosterWidth]. */
internal val CompactDetailPosterWidth = 200.dp

/**
 * Movie / episode / video page: the artwork fills the screen behind a heavy scrim. Landscape puts
 * the poster and file facts in a left column next to the text; portrait stacks them.
 */
@Composable
internal fun TabletVideoDetailsScreen(
    details: VideoDetailsUi,
    layout: DeviceLayout,
    actions: AppActions,
    modifier: Modifier = Modifier,
) {
    val dims = LocalNovaDimens.current
    // Backdrop (Preferences › Appearance › Title page header): no poster beside the title.
    val withPoster = LocalDetailsHeaderStyle.current == DetailsHeaderStyle.POSTER_AND_BACKDROP
    Box(modifier.fillMaxSize()) {
        TabletDetailsBackdrop(details.artwork)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(
                    start = dims.gutter,
                    // Clear of the tab bar on the right: the page's picture runs under it, its rows do not.
                    end = TabletSideBarSpace,
                    top = 12.dp,
                    bottom = navigationBarBottom() + dims.sectionSpacing,
                ),
        ) {
            TabletBackButton(onClick = actions::back)
            Spacer(Modifier.height(if (withPoster) 20.dp else 96.dp))
            if (layout.isExpanded) {
                Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                    Column(
                        Modifier.width(dims.detailPosterWidth),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        if (withPoster) TabletDetailsPoster(details.artwork, details.title, dims.detailPosterWidth)
                        VideoFileCard(details, Modifier.fillMaxWidth())
                    }
                    Column(
                        Modifier
                            .weight(1f, fill = false)
                            .widthIn(max = 760.dp),
                    ) {
                        VideoHeadline(details, actions)
                        Spacer(Modifier.height(28.dp))
                        VideoBody(details, actions)
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.Bottom) {
                    if (withPoster) {
                        TabletDetailsPoster(details.artwork, details.title, CompactDetailPosterWidth)
                        Spacer(Modifier.width(28.dp))
                    }
                    Column(Modifier.weight(1f)) { VideoHeadline(details, actions) }
                }
                Spacer(Modifier.height(28.dp))
                VideoBody(details, actions)
                Spacer(Modifier.height(28.dp))
                VideoFileCard(details, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun VideoHeadline(details: VideoDetailsUi, actions: AppActions) {
    Column {
        Text(
            text = details.title,
            style = MaterialTheme.typography.displaySmall,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        val original = details.originalTitle
        if (!original.isNullOrBlank() && !original.equals(details.title, ignoreCase = true)) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = original,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val meta = metaLine(details.year?.toString(), details.runtimeLabel, details.episodeCode)
        val badges = listOfNotNull(details.ageRating) + details.qualityBadges
        if (meta.isNotEmpty() || badges.isNotEmpty() || (details.rating ?: 0f) > 0f) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (meta.isNotEmpty()) {
                    Text(meta, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    }
}

@Composable
private fun VideoBody(details: VideoDetailsUi, actions: AppActions) {
    val dims = LocalNovaDimens.current
    val isStream = details.kind == MediaKind.STREAM
    var renaming by remember { mutableStateOf(false) }
    var renamingTitle by remember { mutableStateOf(false) }
    if (renamingTitle) {
        RenameTitleDialog(
            title = details.title,
            onRename = { actions.setTitleOverride(details.titleKey, it) },
            onDismiss = { renamingTitle = false },
        )
    }
    if (renaming) {
        RenameFileDialog(
            fileName = details.fileName,
            onRename = { actions.renameVideoFile(details.id, it) },
            onDismiss = { renaming = false },
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TabletPlayButton(label = details.playLabel, onClick = { actions.play(details.id) }, progress = details.progress)
            details.trailerUrl?.let { TrailerPill(it, onOpen = actions::openWebPage, modifier = Modifier.align(Alignment.CenterVertically)) }
            // The rest waits in one round "…", as on the Apple TV app's iPad pages.
            var menuOpen by remember { mutableStateOf(false) }
            Box {
                GlassCircle(onClick = { menuOpen = true }, description = "More options", size = 48.dp) {
                    NovaIcon(R.drawable.ic_more_vert, contentDescription = null, tint = Color.White)
                }
                NovaDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (!isStream) {
                        NovaMenuItem(
                            text = { Text("Identify…") },
                            leadingIcon = { NovaIcon(R.drawable.ic_search, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                actions.identify(details.id)
                            },
                        )
                        NovaMenuItem(
                            text = { Text("Change Artwork…") },
                            leadingIcon = { NovaIcon(R.drawable.ic_image, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                actions.changeArtwork(details.id)
                            },
                        )
                        NovaMenuItem(
                            text = { Text(if (details.watched) "Mark as Unwatched" else "Mark as Watched") },
                            leadingIcon = {
                                NovaIcon(
                                    if (details.watched) R.drawable.ic_visibility_off else R.drawable.ic_check_circle,
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                menuOpen = false
                                actions.setWatched(details.id, !details.watched)
                            },
                        )
                    }
                    NovaMenuItem(
                        text = { Text("Add to Playlist") },
                        leadingIcon = { NovaIcon(R.drawable.ic_playlist_add, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            actions.addToPlaylist(listOf(details.id), details.title)
                        },
                    )
                    if (!isStream) SharePosterCardItem(details, actions, close = { menuOpen = false })
                    TitlePersonalMenuItems(details.title, details.personal, actions, close = { menuOpen = false })
                    DownloadMenuItem(details, close = { menuOpen = false })
                    RenameInLibraryMenuItems(
                        titleKey = details.titleKey,
                        customised = details.titleCustomised,
                        close = { menuOpen = false },
                        onRename = { renamingTitle = true },
                        onReset = { actions.setTitleOverride(details.titleKey, null) },
                    )
                    RenameFileMenuItem(details, close = { menuOpen = false }, onRename = { renaming = true })
                }
            }
        }
        VideoCaptions(details)
        val personal = details.personal
        if (personal.isSet()) TitlePersonalRow(details.title, personal, actions, Modifier.widthIn(max = ReadableWidth))
        DownloadStatus(details, Modifier.widthIn(max = DownloadBarWidth))
        val showKey = details.showKey
        if (details.kind == MediaKind.EPISODE && showKey != null && !details.showTitle.isNullOrBlank()) {
            IosTextButton(onClick = { actions.openShow(showKey) }) {
                ButtonLabel(R.drawable.ic_tv, "From ${details.showTitle}")
                Spacer(Modifier.width(4.dp))
                NovaIcon(R.drawable.ic_chevron_right, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
        if (!details.tagline.isNullOrBlank()) {
            Text(
                text = details.tagline,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (!details.overview.isNullOrBlank()) Text(details.overview, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.widthIn(max = ReadableWidth))
        Credits(
            lines = listOf("Starring" to details.starring, "Director" to details.directedBy),
            modifier = Modifier.widthIn(max = ReadableWidth),
            onName = actions::openPerson,
        )
        val next = details.nextEpisode
        if (next != null) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Next Episode", style = MaterialTheme.typography.titleLarge)
                TabletLandscapeCard(
                    card = next,
                    onClick = { actions.play(next.id) },
                    onLongClick = { actions.openVideo(next.id) },
                    modifier = Modifier.width(dims.landscapeCardWidth),
                )
            }
        }
        CastRow(details.cast, onPerson = actions::openPerson, gutter = 0.dp)
        if (details.collection.isNotEmpty()) {
            // The phone's row, in a column that already has its margins and spacing.
            CompositionLocalProvider(LocalNovaDimens provides dims.copy(gutter = 0.dp, sectionSpacing = 0.dp)) {
                CollectionRow(details, actions)
            }
        }
        if (details.extras.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Extras", style = MaterialTheme.typography.titleLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(dims.rowSpacing)) {
                    items(details.extras, key = { it.id }) { card ->
                        TabletLandscapeCard(
                            card = card,
                            onClick = { actions.play(card.id) },
                            onLongClick = { actions.openVideo(card.id) },
                            modifier = Modifier.width(dims.landscapeCardWidth),
                        )
                    }
                }
            }
        }
    }
}

/** The phone's quiet lines under Play: when it would end, the tracks it has, how often it was played, "Downloaded". */
@Composable
private fun VideoCaptions(details: VideoDetailsUi) {
    val played = if ((details.progress ?: 0f) > 0f) details.positionMs else 0L
    val endsAt = rememberEndsAt(details.durationMs?.takeIf { it > 0L }?.let { it - played })
    val lines = listOfNotNull(details.languageLine, details.historyLine, if (details.downloaded) "Downloaded" else null)
    if (endsAt == null && lines.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (endsAt != null) {
            // Its digits roll as the clock moves the end time on.
            RollingText(endsAt, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        lines.forEach { GreyCaption(it) }
    }
}

private class FileFact(@DrawableRes val icon: Int, val label: String, val value: String)

@Composable
private fun VideoFileCard(details: VideoDetailsUi, modifier: Modifier = Modifier) {
    val facts = listOfNotNull(
        details.fileName.takeIf { it.isNotBlank() }?.let { FileFact(R.drawable.ic_video_file, "File", it) },
        details.location.takeIf { it.isNotBlank() }?.let { FileFact(R.drawable.ic_folder, "Location", it) },
        details.sizeLabel?.takeIf { it.isNotBlank() }?.let { FileFact(R.drawable.ic_sd_storage, "Size", it) },
        details.resolutionLabel?.takeIf { it.isNotBlank() }?.let { FileFact(R.drawable.ic_hd, "Video", it) },
        details.sourceLabel.takeIf { it.isNotBlank() }?.let { FileFact(R.drawable.ic_storage, "Source", it) },
        details.originalLanguage?.let { FileFact(R.drawable.ic_language, "Original Language", it) },
    )
    if (facts.isEmpty()) return
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.78f),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Information", style = MaterialTheme.typography.titleSmall)
            facts.forEach { fact ->
                Row {
                    NovaIcon(
                        fact.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(18.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = fact.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = fact.value.breakableName(),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Overview text stays at a readable line length (about 70 characters) on a wide screen. */
private val ReadableWidth = 640.dp

/** How wide a download's progress line runs. */
private val DownloadBarWidth = 360.dp
