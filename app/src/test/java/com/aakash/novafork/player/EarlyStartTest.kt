package com.aakash.novafork.player

import com.aakash.novafork.TestFileServer
import com.aakash.novafork.sources.ByteRange
import com.aakash.novafork.sources.LocalVideoServer
import com.aakash.novafork.sources.RemoteFiles
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

/** The start of the next video, loaded early and handed to the player by a server on this phone (21). */
class EarlyStartTest {
    private val film = ByteArray(2_000_000) { (it * 13 + it / 255).toByte() }
    private val origin = TestFileServer(film)
    private val client = OkHttpClient()
    private val local = LocalVideoServer(InetAddress.getByName("127.0.0.1"))

    @After
    fun stop() {
        origin.close()
        local.close()
    }

    private suspend fun load() = PrefetchedVideo.load(
        { from, validator -> RemoteFiles.openUrl(client, origin.url, emptyList(), from, validator) },
        headBytes = 300_000,
        tailBytes = 50_000,
    )

    private fun get(url: String, range: String? = null, method: String = "GET"): Pair<HttpURLConnection, ByteArray> {
        val connection = URL(url).openConnection(java.net.Proxy.NO_PROXY) as HttpURLConnection
        connection.requestMethod = method
        range?.let { connection.setRequestProperty("Range", it) }
        val body = if (connection.responseCode < 400) connection.inputStream.readBytes() else ByteArray(0)
        return connection to body
    }

    @Test
    fun servesTheWholeFileAndAsksOnlyForTheRest() = runBlocking {
        val url = local.serve(checkNotNull(load()), "mkv")
        assertArrayEquals(film, get(url).second)
        assertEquals(listOf("", "bytes=1950000-", "bytes=300000-"), origin.ranges.toList())
        origin.ranges.clear()
        // The start and the end come from memory.
        assertArrayEquals(film.copyOfRange(0, 1000), get(url, "bytes=0-999").second)
        assertArrayEquals(film.copyOfRange(1_960_000, 2_000_000), get(url, "bytes=1960000-").second)
        assertEquals(0, origin.ranges.size)
        val (answer, middle) = get(url, "bytes=700000-700099")
        assertEquals("bytes 700000-700099/2000000", answer.getHeaderField("Content-Range"))
        assertArrayEquals(film.copyOfRange(700_000, 700_100), middle)
    }

    @Test
    fun aSourceThatBreaksOffIsAskedForTheRest() = runBlocking {
        val video = checkNotNull(load())
        origin.cutAfter = 600_000
        assertArrayEquals(film, get(local.serve(video, "mkv")).second)
    }

    @Test
    fun onlyTheExactAddressAnswersAndOnlyWhileOpen() = runBlocking {
        val url = local.serve(checkNotNull(load()), "mkv")
        assertEquals(404, get(url.substringBeforeLast('/')).first.responseCode)
        assertEquals(404, get(URL(url).let { "http://${it.host}:${it.port}/" }).first.responseCode)
        assertEquals(416, get(url, "bytes=2000000-").first.responseCode)
        val (head, body) = get(url, method = "HEAD")
        assertEquals("2000000", head.getHeaderField("Content-Length"))
        assertEquals(0, body.size)
        local.close()
        try {
            get(url)
            fail()
        } catch (e: IOException) {
            // Nobody listens.
        }
    }

    @Test
    fun aServerThatCantStartInTheMiddleIsNotUsed() = runBlocking {
        origin.acceptsRanges = false
        assertNull(load())
    }

    @Test
    fun rangesAreReadAsAsked() {
        assertEquals(0L..99L, ByteRange.parse("bytes=0-", 100))
        assertEquals(90L..99L, ByteRange.parse("bytes=-10", 100))
        assertEquals(5L..99L, ByteRange.parse("bytes=5-1000", 100))
        assertEquals(ByteRange.OUTSIDE, ByteRange.parse("bytes=100-", 100))
        assertNull(ByteRange.parse("bytes=0-1,5-6", 100))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun loadsOnceNearTheEndAndOnlyForThatVideo() = runTest {
        val video = checkNotNull(runBlocking { load() })
        val asked = mutableListOf<Long>()
        val early = EarlyStart(backgroundScope) { id -> asked += id; "smb://nas/$id.mkv" to video }
        early.onTime(300_000) { 7 }
        testScheduler.runCurrent()
        assertEquals(emptyList<Long>(), asked)
        repeat(5) {
            early.onTime(50_000L - it) { 7 }
            testScheduler.runCurrent()
        }
        assertEquals(listOf(7L), asked)
        assertNull("another video opens", early.take("smb://nas/8.mkv"))
        early.onTime(50_000) { 7 }
        testScheduler.runCurrent()
        val address = checkNotNull(early.take("smb://nas/7.mkv"))
        assertEquals("smb://nas/7.mkv", early.playing)
        assertArrayEquals(film.copyOf(10), get(address, "bytes=0-9").second)
        assertNull("not twice", early.take("smb://nas/7.mkv"))
        assertNull(early.playing)
        assertNotNull(address)
        early.clear()
    }
}
