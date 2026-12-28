package com.aakash.novafork.player.dlna

import androidx.test.core.app.ApplicationProvider
import com.aakash.novafork.NovaApp
import com.aakash.novafork.TestFileServer
import com.aakash.novafork.data.db.SourceEntity
import com.aakash.novafork.data.db.SourceType
import com.aakash.novafork.data.db.VideoEntity
import com.aakash.novafork.sources.LocalVideoServer
import com.aakash.novafork.sources.RemoteRead
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Playing to a DLNA TV (30), against a pretend one on this machine. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DlnaTest {
    private val tv = FakeTv()
    private val client = OkHttpClient()
    private val home = InetAddress.getByName("127.0.0.1")
    private val film = ByteArray(700_000) { (it * 7).toByte() }
    private val server = LocalVideoServer(home)
    private val content = TvContent(film.size.toLong(), "mkv") { from ->
        RemoteRead(ByteArrayInputStream(film, from.toInt(), film.size), from, film.size.toLong())
    }

    @After
    fun stop() {
        tv.close()
        server.close()
    }

    private class Events(override val startPositionMs: Long? = null) : TvPlayer.Host {
        val seen = mutableListOf<String>()
        private fun add(event: String) {
            if (seen.lastOrNull() != event) seen += event
        }

        override fun onTvPlaying() = add("playing")
        override fun onTvPaused() = add("paused")
        override fun onTvBuffering() = add("buffering")
        override fun onTvTime(positionMs: Long, durationMs: Long) = add("at $positionMs of $durationMs")
        override fun onTvEnded() = add("ended")
        override fun onTvError(message: String) = add(message)
    }

    private fun CoroutineScope.player(events: Events): TvPlayer {
        val device = checkNotNull(DlnaDevice.parse(tv.description, tv.location))
        return TvPlayer(device, DlnaControl(client, device), server, this, this, events, now = { TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) })
    }

    private suspend fun until(condition: () -> Boolean) = withTimeout(15_000) { while (!condition()) delay(20) }

    @Test
    fun findsTheTvAndOnlyBelievesItsOwnAddress() = runBlocking {
        val discovery = DlnaDiscovery(this, { client }, { LanNetwork(home, null) }, tv.searchTarget) {}
        discovery.start()
        until { discovery.devices.isNotEmpty() }
        discovery.stop()
        val device = discovery.devices.single()
        assertEquals("Living Room TV", device.name)
        assertEquals(device, discovery.find("dlna:uuid:tv-1"))
    }

    @Test
    fun aDescriptionCantPointElsewhereOrReadFiles() {
        assertNull(DlnaDevice.parse(tv.description.replace("/av", "http://10.0.0.1/av"), tv.location))
        assertNull(DlnaDevice.parse(tv.description.replace("<device>", "<URLBase>http://evil.example/</URLBase><device>"), tv.location))
        assertNull("no AVTransport", DlnaDevice.parse(tv.description.replace("AVTransport", "Other"), tv.location))
        val entity = tv.description.replace("<root", "<!DOCTYPE root [<!ENTITY x SYSTEM \"file:///etc/hostname\">]><root").replace("Living Room TV", "TV &x;")
        val name = try {
            DlnaDevice.parse(entity, tv.location)?.name
        } catch (e: org.xmlpull.v1.XmlPullParserException) {
            null
        }
        assertTrue("$name", name == null || name.trim() == "TV" || name == "TV &x;")
        val long = DlnaDevice.parse(tv.description.replace("Living Room TV", "x".repeat(5000)), tv.location)
        assertEquals(60, long?.name?.length)
    }

    @Test
    fun playsFromThePlacePausesSeeksAndStops() = runBlocking {
        val events = Events(startPositionMs = 125_000)
        val player = player(events)
        player.load(content, "Tom & <Jerry>", "mkv")
        player.play()
        until { "at 125000 of 3600000" in events.seen }
        assertArrayEquals(film, tv.fetched)
        assertEquals("video/x-matroska", tv.contentType)
        assertTrue(tv.metadata, "Tom &amp; &lt;Jerry&gt;" in tv.metadata)
        assertEquals(listOf("Stop", "SetAVTransportURI", "Play", "Seek 00:02:05"), tv.actions.toList())
        assertTrue(player.isPlaying)
        player.pause()
        until { tv.state == "PAUSED_PLAYBACK" }
        player.seekTo(3_598_000)
        player.play()
        until { "at 3598000 of 3600000" in events.seen }
        // It reached the end.
        tv.state = "STOPPED"
        until { events.seen.last() == "ended" }

        player.load(content, "Next", "mkv")
        player.play()
        until { player.isPlaying }
        tv.actions.clear()
        player.close()
        until { tv.actions.toList() == listOf("Stop") }
        delay(300)
        try {
            server.serve(content, "mkv")
            fail("still listens")
        } catch (e: IOException) {
            // Closed for good.
        }
        Unit
    }

    @Test
    fun saysWhenTheTvCantPlayTheFormat() = runBlocking {
        tv.refuses = 714
        val events = Events()
        val player = player(events)
        player.load(content, "Film", "mkv")
        player.play()
        until { events.seen.isNotEmpty() }
        assertEquals("Living Room TV can't play this video (MKV). A TV only plays the formats it knows itself", events.seen.single())
        player.unload()
    }

    @Test
    fun stoppedWithTheRemoteOrSwitchedOff() = runBlocking {
        val events = Events()
        val player = player(events)
        player.load(content, "Film", "mkv")
        player.play()
        until { player.isPlaying }
        tv.state = "STOPPED"
        until { !player.isPlaying }
        assertEquals("Stopped on Living Room TV", events.seen.last())
        player.load(content, "Film", "mkv")
        player.play()
        until { player.isPlaying }
        tv.close()
        until { !player.isPlaying }
        assertEquals("Living Room TV doesn't answer. Check that it is on and on the same Wi-Fi", events.seen.last())
        player.unload()
    }

    @Test
    fun pausedWhileTheTvGetsReady() = runBlocking {
        val events = Events()
        val player = player(events)
        player.load(content, "Film", "mkv")
        player.play()
        until { "Play" in tv.actions }
        player.pause()
        until { tv.state == "PAUSED_PLAYBACK" }
        assertTrue(events.seen.toString(), "playing" !in events.seen)
        player.unload()
    }

    /** Then the end looked like a stop with the remote: nothing followed, and no place was saved. */
    @Test
    fun aTvThatDoesNotTellTheLengthStillReachesTheEnd() = runBlocking {
        tv.duration = "NOT_IMPLEMENTED"
        val events = Events()
        val player = player(events)
        player.load(content, "Film", "mkv", knownDurationMs = 600_000)
        player.play()
        until { player.isPlaying }
        tv.positionMs = 598_000
        until { "at 598000 of 600000" in events.seen }
        tv.state = "STOPPED"
        until { !player.isPlaying }
        assertEquals("ended", events.seen.last())
        player.unload()
    }

    /** The Wi-Fi went and came back: sockets made for the old one never work again. */
    @Test
    fun tryAgainWorksAfterTheWifiCameBack() = runBlocking {
        val device = checkNotNull(DlnaDevice.parse(tv.description, tv.location))
        val gone = client.newBuilder().socketFactory(object : SocketFactory() {
            private fun fail(): Nothing = throw SocketException("Binding socket to network failed: ENONET")
            override fun createSocket(): Socket = fail()
            override fun createSocket(host: String?, port: Int): Socket = fail()
            override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket = fail()
            override fun createSocket(host: InetAddress?, port: Int): Socket = fail()
            override fun createSocket(host: InetAddress?, port: Int, local: InetAddress?, localPort: Int): Socket = fail()
        }).build()
        var back = false
        val old = LocalVideoServer(home)
        val events = Events()
        val player = TvPlayer(device, DlnaControl(gone, device), old, this, this, events, { TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) }) {
            if (back) DlnaControl(client, device) to server else null
        }
        player.load(content, "Film", "mkv")
        player.play()
        until { events.seen.isNotEmpty() }
        assertTrue(events.seen.single(), "doesn't answer" in events.seen.single())
        back = true
        player.load(content, "Film", "mkv")
        player.play()
        until { player.isPlaying }
        assertArrayEquals(film, tv.fetched)
        try {
            old.serve(content, "mkv")
            fail("the old server still listens")
        } catch (e: IOException) {
            // Closed.
        }
        player.unload()
    }

    /** A saved stream link is a library video of its own source: the TV said it was on FTP. */
    @Test
    fun aSavedStreamLinkIsSentLikeOneTypedIn() = runBlocking(Dispatchers.IO) {
        val graph = NovaApp.graph(ApplicationProvider.getApplicationContext())
        TestFileServer(film).use { web ->
            val source = graph.database.sourceDao().insert(SourceEntity(type = SourceType.STREAM, name = "Streams", location = "streams"))
            graph.database.videoDao().insert(VideoEntity(sourceId = source, uri = web.url, fileName = "Film.mkv", folder = "", parsedTitle = "Film"))
            try {
                val sent = TvContent.of(ApplicationProvider.getApplicationContext(), graph, web.url, "mkv")
                assertEquals(film.size.toLong(), sent.total)
            } finally {
                graph.database.clearAllTables()
            }
        }
    }

    @Test
    fun aFileOfThePhoneIsReadFromAnyPlace() = runBlocking {
        val file = java.io.File.createTempFile("film", ".mp4").apply { writeBytes(film) }
        val sent = TvContent.ofFile(ApplicationProvider.getApplicationContext(), "file://${file.path}", "mp4")
        assertEquals(film.size.toLong(), sent.total)
        assertEquals("video/mp4", sent.mimeType)
        assertArrayEquals(film.copyOfRange(500_000, film.size), sent.open(500_000).use { it.stream.readBytes() })
        file.delete()
        Unit
    }

    @Test
    fun timesAsTvsWriteThem() {
        assertEquals(3_723_500L, DlnaControl.parseTime("1:02:03.500"))
        assertEquals(-1L, DlnaControl.parseTime("NOT_IMPLEMENTED"))
        assertEquals("01:02:03", DlnaControl.formatTime(3_723_500L))
    }
}
