package com.aakash.novafork.sources

import com.aakash.novafork.sources.music.OnlineMusicArt
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OnlineMusicArtTest {
    @get:Rule val folder = TemporaryFolder()

    /** Answers one request with [sent] bytes of a picture said to be [length] long (null: in chunks, the last one missing), then hangs up. */
    private fun download(length: Int?, sent: Int, into: File) = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
        thread(isDaemon = true) {
            server.accept().use { socket ->
                val lines = socket.getInputStream().bufferedReader()
                while (!lines.readLine().isNullOrEmpty()) Unit
                socket.getOutputStream().apply {
                    val size = if (length != null) "Content-Length: $length" else "Transfer-Encoding: chunked"
                    write("HTTP/1.1 200 OK\r\n$size\r\nConnection: close\r\n\r\n".toByteArray())
                    if (length == null) write("${Integer.toHexString(sent * 2)}\r\n".toByteArray())
                    write(ByteArray(sent))
                    flush()
                }
            }
        }
        OnlineMusicArt.download("http://127.0.0.1:${server.localPort}/cover.jpg", into)
    }

    @Test
    fun aDownloadThatBreaksOffLeavesNothingBehind() {
        assertThrows(IOException::class.java) { download(length = 50_000, sent = 20_000, into = File(folder.root, "cover")) }
        assertEquals(emptyList<String>(), folder.root.list().orEmpty().toList())
    }

    @Test
    fun aConnectionThatFailsHalfwayLeavesNothingBehind() {
        assertThrows(IOException::class.java) { download(length = null, sent = 20_000, into = File(folder.root, "cover")) }
        assertEquals(emptyList<String>(), folder.root.list().orEmpty().toList())
    }

    @Test
    fun aWholePictureIsKept() {
        val cover = File(folder.root, "cover")
        download(length = 50_000, sent = 50_000, into = cover)
        assertEquals(listOf("cover"), folder.root.list().orEmpty().toList())
        assertEquals(50_000L, cover.length())
    }
}
