package com.aakash.novafork.ui.settings

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aakash.novafork.R
import com.aakash.novafork.download.DownloadItem
import com.aakash.novafork.download.VideoDownloads
import com.aakash.novafork.ui.common.IosIconButton
import com.aakash.novafork.ui.common.NovaIcon
import com.aakash.novafork.ui.common.SwipeToDelete
import com.aakash.novafork.ui.common.IosColors
import com.aakash.novafork.ui.model.AppActions
import com.aakash.novafork.ui.phone.downloadLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One video downloaded into Movies/Nova Fork. */
internal class DownloadedVideo(val id: Long, val name: String, val size: Long)

/**
 * Preferences › Sources › Downloads (owner: a Storage page): what was downloaded from network
 * shares into Movies/Nova Fork, each with its size, what is still on its way with how much of it
 * has arrived, and the total. Swiping one left removes that downloaded copy only; the original on
 * the share is never touched.
 */
internal fun downloadsGroup(actions: AppActions): SettingsGroup = SettingsGroup(
    key = "downloads",
    title = "Downloads",
    rows = listOf(SettingsRow("downloads", "Downloads", R.drawable.ic_storage) { shape -> DownloadsList(shape, actions) }),
    footer = "Copies from network shares, kept in Movies/Nova Fork. Swipe left to remove one or cancel its download; the original stays.",
)

@Composable
private fun DownloadsList(shape: Shape, actions: AppActions) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    val unfinished by VideoDownloads.items.collectAsStateWithLifecycle()
    // Read again when one is finished.
    val downloads by produceState<List<DownloadedVideo>?>(null, reload, unfinished.size) {
        value = withContext(Dispatchers.IO) { loadDownloads(context) }
    }
    DownloadRows(
        shape = shape,
        unfinished = unfinished,
        finished = downloads ?: return,
        onToggle = { item -> if (item.active) VideoDownloads.pause(context, item.videoId) else VideoDownloads.start(context, item.videoId) },
        onCancel = { item -> VideoDownloads.cancel(context, item.videoId) },
        onRemove = { video ->
            scope.launch {
                // Deleting a film of several GB can take a second or more.
                if (withContext(Dispatchers.IO) { removeDownload(context, video.id) }) {
                    reload++
                    actions.refreshQuietly()
                } else {
                    actions.showMessage("Couldn't remove it — remove it from the Files app")
                }
            }
        },
    )
}

@Composable
internal fun DownloadRows(
    shape: Shape,
    unfinished: List<DownloadItem>,
    finished: List<DownloadedVideo>,
    onToggle: (DownloadItem) -> Unit,
    onCancel: (DownloadItem) -> Unit,
    onRemove: (DownloadedVideo) -> Unit,
) {
    val context = LocalContext.current
    Column {
        if (finished.isEmpty() && unfinished.isEmpty()) {
            RowSurface(shape = shape) {
                RowTitle("Nothing downloaded", Modifier.weight(1f))
            }
            return@Column
        }
        RowSurface(shape = shape) {
            RowTitle("Total", Modifier.weight(1f))
            // The parts that have arrived take their room too.
            RowValue(Formatter.formatShortFileSize(context, finished.sumOf { it.size } + unfinished.sumOf { it.copied }))
        }
        unfinished.forEach { item ->
            RowSeparator(start = 16.dp)
            SwipeToDelete(onDelete = { onCancel(item) }, label = "Cancel", background = IosColors.GroupedCard) {
                RowSurface(shape = shape) {
                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                        RowTitle(item.title.ifEmpty { "Video" })
                        Text(
                            text = listOfNotNull(sizeLabel(context, item), downloadLabel(item)).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = IosColors.SecondaryLabel,
                            maxLines = 3,
                        )
                    }
                    IosIconButton(onClick = { onToggle(item) }) {
                        NovaIcon(
                            if (item.active) R.drawable.ic_pause else R.drawable.ic_download,
                            contentDescription = if (item.active) "Pause ${item.title}" else "Resume ${item.title}",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
        finished.forEach { video ->
            RowSeparator(start = 16.dp)
            SwipeToDelete(onDelete = { onRemove(video) }, label = "Remove", background = IosColors.GroupedCard) {
                RowSurface(shape = shape) {
                    RowTitle(video.name, Modifier.weight(1f))
                    RowValue(Formatter.formatShortFileSize(context, video.size))
                }
            }
        }
    }
}

/** "412 MB of 1.3 GB"; null before anything has arrived. */
private fun sizeLabel(context: Context, item: DownloadItem): String? {
    if (item.copied <= 0) return null
    val copied = Formatter.formatShortFileSize(context, item.copied)
    return if (item.total > 0) "$copied of ${Formatter.formatShortFileSize(context, item.total)}" else copied
}

/** The videos in Movies/Nova Fork, largest first. */
private fun loadDownloads(context: Context): List<DownloadedVideo> {
    val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    val folder = Environment.DIRECTORY_MOVIES + "/" + FOLDER
    val (selection, args) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?" to arrayOf("$folder%")
    } else {
        @Suppress("DEPRECATION")
        "${MediaStore.MediaColumns.DATA} LIKE ?" to arrayOf("%/$folder/%")
    }
    val projection = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE)
    return try {
        context.contentResolver.query(collection, projection, selection, args, "${MediaStore.MediaColumns.SIZE} DESC")?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(DownloadedVideo(cursor.getLong(0), cursor.getString(1).orEmpty(), cursor.getLong(2)))
                }
            }
        }.orEmpty()
    } catch (e: SecurityException) {
        emptyList()
    }
}

/** Removes the downloaded copy [id] (one the app wrote, so no permission is asked); false if it can't. */
private fun removeDownload(context: Context, id: Long): Boolean = try {
    val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
    context.contentResolver.delete(uri, null, null) > 0
} catch (e: SecurityException) {
    false
}

private const val FOLDER = "Nova Fork"
