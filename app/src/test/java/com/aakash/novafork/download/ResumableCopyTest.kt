package com.aakash.novafork.download

import com.aakash.novafork.TestFileServer
import com.aakash.novafork.sources.RemoteFiles
import com.aakash.novafork.sources.RemoteRefusedException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Downloads that stop and go on (23), against a real HTTP server on this machine. */
class ResumableCopyTest {
    @get:Rule val folder = TemporaryFolder()
    private val film = ByteArray(3_000_000) { (it * 31 + it / 251).toByte() }
    private val server = TestFileServer(film)
    private val client = OkHttpClient()
    private val disk by lazy { folder.newFile() }
    private var known = ResumableCopy.Known(0, null)

    @After fun stop() = server.close()

    private suspend fun copy(onProgress: suspend (Long) -> Unit = {}) = ResumableCopy(
        open = { from, validator -> RemoteFiles.openUrl(client, server.url.replace("http://", "http://me:pass%20word@"), emptyList(), from, validator) },
        file = DiskPartial(disk),
    ).run(known, onStart = { known = it }, onProgress = { copied, _ -> onProgress(copied) })

    private suspend fun broken() = try {
        copy()
        fail("The connection was cut")
    } catch (e: IOException) {
        // As it should.
    }

    @Test
    fun goesOnWhereItStopped() = runBlocking {
        server.cutAfter = 1_000_000
        broken()
        assertEquals(1_000_000L, disk.length())
        server.cutAfter = null
        copy()
        assertArrayEquals(film, disk.readBytes())
        assertEquals(listOf("", "bytes=1000000-"), server.ranges.toList())
        assertTrue(server.authorizations.all { it.startsWith("Basic ") })
    }

    @Test
    fun aServerWithoutRangesStartsAgain() = runBlocking {
        server.acceptsRanges = false
        server.cutAfter = 1_000_000
        broken()
        server.cutAfter = null
        copy()
        assertArrayEquals(film, disk.readBytes())
    }

    @Test
    fun aFileChangedInBetweenIsCopiedAfresh() = runBlocking {
        server.cutAfter = 1_000_000
        broken()
        server.cutAfter = null
        server.file = film.reversedArray()
        server.etag = "\"two\""
        copy()
        assertArrayEquals(server.file, disk.readBytes())
        // And without the server's word for it, by its size.
        server.etag = null
        known = ResumableCopy.Known(film.size.toLong(), null)
        disk.writeBytes(ByteArray(500_000))
        server.file = film.copyOf(2_500_000)
        copy()
        assertArrayEquals(server.file, disk.readBytes())
    }

    @Test
    fun aWholeFileIsNotAskedForAgain() = runBlocking {
        copy()
        copy()
        assertEquals(1, server.ranges.size)
    }

    @Test
    fun aCancelDoesNotWaitForTheServer() = runBlocking {
        server.delayMs = 3_000
        val started = System.nanoTime()
        val job = async(Dispatchers.IO) { copy() }
        delay(400)
        job.cancel()
        try {
            job.await()
        } catch (e: CancellationException) {
            // Cancelled.
        }
        assertTrue((System.nanoTime() - started) / 1_000_000 < 2_000)
    }

    /** A server that takes the call and says nothing: a pause or cancel then waited a minute for it. */
    @Test
    fun aCancelDoesNotWaitForTheFirstAnswer() = runBlocking {
        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { silent ->
            val job = async(Dispatchers.IO) {
                RemoteFiles.openUrl(client, "http://127.0.0.1:${silent.localPort}/film.mkv", emptyList(), 0L, null)
            }
            val asked = withContext(Dispatchers.IO) { silent.accept() }
            delay(300)
            val started = System.nanoTime()
            job.cancel()
            job.join()
            assertTrue((System.nanoTime() - started) / 1_000_000 < 2_000)
            asked.close()
        }
    }

    @Test
    fun aRefusalSaysWhy() = runBlocking {
        server.status = 401
        try {
            copy()
            fail()
        } catch (e: RemoteRefusedException) {
            assertEquals("The server refused the login", e.message)
        }
    }

    private class DiskPartial(private val file: File) : PartialFile {
        override fun size() = file.length()
        override fun append(keep: Long): OutputStream = FileOutputStream(file, true).apply { channel.truncate(keep) }
    }
}
