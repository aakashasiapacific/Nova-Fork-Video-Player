package com.aakash.novafork.ui.phone

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aakash.novafork.NovaApp
import com.aakash.novafork.R
import com.aakash.novafork.download.SeasonDownloads
import com.aakash.novafork.download.VideoDownloads
import com.aakash.novafork.ui.common.NovaIcon
import com.aakash.novafork.ui.common.NovaMenuItem
import com.aakash.novafork.ui.model.SeasonUi

/**
 * The season menu's download entries, on phone and tablet: the episodes that aren't on the phone
 * yet, one after another. Not there for a season with nothing to download from a share or server.
 */
@Composable
internal fun SeasonDownloadItems(season: SeasonUi, close: () -> Unit) {
    val context = LocalContext.current
    val ids = season.episodes.map { it.videoId }
    val plan by produceState<SeasonDownloads.Plan?>(null, ids) {
        val graph = (context.applicationContext as? NovaApp)?.graph ?: return@produceState
        value = SeasonDownloads.plan(graph.library, ids)
    }
    val downloads by VideoDownloads.items.collectAsStateWithLifecycle()
    val mine = downloads.filter { it.videoId in ids }
    val missing = plan?.missing.orEmpty()
    if (missing.isEmpty() && mine.isEmpty()) return
    val fetching = mine.any { it.active }
    NovaMenuItem(
        text = {
            Text(
                when {
                    fetching -> "Pause Season Download"
                    mine.isNotEmpty() -> "Resume Season Download"
                    (plan?.onPhone ?: 0) > 0 -> "Download ${missing.size} More"
                    else -> "Download Season"
                },
            )
        },
        leadingIcon = { NovaIcon(if (fetching) R.drawable.ic_pause else R.drawable.ic_download, contentDescription = null) },
        onClick = {
            close()
            if (fetching) {
                VideoDownloads.pause(context, mine.map { it.videoId })
            } else {
                VideoDownloads.start(context, (mine.map { it.videoId } + missing).distinct())
            }
        },
    )
    if (mine.isNotEmpty()) {
        NovaMenuItem(
            text = { Text("Cancel Season Download") },
            leadingIcon = { NovaIcon(R.drawable.ic_close, contentDescription = null) },
            onClick = {
                close()
                VideoDownloads.cancel(context, mine.map { it.videoId })
            },
        )
    }
}
