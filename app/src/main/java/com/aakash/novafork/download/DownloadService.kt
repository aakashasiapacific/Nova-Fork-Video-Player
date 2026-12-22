package com.aakash.novafork.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import com.aakash.novafork.NovaApp
import com.aakash.novafork.R
import com.aakash.novafork.data.WifiOnlyException
import com.aakash.novafork.data.db.SourceEntity
import com.aakash.novafork.data.db.VideoEntity
import com.aakash.novafork.data.db.VideoWithMeta
import com.aakash.novafork.player.PlaybackLocks
import com.aakash.novafork.sources.RemoteRefusedException
import com.aakash.novafork.sources.SmbPathException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Downloads network videos into Movies/Nova Fork (owner), one after another, in the foreground
 * with a progress notification that can pause or cancel them. The file goes in through MediaStore
 * (pending until it is whole, so no half file shows up in other apps); when it is done MediaStore
 * tells the library, which scans the device quietly, and the copy appears with the rest. A pause
 * or a lost connection keeps what has arrived ([VideoDownloads] keeps the list), and
 * [ResumableCopy] asks for the rest only.
 */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var notifications: NotificationManager

    /** With the screen off the phone would sleep between packets: a foreground service alone doesn't stop that. */
    private val locks by lazy { PlaybackLocks(this) }

    /** The download running now; what else is to come is WAITING in [VideoDownloads.items]. */
    private var current: Long? = null
    private var job: Job? = null

    /** Why [job] was cancelled: what becomes of its download. */
    private var stopAs: DownloadState? = null
    private var lastPostAt = 0L
    private var lastSaveAt = 0L
    private var lastStartId = 0

    /** Commands that wait for the kept list to be read: the service may not stop before them. */
    private var commands = 0

    /** Titles finished since the service started: one notification tells of all. */
    private val finished = mutableListOf<String>()

    override fun onCreate() {
        super.onCreate()
        notifications = checkNotNull(getSystemService(NotificationManager::class.java))
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Videos copying to this phone"
                setShowBadge(false)
            },
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Every start is a startForegroundService(): startForeground() is owed now.
        goForeground(progressNotification())
        lastStartId = startId
        commands++
        scope.launch {
            VideoDownloads.load(this@DownloadService)
            val ids = intent?.getLongArrayExtra(EXTRA_VIDEO_IDS)
            when (intent?.action) {
                ACTION_START -> ids?.forEach { enqueue(it) }
                ACTION_CONTINUE -> VideoDownloads.items.value
                    .filter { it.state == DownloadState.INTERRUPTED }
                    .forEach { enqueue(it.videoId) }
                ACTION_PAUSE -> stop(ids, DownloadState.PAUSED)
                ACTION_CANCEL -> stop(ids, null)
            }
            VideoDownloads.save(this@DownloadService)
            commands--
            next()
        }
        return START_NOT_STICKY
    }

    private suspend fun enqueue(videoId: Long) {
        val known = VideoDownloads.item(videoId)
        if (known?.active == true) return
        notifications.cancel(PAUSED_ID)
        if (known != null) {
            VideoDownloads.put(known.copy(state = DownloadState.WAITING, note = null))
            return
        }
        VideoDownloads.put(DownloadItem(videoId))
        val item = NovaApp.graph(this).library.video(videoId) ?: return
        val title = titleOf(item)
        VideoDownloads.change(videoId) { it.copy(title = title, uri = item.video.uri) }
    }

    /** Pauses ([state]) or cancels (null) the downloads [ids], or all that are on their way. */
    private suspend fun stop(ids: LongArray?, state: DownloadState?) {
        val items = VideoDownloads.items.value.filter { if (ids == null) it.active else it.videoId in ids }
        val running = items.any { it.videoId == current } && job?.isActive == true
        // Its Resume would download a cancelled one after all.
        if (state == null) notifications.cancel(PAUSED_ID)
        // What waits first, so that nothing new starts in between.
        for (item in items) {
            if (running && item.videoId == current) continue
            if (state == null) drop(item) else VideoDownloads.change(item.videoId) { it.copy(state = state) }
        }
        if (running) {
            stopAs = state
            job?.cancel()
        }
        if (state == DownloadState.PAUSED && ids == null) notifyPaused(items)
    }

    /** A cancelled or failed download: off the list, and its unfinished file with it. */
    private suspend fun drop(item: DownloadItem) {
        VideoDownloads.remove(item.videoId)
        val target = item.target ?: return
        withContext(NonCancellable + Dispatchers.IO) { MediaStorePartial(contentResolver, Uri.parse(target)).delete() }
    }

    /**
     * Android 15 gives a dataSync service six hours a day in the background and takes the app
     * down when it doesn't stop then: what is left goes on when the app is next opened.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "Android's time for downloads in the background is up")
        interruptAll("Android stopped it")
        notifyResult("Download paused", "Android stopped it after six hours. It goes on when you open Nova Fork.")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        interruptAll(null)
        locks.release()
        scope.cancel()
        super.onDestroy()
    }

    private fun interruptAll(note: String?) {
        stopAs = DownloadState.INTERRUPTED
        job?.cancel()
        VideoDownloads.items.value.filter { it.active }.forEach { item ->
            VideoDownloads.change(item.videoId) { it.copy(state = DownloadState.INTERRUPTED, note = note) }
        }
        VideoDownloads.save(this)
    }

    /** Starts the next waiting download, or stops once nothing is left. */
    private fun next() {
        if (job?.isActive == true || current != null) return
        val item = VideoDownloads.items.value.firstOrNull { it.state == DownloadState.WAITING }
        if (item == null) {
            locks.release()
            if (commands > 0) return
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(lastStartId)
            return
        }
        val id = item.videoId
        current = id
        stopAs = null
        locks.update(awake = true, network = true)
        VideoDownloads.change(id) { it.copy(state = DownloadState.RUNNING, note = null) }
        job = scope.launch {
            val outcome = try {
                download(id)
            } catch (e: CancellationException) {
                null
            } catch (e: Exception) {
                Log.w(TAG, "Download failed", e)
                Outcome.Failed(e.message ?: e.javaClass.simpleName)
            }
            withContext(NonCancellable) { settle(id, outcome) }
            VideoDownloads.save(this@DownloadService)
            current = null
            job = null
            next()
        }
    }

    private suspend fun settle(id: Long, outcome: Outcome?) {
        val item = VideoDownloads.item(id) ?: return
        when (outcome) {
            // MediaStore reports the new file and the library scans the device for it
            // (LibraryRepositoryImpl.watchDeviceStorage); shares and servers are left alone.
            Outcome.Done -> {
                VideoDownloads.remove(id)
                finished += item.title
                notifyResult(
                    if (finished.size == 1) "Downloaded" else "Downloaded ${finished.size} videos",
                    if (finished.size == 1) item.title else "The last one: ${item.title}",
                )
            }
            is Outcome.Failed -> {
                drop(item)
                notifyResult("Download failed", outcome.message, FAILED_ID_BASE + (id % RESULT_IDS).toInt())
            }
            is Outcome.Stopped -> {
                VideoDownloads.change(id) { it.copy(state = outcome.state, note = outcome.note) }
                notifyResult("Download paused", "${item.title}: ${outcome.note}", PAUSED_ID)
            }
            null -> when (val state = stopAs) {
                null -> drop(item)
                // "Reconnecting…" is over with a pause; what an interruption noted stays.
                else -> VideoDownloads.change(id) { it.copy(state = state, note = it.note.takeIf { state != DownloadState.PAUSED }) }
            }
        }
    }

    private sealed interface Outcome {
        data object Done : Outcome

        /** Hopeless: the part that arrived goes. */
        class Failed(val message: String) : Outcome

        /** Kept, to go on later. */
        class Stopped(val state: DownloadState, val note: String) : Outcome
    }

    private fun titleOf(item: VideoWithMeta): String =
        item.meta?.title?.takeIf { it.isNotBlank() && item.video.season == null } ?: item.video.fileName

    private suspend fun download(videoId: Long): Outcome = withContext(Dispatchers.IO) {
        val graph = NovaApp.graph(this@DownloadService)
        val video = graph.library.video(videoId)?.also { item ->
            VideoDownloads.change(videoId) { it.copy(title = titleOf(item)) }
        }?.video ?: return@withContext Outcome.Failed("The video is no longer in the library")
        val source = graph.library.sourceForVideo(videoId) ?: return@withContext Outcome.Failed("Its source was removed")
        if (!VideoDownloads.canDownload(source.type)) return@withContext Outcome.Failed("Videos from this source can't be downloaded")
        VideoDownloads.item(videoId)?.takeIf { it.uri != video.uri }?.let { other ->
            // Another video under this id by now: nothing that arrived is of any use.
            other.target?.let { MediaStorePartial(contentResolver, Uri.parse(it)).delete() }
            VideoDownloads.change(videoId) { it.copy(uri = video.uri, target = null, copied = 0L, total = 0L, validator = null) }
        }
        post()
        copy(videoId, source, video)
    }

    /** Copies until it is whole, trying again when the connection breaks. */
    private suspend fun copy(videoId: Long, source: SourceEntity, video: VideoEntity): Outcome {
        val files = NovaApp.graph(this).remoteFiles
        val file = partialFile(videoId, video)
        var tries = 0
        while (true) {
            val before = file.size()
            val item = VideoDownloads.item(videoId) ?: return Outcome.Failed("Cancelled")
            try {
                ResumableCopy({ from, validator -> files.open(source, video.uri, from, validator) }, file).run(
                    known = ResumableCopy.Known(item.total, item.validator),
                    checkRoom = ::checkRoom,
                    onStart = { known ->
                        VideoDownloads.change(videoId) { it.copy(total = known.total, validator = known.validator, note = null) }
                        VideoDownloads.save(this@DownloadService)
                    },
                    onProgress = { copied, _ -> reportProgress(videoId, copied) },
                )
                file.publish()
                return Outcome.Done
            } catch (e: CopyWriteException) {
                Log.w(TAG, "Couldn't write a download", e)
                return Outcome.Stopped(DownloadState.PAUSED, "Couldn't write to the phone's storage")
            } catch (e: NoRoomException) {
                return Outcome.Stopped(DownloadState.PAUSED, "Not enough space on the phone")
            } catch (e: WifiOnlyException) {
                return Outcome.Stopped(DownloadState.INTERRUPTED, "Waiting for Wi-Fi")
            } catch (e: IOException) {
                if (e is SmbPathException || (e is RemoteRefusedException && e.code in 400..499)) {
                    return Outcome.Failed(e.message ?: "The file can't be read")
                }
                Log.w(TAG, "A download broke off", e)
                // Something arrived: the connection works, so it gets all its tries again.
                if (file.size() > before) tries = 0
                val pause = RETRY_AFTER_MS.getOrNull(tries++)
                    ?: return Outcome.Stopped(DownloadState.INTERRUPTED, "No connection. Goes on when you open the app.")
                VideoDownloads.change(videoId) { it.copy(note = "Reconnecting…") }
                delay(pause)
            }
        }
    }

    private class NoRoomException : IOException()

    private fun checkRoom(needed: Long) {
        val free = Environment.getExternalStorageDirectory()?.usableSpace ?: return
        if (free in 1 until needed) throw NoRoomException()
    }

    /** The unfinished file from before, or a new one (pending until it is whole). */
    private fun partialFile(videoId: Long, video: VideoEntity): MediaStorePartial {
        VideoDownloads.item(videoId)?.target?.let { target ->
            val kept = MediaStorePartial(contentResolver, Uri.parse(target))
            // Android removes unfinished files after a week, and the user can from the Files app.
            if (kept.renew()) return kept
            VideoDownloads.change(videoId) { it.copy(target = null, copied = 0L, total = 0L, validator = null) }
        }
        val made = MediaStorePartial.create(contentResolver, fileName(video), FOLDER)
        VideoDownloads.change(videoId) { it.copy(target = made.uri.toString()) }
        VideoDownloads.save(this)
        return made
    }

    /** The page's figure on every step; the notification and the kept list now and then. */
    private suspend fun reportProgress(videoId: Long, copied: Long) {
        VideoDownloads.change(videoId) { it.copy(copied = copied) }
        val now = SystemClock.elapsedRealtime()
        if (now - lastSaveAt >= SAVE_INTERVAL_MS) {
            lastSaveAt = now
            VideoDownloads.save(this)
        }
        if (now - lastPostAt < POST_INTERVAL_MS) return
        lastPostAt = now
        // "Wi-Fi Only" can be turned on while it runs over mobile data.
        NovaApp.graph(this).wifiOnly.check()
        post()
    }

    private fun fileName(video: VideoEntity): String {
        val clean = video.fileName.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().ifEmpty { "Video" }
        return if (clean.substringAfterLast('.', "").isEmpty()) "$clean.mkv" else clean
    }

    private fun goForeground(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Foreground refused", e)
        } catch (e: SecurityException) {
            Log.w(TAG, "Foreground refused", e)
        }
    }

    private suspend fun post() = withContext(Dispatchers.Main) {
        if (current != null && job?.isActive == true) {
            locks.update(awake = true, network = true)
            notifications.notify(NOTIFICATION_ID, progressNotification())
        }
    }

    /** "Downloading <title>", the bar (moving while the size is unknown), "2 more waiting", Pause and Cancel. */
    private fun progressNotification(): Notification {
        val item = current?.let(VideoDownloads::item)
        val more = VideoDownloads.items.value.count { it.state == DownloadState.WAITING }
        val fraction = item?.fraction
        val text = listOfNotNull(
            item?.note ?: fraction?.let { "${(it * 100).toInt()}%" },
            if (more > 0) "$more more waiting" else null,
        ).joinToString(" · ")
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(if (item?.title.isNullOrEmpty()) "Downloading" else "Downloading ${item?.title}")
            .setContentText(text.ifEmpty { null })
            .setContentIntent(openApp())
            .setProgress(PROGRESS_MAX, ((fraction ?: 0f) * PROGRESS_MAX).toInt(), fraction == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .addAction(action(R.drawable.ic_pause, "Pause", ACTION_PAUSE, null))
            .addAction(action(R.drawable.ic_close, if (more > 0) "Cancel All" else "Cancel", ACTION_CANCEL, null))
            .build()
    }

    /** Paused from the notification: one stays, to resume from. */
    private fun notifyPaused(items: List<DownloadItem>) {
        if (items.isEmpty()) return
        val ids = items.map { it.videoId }.toLongArray()
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(if (items.size == 1) "Download paused" else "${items.size} downloads paused")
            .setContentText(items.first().title)
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .addAction(action(R.drawable.ic_play_arrow, "Resume", ACTION_START, ids))
            .addAction(action(R.drawable.ic_close, "Cancel", ACTION_CANCEL, ids))
            .build()
        notifications.notify(PAUSED_ID, notification)
    }

    private fun action(icon: Int, label: String, action: String, ids: LongArray?): Notification.Action {
        val intent = Intent(this, DownloadService::class.java).setAction(action)
        if (ids != null) intent.putExtra(EXTRA_VIDEO_IDS, ids)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        // The paused notification's own Cancel names its downloads: not the same as the running one's.
        val pending = PendingIntent.getForegroundService(this, if (ids == null) REQUEST_RUNNING else REQUEST_PAUSED, intent, flags)
        return Notification.Action.Builder(Icon.createWithResource(this, icon), label, pending).build()
    }

    private fun notifyResult(title: String, text: String, id: Int = DONE_ID) {
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
        notifications.notify(id, notification)
    }

    private fun openApp(): PendingIntent {
        val launch = packageManager.getLaunchIntentForPackage(packageName) ?: Intent()
        return PendingIntent.getActivity(this, REQUEST_OPEN, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        private const val TAG = "DownloadService"
        internal const val ACTION_START = "com.aakash.novafork.download.START"
        internal const val ACTION_CONTINUE = "com.aakash.novafork.download.CONTINUE"
        internal const val ACTION_PAUSE = "com.aakash.novafork.download.PAUSE"
        internal const val ACTION_CANCEL = "com.aakash.novafork.download.CANCEL"
        internal const val EXTRA_VIDEO_IDS = "video_ids"

        /** Movies/<this>, as the owner asked. */
        internal const val FOLDER = "Nova Fork"
        private const val CHANNEL_ID = "downloads"
        private const val NOTIFICATION_ID = 1003
        private const val PAUSED_ID = 1998
        private const val DONE_ID = 1999
        private const val FAILED_ID_BASE = 2000
        private const val RESULT_IDS = 1000L
        private const val REQUEST_RUNNING = 1
        private const val REQUEST_OPEN = 2
        private const val REQUEST_PAUSED = 3
        private const val PROGRESS_MAX = 1000
        private const val POST_INTERVAL_MS = 1_000L
        private const val SAVE_INTERVAL_MS = 5_000L

        /** After a lost connection: once more after each of these. */
        private val RETRY_AFTER_MS = listOf(3_000L, 10_000L, 35_000L)
    }
}
