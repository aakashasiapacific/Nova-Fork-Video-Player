package com.aakash.novafork.sources

import com.aakash.novafork.TestFileServer
import com.aakash.novafork.data.db.SourceEntity
import com.aakash.novafork.data.db.SourceType
import com.aakash.novafork.data.db.VideoEntity
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The speed test of a network source (27), against a server that sends 64 KB every 20 ms: about 26 Mbps. */
class SpeedTestTest {
    private val server = TestFileServer(ByteArray(30_000_000)).apply { delayMs = 20 }
    private val source = SourceEntity(type = SourceType.UPNP, name = "NAS", location = "")
    private val video = VideoEntity(sourceId = 1, uri = server.url, fileName = "a.mkv", folder = "", parsedTitle = "a", sizeBytes = 30_000_000)
    private val client = OkHttpClient()

    @After fun stop() = server.close()

    private fun test(limitMs: Long) = SpeedTest({ _, uri, from -> RemoteFiles.openUrl(client, uri, emptyList(), from, null) }, limitMs)

    @Test
    fun measuresAndStopsInTime() = runBlocking {
        val told = mutableListOf<Double>()
        val started = System.nanoTime()
        val speed = test(1_500).run(source, video) { told += it }
        assertTrue("$speed", speed in 12.0..30.0)
        assertTrue(told.size >= 2)
        assertTrue((System.nanoTime() - started) / 1_000_000 < 4_000)
        assertEquals("bytes=10000000-", server.ranges.single())
    }

    @Test
    fun canBeStopped() = runBlocking {
        server.delayMs = 3_000
        val started = System.nanoTime()
        val job = async { test(60_000).run(source, video) {} }
        delay(300)
        job.cancelAndJoin()
        assertTrue((System.nanoTime() - started) / 1_000_000 < 2_000)
    }

    @Test
    fun saysWhatItIsEnoughFor() {
        assertEquals("84 Mbps", SpeedTest.label(SpeedTest.mbps(10_500_000, 1_000)))
        assertEquals("3.2 Mbps", SpeedTest.label(3.2))
        assertEquals("Enough for most 4K and any 1080p", SpeedTest.enoughFor(84.0))
        assertEquals("Too slow for most videos", SpeedTest.enoughFor(1.0))
    }
}
