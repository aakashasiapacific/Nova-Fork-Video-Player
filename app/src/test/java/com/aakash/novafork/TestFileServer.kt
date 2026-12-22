package com.aakash.novafork

import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import kotlin.concurrent.thread

/** A small HTTP server on this machine with one file, for what reads network videos. */
class TestFileServer(@Volatile var file: ByteArray) : Closeable {
    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val url: String = "http://127.0.0.1:${socket.localPort}/film.mkv"

    /** "Range" of each request so far, "" for none. */
    val ranges: MutableList<String> = Collections.synchronizedList(mutableListOf())
    val authorizations: MutableList<String> = Collections.synchronizedList(mutableListOf())

    @Volatile var acceptsRanges = true

    @Volatile var etag: String? = "\"one\""

    /** The connection breaks after this many bytes of an answer. */
    @Volatile var cutAfter: Int? = null

    @Volatile var status: Int? = null

    /** Waits this long before each 64 KB. */
    @Volatile var delayMs: Long = 0L

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (e: IOException) {
                    return@thread
                }
                thread(isDaemon = true) {
                    try {
                        client.use(::answer)
                    } catch (e: IOException) {
                        // The reader went away.
                    }
                }
            }
        }
    }

    private fun answer(client: Socket) {
        val lines = generateSequence(client.getInputStream().bufferedReader().let { it::readLine }) .takeWhile { it.isNotEmpty() }.toList()
        val headers = lines.drop(1).associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        val range = headers["range"].orEmpty()
        ranges += range
        authorizations += headers["authorization"].orEmpty()
        val out = client.getOutputStream()
        val body = file
        status?.let {
            out.write("HTTP/1.1 $it No\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            return
        }
        val same = headers["if-range"].let { it == null || it == etag }
        val from = if (acceptsRanges && same) range.removePrefix("bytes=").substringBefore('-').toIntOrNull() else null
        if (from != null && from >= body.size) {
            out.write("HTTP/1.1 416 No\r\nContent-Range: bytes */${body.size}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            return
        }
        val start = from ?: 0
        val head = buildString {
            append(if (from != null) "HTTP/1.1 206 Partial\r\nContent-Range: bytes $start-${body.size - 1}/${body.size}\r\n" else "HTTP/1.1 200 OK\r\n")
            etag?.let { append("ETag: $it\r\n") }
            append("Content-Length: ${body.size - start}\r\nConnection: close\r\n\r\n")
        }
        out.write(head.toByteArray())
        val end = cutAfter?.let { minOf(body.size, start + it) } ?: body.size
        var at = start
        while (at < end) {
            if (delayMs > 0) Thread.sleep(delayMs)
            val count = minOf(64 * 1024, end - at)
            out.write(body, at, count)
            out.flush()
            at += count
        }
    }

    override fun close() = socket.close()
}
