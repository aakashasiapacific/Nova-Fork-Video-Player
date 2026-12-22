package com.aakash.novafork.ui.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aakash.novafork.R
import com.aakash.novafork.download.DownloadItem
import com.aakash.novafork.download.DownloadState
import com.aakash.novafork.download.VideoDownloads
import com.aakash.novafork.ui.adaptive.LocalNovaDimens
import com.aakash.novafork.ui.common.IosProgressBar
import com.aakash.novafork.ui.common.NovaIcon
import com.aakash.novafork.ui.common.NovaMenuItem
import com.aakash.novafork.ui.common.SectionHeader
import com.aakash.novafork.ui.common.fadeEndEdge
import com.aakash.novafork.ui.common.rememberRowSnap
import com.aakash.novafork.ui.model.AppActions
import com.aakash.novafork.ui.model.VideoDetailsUi

/**
 * A movie's TMDB collection ("Dune Collection"): the library's films in it, oldest first, as a
 * row of posters; the film on screen is in it too, so the order reads at a glance.
 */
@Composable
internal fun CollectionRow(details: VideoDetailsUi, actions: AppActions, modifier: Modifier = Modifier) {
    val dims = LocalNovaDimens.current
    val rowState = rememberLazyListState()
    Column(modifier.padding(top = dims.sectionSpacing)) {
        SectionHeader(
            title = details.collectionName ?: "Collection",
            modifier = Modifier.padding(start = dims.gutter, end = dims.gutter, bottom = 10.dp),
        )
        LazyRow(
            state = rowState,
            flingBehavior = rememberRowSnap(rowState),
            modifier = Modifier.fadeEndEdge(rowState),
            contentPadding = PaddingValues(horizontal = dims.gutter),
            horizontalArrangement = Arrangement.spacedBy(dims.rowSpacing),
        ) {
            items(details.collection, key = { it.id }) { card ->
                PhonePosterCard(
                    card = card,
                    onClick = { if (card.id != details.id) actions.openVideo(card.id) },
                    modifier = Modifier.width(dims.posterWidth),
                )
            }
        }
    }
}

/** A movie's trailers, featurettes and other bonus videos as landscape cards; tapping one plays it. */
@Composable
internal fun ExtrasRow(details: VideoDetailsUi, actions: AppActions, modifier: Modifier = Modifier) {
    val dims = LocalNovaDimens.current
    val rowState = rememberLazyListState()
    Column(modifier.padding(top = dims.sectionSpacing)) {
        SectionHeader(
            title = "Extras",
            modifier = Modifier.padding(start = dims.gutter, end = dims.gutter, bottom = 10.dp),
        )
        LazyRow(
            state = rowState,
            flingBehavior = rememberRowSnap(rowState),
            modifier = Modifier.fadeEndEdge(rowState),
            contentPadding = PaddingValues(horizontal = dims.gutter),
            horizontalArrangement = Arrangement.spacedBy(dims.rowSpacing),
        ) {
            items(details.extras, key = { it.id }) { card ->
                PhoneLandscapeCard(
                    card = card,
                    onClick = { actions.play(card.id) },
                    onLongClick = { actions.openVideo(card.id) },
                    title = card.title,
                    subtitle = card.subtitle,
                )
            }
        }
    }
}

/** "Downloading 42%" and its bar while this video copies to the phone, or why it stands still; nothing otherwise. */
@Composable
internal fun DownloadStatus(details: VideoDetailsUi, modifier: Modifier = Modifier) {
    val item = downloadOf(details.id) ?: return
    Column(modifier) {
        Text(
            downloadLabel(item),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val fraction = item.fraction
        // The moving bar is for work under way only.
        if (fraction != null || item.state == DownloadState.RUNNING) {
            IosProgressBar(
                progress = if (fraction != null) ({ fraction }) else null,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/** The unfinished download of [videoId], followed; null when there is none. */
@Composable
private fun downloadOf(videoId: Long): DownloadItem? {
    val downloads by VideoDownloads.items.collectAsStateWithLifecycle()
    return downloads.firstOrNull { it.videoId == videoId }
}

/** "Downloading 42%", "Paused at 42%", "Waiting to download", with the reason when it stopped by itself. */
internal fun downloadLabel(item: DownloadItem): String {
    val percent = item.fraction?.let { "${(it * 100).toInt()}%" }
    val state = when (item.state) {
        DownloadState.WAITING -> "Waiting to download"
        DownloadState.RUNNING -> if (percent != null) "Downloading $percent" else "Downloading…"
        DownloadState.PAUSED, DownloadState.INTERRUPTED -> if (percent != null) "Paused at $percent" else "Download paused"
    }
    return listOfNotNull(state, item.note).joinToString(" · ")
}

/** The title page's menu entry that shares its poster with the title and facts on it. */
@Composable
internal fun SharePosterCardItem(details: VideoDetailsUi, actions: AppActions, close: () -> Unit) {
    NovaMenuItem(
        text = { Text("Share Poster Card") },
        leadingIcon = { NovaIcon(R.drawable.ic_share, contentDescription = null) },
        onClick = {
            close()
            actions.sharePosterCard(
                details.showTitle ?: details.title,
                listOfNotNull(details.episodeCode, details.year?.toString(), details.runtimeLabel).joinToString(" · ").ifBlank { null },
                details.artwork.posterUrl,
            )
        },
    )
}

/** The title page's menu entries that copy a share or server video into Movies/Nova Fork, pause that and go on. */
@Composable
internal fun DownloadMenuItem(details: VideoDetailsUi, close: () -> Unit) {
    if (!details.downloadable) return
    val context = LocalContext.current
    val item = downloadOf(details.id)
    val (label, icon) = when {
        item == null -> "Download" to R.drawable.ic_download
        item.active -> "Pause Download" to R.drawable.ic_pause
        else -> "Resume Download" to R.drawable.ic_download
    }
    NovaMenuItem(
        text = { Text(label) },
        leadingIcon = { NovaIcon(icon, contentDescription = null) },
        onClick = {
            close()
            if (item?.active == true) VideoDownloads.pause(context, details.id) else VideoDownloads.start(context, details.id)
        },
    )
    if (item != null) {
        NovaMenuItem(
            text = { Text("Cancel Download") },
            leadingIcon = { NovaIcon(R.drawable.ic_close, contentDescription = null) },
            onClick = {
                close()
                VideoDownloads.cancel(context, details.id)
            },
        )
    }
}
