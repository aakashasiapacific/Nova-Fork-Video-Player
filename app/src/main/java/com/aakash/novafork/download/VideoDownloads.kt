package com.aakash.novafork.download

import android.content.Context
import android.content.Intent
import android.util.Log
import com.aakash.novafork.NovaApp
import com.aakash.novafork.data.db.SourceType
import com.aakash.novafork.sources.RemoteFiles
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Copies of network videos made on the phone (owner): a video on a share or a media server is
 * downloaded into Movies/Nova Fork by [DownloadService], where the device scan finds it, to watch
 * without the network. [items] tells the title's page and the Downloads list how far each one is.
 * The list is kept in a file: a paused download can be resumed, and an interrupted one goes on,
 * after the app was closed.
 */
@OptIn(ExperimentalCoroutinesApi::class)
object VideoDownloads {
    private const val TAG = "VideoDownloads"
    private const val FILE = "downloads.json"

    /** One at a time, so that a later list is never overwritten by an earlier one. */
    private val disk = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + disk)

    @Volatile
    private var loaded = false

    private val _items = MutableStateFlow<List<DownloadItem>>(emptyList())

    /** Downloads that aren't finished, in the order they were asked for. */
    val items: StateFlow<List<DownloadItem>> = _items.asStateFlow()

    /**
     * Whether a video of [type] can be downloaded: SMB shares (read with smbj) and the sources the
     * app plays over plain HTTP (WebDAV, UPnP and the media servers, which hand out the original
     * file). FTP, SFTP and NFS only play through libVLC's own modules; streams are often live.
     */
    fun canDownload(type: SourceType?): Boolean = RemoteFiles.canRead(type)

    /** Downloads [videoIds] one after another; one already on its way goes on if it was stopped. */
    fun start(context: Context, videoIds: List<Long>) {
        if (videoIds.isEmpty()) return
        send(context, DownloadService.ACTION_START) { putExtra(DownloadService.EXTRA_VIDEO_IDS, videoIds.toLongArray()) }
    }

    fun start(context: Context, videoId: Long) = start(context, listOf(videoId))

    /** Stops [videoIds] and keeps what has arrived. */
    fun pause(context: Context, videoIds: List<Long>) =
        send(context, DownloadService.ACTION_PAUSE) { putExtra(DownloadService.EXTRA_VIDEO_IDS, videoIds.toLongArray()) }

    fun pause(context: Context, videoId: Long) = pause(context, listOf(videoId))

    /** Stops [videoIds] and removes what has arrived. */
    fun cancel(context: Context, videoIds: List<Long>) =
        send(context, DownloadService.ACTION_CANCEL) { putExtra(DownloadService.EXTRA_VIDEO_IDS, videoIds.toLongArray()) }

    fun cancel(context: Context, videoId: Long) = cancel(context, listOf(videoId))

    /** The app came on screen: what was interrupted goes on (Android only lets a download start then). */
    fun onAppOpened(context: Context) {
        val app = context.applicationContext
        scope.launch {
            load(app)
            val graph = (app as? NovaApp)?.graph ?: return@launch
            // Nothing to go on with yet: the network's return asks again.
            if (!graph.network.isConnected || graph.wifiOnly.blocks) return@launch
            if (_items.value.any { it.state == DownloadState.INTERRUPTED }) send(app, DownloadService.ACTION_CONTINUE) {}
        }
    }

    private inline fun send(context: Context, action: String, extras: Intent.() -> Unit) {
        val intent = Intent(context, DownloadService::class.java).setAction(action).apply(extras)
        try {
            context.startForegroundService(intent)
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException: only asked for with the app on screen.
            Log.w(TAG, "Download service refused", e)
        }
    }

    /** Reads the kept list, once per process. */
    internal suspend fun load(context: Context) {
        if (loaded) return
        withContext(disk) {
            if (loaded) return@withContext
            val kept = DownloadFile(File(context.filesDir, FILE)).read()
            _items.update { now -> kept.filter { old -> now.none { it.videoId == old.videoId } } + now }
            loaded = true
        }
    }

    internal fun item(videoId: Long): DownloadItem? = _items.value.firstOrNull { it.videoId == videoId }

    internal fun put(item: DownloadItem) = _items.update { list ->
        if (list.any { it.videoId == item.videoId }) list.map { if (it.videoId == item.videoId) item else it } else list + item
    }

    internal fun change(videoId: Long, transform: (DownloadItem) -> DownloadItem) =
        _items.update { list -> list.map { if (it.videoId == videoId) transform(it) else it } }

    internal fun remove(videoId: Long) = _items.update { list -> list.filter { it.videoId != videoId } }

    /** Saves the list as it is then; never before the kept one was read. */
    internal fun save(context: Context) {
        val dir = context.applicationContext.filesDir
        scope.launch { if (loaded) DownloadFile(File(dir, FILE)).write(_items.value) }
    }

    /** For tests: as if the process had just started. */
    internal fun forget() {
        loaded = false
        _items.value = emptyList()
    }
}
