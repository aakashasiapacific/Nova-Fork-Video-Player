package com.aakash.novafork.download

import android.app.Application
import android.app.NotificationManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.NovaApp
import com.aakash.novafork.TestFileServer
import com.aakash.novafork.data.db.SourceEntity
import com.aakash.novafork.data.db.SourceType
import com.aakash.novafork.data.db.VideoEntity
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowPowerManager
import org.robolectric.shadows.ShadowSystemClock

/** The download service with a stand-in for MediaStore: pause, resume, and going on after the app was closed (23). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DownloadServiceTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val film = ByteArray(4_000_000) { (it * 7 + it / 253).toByte() }
    private val server = TestFileServer(film)
    private lateinit var media: FakeMedia
    private var service: ServiceController<DownloadService>? = null
    private var starts = 0
    private var ids = emptyList<Long>()

    @Before
    fun setUp() = runBlocking(kotlinx.coroutines.Dispatchers.IO) {
        VideoDownloads.forget()
        media = Robolectric.setupContentProvider(FakeMedia::class.java, MediaStore.AUTHORITY)
        val dao = NovaApp.graph(app).database.also { it.clearAllTables() }
        val source = dao.sourceDao().insert(SourceEntity(type = SourceType.UPNP, name = "NAS", location = server.url.substringBeforeLast('/')))
        ids = (1..2).map { n ->
            dao.videoDao().insert(
                VideoEntity(sourceId = source, uri = server.url + "?n=$n", fileName = "Film $n.mkv", folder = "", sizeBytes = film.size.toLong(), parsedTitle = "Film $n"),
            )
        }
    }

    @After
    fun tearDown() {
        service?.destroy()
        server.close()
        VideoDownloads.forget()
    }

    private fun send(action: String, vararg videos: Long) {
        val intent = Intent(app, DownloadService::class.java).setAction(action).putExtra(DownloadService.EXTRA_VIDEO_IDS, videos)
        val controller = service ?: Robolectric.buildService(DownloadService::class.java).create().also { service = it }
        controller.withIntent(intent).startCommand(0, ++starts)
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val until = System.currentTimeMillis() + 20_000
        while (!condition()) {
            if (System.currentTimeMillis() > until) throw AssertionError("Never: $what (${VideoDownloads.items.value})")
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    @Test
    fun pausesAndResumesThroughARestart() {
        server.delayMs = 20
        send(DownloadService.ACTION_START, ids[0])
        waitFor("some of it") { (VideoDownloads.item(ids[0])?.copied ?: 0) > 300_000 }
        send(DownloadService.ACTION_PAUSE, ids[0])
        waitFor("a pause") { VideoDownloads.item(ids[0])?.state == DownloadState.PAUSED }
        waitFor("the list on disk") { File(app.filesDir, "downloads.json").exists() }
        Thread.sleep(200)

        // The app is gone and back: a paused one stays paused.
        service?.destroy()
        service = null
        VideoDownloads.forget()
        VideoDownloads.onAppOpened(app)
        waitFor("the kept list") { VideoDownloads.item(ids[0]) != null }
        assertEquals(DownloadState.PAUSED, VideoDownloads.item(ids[0])?.state)
        val before = media.files.values.single().length()
        assertTrue(before in 300_000L until film.size.toLong())
        assertEquals("1", media.pending.values.single())

        server.delayMs = 0
        send(DownloadService.ACTION_START, ids[0])
        waitFor("the rest") { VideoDownloads.items.value.isEmpty() }
        assertArrayEquals(film, media.files.values.single().readBytes())
        assertEquals("0", media.pending.values.single())
        assertEquals("bytes=$before-", server.ranges.last())
    }

    @Test
    fun anInterruptedOneGoesOnWhenTheAppOpens() {
        server.delayMs = 20
        send(DownloadService.ACTION_START, *ids.toLongArray())
        waitFor("some of it") { (VideoDownloads.item(ids[0])?.copied ?: 0) > 300_000 }
        service?.destroy()
        service = null
        waitFor("the list on disk") { DownloadFile(File(app.filesDir, "downloads.json")).read().size == 2 }
        Thread.sleep(300)
        VideoDownloads.forget()
        while (shadowOf(app).nextStartedService != null) Unit
        VideoDownloads.onAppOpened(app)
        var asked: Intent? = null
        waitFor("the service") { shadowOf(app).nextStartedService?.also { asked = it } != null }
        assertEquals(DownloadService.ACTION_CONTINUE, asked?.action)
        server.delayMs = 0
        send(DownloadService.ACTION_CONTINUE)
        waitFor("both") { VideoDownloads.items.value.isEmpty() }
        assertEquals(2, media.files.size)
        media.files.values.forEach { assertArrayEquals(film, it.readBytes()) }
    }

    @Test
    fun cancelRemovesThePart() {
        server.delayMs = 20
        send(DownloadService.ACTION_START, *ids.toLongArray())
        waitFor("some of it") { (VideoDownloads.item(ids[0])?.copied ?: 0) > 200_000 }
        send(DownloadService.ACTION_CANCEL, ids[0])
        waitFor("only the other") { VideoDownloads.items.value.map { it.videoId } == listOf(ids[1]) && (VideoDownloads.item(ids[1])?.copied ?: 0) > 0 }
        assertEquals(1, media.files.size)
        send(DownloadService.ACTION_CANCEL, ids[1])
        waitFor("nothing") { VideoDownloads.items.value.isEmpty() && media.files.isEmpty() }
    }

    @Test
    fun cancellingAPausedOneTakesItsNotificationAway() {
        val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
        server.delayMs = 20
        send(DownloadService.ACTION_START, ids[0])
        waitFor("some of it") { (VideoDownloads.item(ids[0])?.copied ?: 0) > 200_000 }
        service?.withIntent(Intent(app, DownloadService::class.java).setAction(DownloadService.ACTION_PAUSE))?.startCommand(0, ++starts)
        waitFor("a pause") { VideoDownloads.item(ids[0])?.state == DownloadState.PAUSED }
        val paused = notifications.allNotifications.single { it.actions?.firstOrNull()?.title == "Resume" }
        send(DownloadService.ACTION_CANCEL, ids[0])
        waitFor("nothing") { VideoDownloads.items.value.isEmpty() && media.files.isEmpty() }
        assertTrue(paused !in notifications.allNotifications)
    }

    @Test
    fun aPauseWhileReconnectingDoesNotSayItStillReconnects() {
        server.cutAfter = 300_000
        send(DownloadService.ACTION_START, ids[0])
        waitFor("a new try") { VideoDownloads.item(ids[0])?.note == "Reconnecting…" }
        send(DownloadService.ACTION_PAUSE, ids[0])
        waitFor("a pause") { VideoDownloads.item(ids[0])?.state == DownloadState.PAUSED }
        assertEquals(null, VideoDownloads.item(ids[0])?.note)
    }

    @Test
    fun aFileRemovedWhileItDownloadsIsNotCalledDownloaded() {
        server.delayMs = 20
        send(DownloadService.ACTION_START, ids[0])
        waitFor("some of it") { (VideoDownloads.item(ids[0])?.copied ?: 0) > 200_000 }
        media.files.clear()
        waitFor("the end") { VideoDownloads.item(ids[0])?.active != true }
        assertEquals(DownloadState.PAUSED, VideoDownloads.item(ids[0])?.state)
        server.delayMs = 0
        send(DownloadService.ACTION_START, ids[0])
        waitFor("all of it") { VideoDownloads.items.value.isEmpty() }
        assertArrayEquals(film, media.files.values.single().readBytes())
    }

    /** With the screen off the phone sleeps between packets, foreground service or not. */
    @Test
    fun keepsThePhoneAwakeWhileItDownloadsOnly() {
        server.delayMs = 20
        send(DownloadService.ACTION_START, ids[0])
        waitFor("some of it") { (VideoDownloads.item(ids[0])?.copied ?: 0) > 200_000 }
        val lock = ShadowPowerManager.getLatestWakeLock()
        assertTrue(lock?.isHeld == true)
        send(DownloadService.ACTION_PAUSE, ids[0])
        waitFor("a pause") { VideoDownloads.item(ids[0])?.state == DownloadState.PAUSED }
        waitFor("sleep") { lock?.isHeld == false }
    }

    @Test
    fun wifiOnlyTurnedOnStopsADownloadOnMobileData() {
        val manager = app.getSystemService(ConnectivityManager::class.java)
        val before = manager.getNetworkCapabilities(manager.activeNetwork)
        val mobile = ShadowNetworkCapabilities.newInstance()
        shadowOf(mobile).addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
        shadowOf(manager).setNetworkCapabilities(manager.activeNetwork, mobile)
        val settings = NovaApp.graph(app).settings
        try {
            server.delayMs = 100
            send(DownloadService.ACTION_START, ids[0])
            waitFor("some of it") { (VideoDownloads.item(ids[0])?.copied ?: 0) > 200_000 }
            settings.update { it.copy(networkWifiOnly = true) }
            ShadowSystemClock.advanceBy(2, TimeUnit.SECONDS)
            waitFor("a stop") { VideoDownloads.item(ids[0])?.active != true }
            assertEquals("Waiting for Wi-Fi", VideoDownloads.item(ids[0])?.note)
        } finally {
            settings.update { it.copy(networkWifiOnly = false) }
            shadowOf(manager).setNetworkCapabilities(manager.activeNetwork, before)
        }
    }

    @Test
    fun aMissingFileFailsAndLeavesNothing() {
        server.status = 404
        send(DownloadService.ACTION_START, ids[0])
        waitFor("the end") { VideoDownloads.items.value.isEmpty() }
        assertTrue(media.files.isEmpty())
    }

    /** MediaStore as far as a download needs it. */
    class FakeMedia : ContentProvider() {
        val files = java.util.concurrent.ConcurrentHashMap<Long, File>()
        val pending = java.util.concurrent.ConcurrentHashMap<Long, String>()
        private var last = 0L

        override fun onCreate() = true
        override fun insert(uri: Uri, values: ContentValues?): Uri {
            val id = ++last
            files[id] = File.createTempFile("media", ".mkv").apply { deleteOnExit() }
            pending[id] = values?.getAsString(MediaStore.MediaColumns.IS_PENDING).orEmpty()
            return Uri.withAppendedPath(uri, id.toString())
        }
        private fun id(uri: Uri) = uri.lastPathSegment?.toLongOrNull() ?: -1L
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
            ParcelFileDescriptor.open(files[id(uri)] ?: throw java.io.FileNotFoundException(), ParcelFileDescriptor.parseMode(mode))
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
            if (!files.containsKey(id(uri))) return 0
            pending[id(uri)] = values?.getAsString(MediaStore.MediaColumns.IS_PENDING).orEmpty()
            return 1
        }
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = if (files.remove(id(uri)) != null) 1 else 0
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
        override fun getType(uri: Uri): String? = null
    }
}
