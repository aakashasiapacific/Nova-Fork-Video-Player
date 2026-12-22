package com.aakash.novafork.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.aakash.novafork.NovaApp
import com.aakash.novafork.R
import com.aakash.novafork.core.library.LibraryKeys
import com.aakash.novafork.data.db.VideoEntity
import com.aakash.novafork.data.db.VideoKind
import com.aakash.novafork.data.db.VideoWithMeta
import com.aakash.novafork.widget.WidgetIntents
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Preferences › Sources › Scan schedule: the library is scanned in the background every few hours
 * (on any network, not on low battery), as well as each time the app opens. After a scan the
 * optional new-episode note looks for episodes that arrived for shows being watched.
 */
object ScanSchedule {
    private const val WORK = "library-scan"

    fun apply(context: Context, hours: Int) {
        val work = try {
            WorkManager.getInstance(context.applicationContext)
        } catch (e: IllegalStateException) {
            Log.w("ScanSchedule", "WorkManager is not available", e)
            return
        }
        if (hours <= 0) {
            work.cancelUniqueWork(WORK)
            return
        }
        val request = PeriodicWorkRequestBuilder<LibraryScanWorker>(hours.toLong(), TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true)
                    .build(),
            )
            .build()
        work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }
}

class LibraryScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val graph = NovaApp.graph(applicationContext)
        try {
            graph.library.refreshAll()
            if (graph.settings.settings.value.newEpisodeAlerts) NewEpisodeAlerts.check(applicationContext)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("LibraryScanWorker", "Background scan failed", e)
            return Result.retry()
        }
        return Result.success()
    }
}

/**
 * One quiet, grouped note (no sound, no pop-up) when episodes arrived for a show that has been
 * watched and they are not watched yet. The first check only sets the starting point, so turning
 * it on never lists the whole library.
 *
 * "Arrived" goes by the library's row ids, which only grow, and not by dates: a file copied to a
 * share often keeps the date it was made. The highest id seen is all that has to be remembered.
 */
object NewEpisodeAlerts {
    private const val PREFS = "new_episode_alerts"
    private const val KEY_LAST = "last_check"
    private const val KEY_LAST_ID = "last_video_id"
    private const val CHANNEL = "new_episodes"
    private const val NOTIFICATION_ID = 4_201
    private const val MAX_LINES = 5
    private const val NEVER = -1L

    suspend fun check(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastCheck = prefs.getLong(KEY_LAST, 0L)
        val lastId = prefs.getLong(KEY_LAST_ID, NEVER)
        val database = NovaApp.graph(context).database
        // Read before the videos: one added in between is then looked at next time, not never.
        val newestId = database.videoDao().newestId() ?: 0L
        prefs.edit().putLong(KEY_LAST, now).putLong(KEY_LAST_ID, newestId).apply()
        if (lastId == NEVER) return
        val videos = database.videoDao().observePresent().first()
        // Everything on a source added since is new to the library, but hasn't just come out.
        val newSources = database.sourceDao().all().filter { it.addedAt > lastCheck }.mapTo(HashSet()) { it.id }
        val lines = newEpisodes(videos.filter { it.video.id <= newestId }, lastId, newSources)
        if (lines.isEmpty()) return
        notify(context, lines)
    }

    /**
     * "Severance · S2 · E4" for each unwatched episode added after the video [lastId], of a show
     * with watched episodes. Those on [newSources] don't count, nor does another copy of an episode
     * the library had already (a downloaded one).
     */
    fun newEpisodes(videos: List<VideoWithMeta>, lastId: Long, newSources: Set<Long> = emptySet()): List<String> {
        val watchedShows = videos
            .filter { it.video.watched || it.video.positionMs > 0 }
            .flatMapTo(HashSet()) { showKeys(it.video) }
        val known = videos.filter { it.video.id <= lastId && it.video.episode != null }
            .flatMapTo(HashSet()) { (v) -> showKeys(v).map { Triple(it, v.season, v.episode) } }
        return videos
            .filter { (v) -> v.kind == VideoKind.EPISODE && v.id > lastId && !v.watched && v.sourceId !in newSources }
            .filter { (v) -> showKeys(v).let { keys -> keys.any { it in watchedShows } && keys.none { Triple(it, v.season, v.episode) in known } } }
            .sortedWith(compareBy({ it.video.showKey }, { it.video.season ?: 0 }, { it.video.episode ?: 0 }))
            .map { item ->
                val show = item.meta?.title ?: item.video.parsedTitle
                listOfNotNull(show, item.video.season?.let { "S$it" }, item.video.episode?.let { "E$it" }).joinToString(" · ")
            }
            .distinct()
    }

    /** An episode that just arrived waits for its TMDB match: until then only its name says which show it is. */
    private fun showKeys(video: VideoEntity): List<String> =
        if (video.kind == VideoKind.EPISODE) listOfNotNull(video.showKey, LibraryKeys.showKey(null, video.parsedTitle)).distinct() else emptyList()

    private fun notify(context: Context, lines: List<String>) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL, "New episodes", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Episodes that arrived for shows you are watching"
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
        val title = if (lines.size == 1) "New episode" else "${lines.size} new episodes"
        val style = NotificationCompat.InboxStyle()
        lines.take(MAX_LINES).forEach { style.addLine(it) }
        if (lines.size > MAX_LINES) style.setSummaryText("and ${lines.size - MAX_LINES} more")
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_tv)
            // The app's blue on the note's icon and name (Android tints with it).
            .setColor(0xFF0A84FF.toInt())
            .setContentTitle(title)
            .setContentText(lines.first())
            .setStyle(style)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(WidgetIntents.openApp(context))
            .build()
        try {
            manager.notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            // Notifications not allowed: nothing to show.
        }
    }
}
