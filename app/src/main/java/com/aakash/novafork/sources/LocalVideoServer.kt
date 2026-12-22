package com.aakash.novafork.sources

import android.util.Log
import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking

/**
 * A small HTTP server for single videos: for the player on this phone itself, and for a TV while
 * one plays from it. It listens on [address] alone, from the first [serve] until [close], and only
 * answers under paths nobody can guess; everything else is "not found".
 */
internal class LocalVideoServer(private val address: InetAddress) : Closeable {
    /** A video to hand out. [open] is called from many threads, each time for the bytes from a place on. */
    interface Content {
        val total: Long
        val mimeType: String

        /** More answer headers, as a TV asks for them. */
        val headers: Map<String, String> get() = emptyMap()
        suspend fun open(from: Long): RemoteRead
    }

    private val contents = ConcurrentHashMap<String, Content>()
    private val clients: MutableSet<Socket> = Collections.newSetFromMap(ConcurrentHashMap())
    private var socket: ServerSocket? = null
    @Volatile private var closed = false

    /** Hands out [content] and returns its address; [extension] helps a player that goes by names. */
    @Synchronized
    fun serve(content: Content, extension: String): String {
        // A late caller must not make it listen again.
        if (closed) throw IOException("Closed")
        val open = socket ?: listen()
        val path = "/" + randomName() + "/video." + extension.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }.ifEmpty { "mkv" }
        contents[path] = content
        val host = address.hostAddress.orEmpty().substringBefore('%')
        return "http://${if (':' in host) "[$host]" else host}:${open.localPort}$path"
    }

    @Synchronized
    override fun close() {
        closed = true
        contents.clear()
        try {
            socket?.close()
        } catch (e: IOException) {
            Log.w(TAG, "Closing the server failed", e)
        }
        socket = null
        clients.forEach(::drop)
    }

    private fun listen(): ServerSocket {
        val server = ServerSocket()
        server.bind(InetSocketAddress(address, 0), BACKLOG)
        socket = server
        thread(name = "video-server", isDaemon = true) {
            while (true) {
                val client = try {
                    server.accept()
                } catch (e: IOException) {
                    // Closed.
                    return@thread
                }
                // One can still get in just as it closes.
                if (closed || clients.size >= MAX_CLIENTS) {
                    drop(client)
                    continue
                }
                clients += client
                thread(name = "video-client", isDaemon = true) {
                    try {
                        client.soTimeout = REQUEST_TIMEOUT_MS
                        answer(client)
                    } catch (e: Exception) {
                        // The player closes connections as it seeks: nothing unusual.
                        Log.d(TAG, "A connection ended: ${e.javaClass.simpleName}")
                    } finally {
                        clients -= client
                        drop(client)
                    }
                }
            }
        }
        return server
    }

    private fun drop(client: Socket) {
        try {
            client.close()
        } catch (e: IOException) {
            // Gone already.
        }
    }

    private fun answer(client: Socket) {
        val request = readHead(client) ?: return
        val first = request.first().split(' ')
        val out = client.getOutputStream()
        val method = first.getOrNull(0)
        val content = contents[first.getOrNull(1).orEmpty()]
        if (content == null) return out.head("404 Not Found", mapOf("Content-Length" to "0"))
        if (method != "GET" && method != "HEAD") return out.head("405 Method Not Allowed", mapOf("Content-Length" to "0"))
        val asked = request.drop(1).firstOrNull { it.startsWith("range:", ignoreCase = true) }?.substringAfter(':')?.trim()
        val range = asked?.let { ByteRange.parse(it, content.total) }
        if (range == ByteRange.OUTSIDE) {
            return out.head("416 Range Not Satisfiable", mapOf("Content-Range" to "bytes */${content.total}", "Content-Length" to "0"))
        }
        val from = range?.first ?: 0L
        val last = range?.last ?: (content.total - 1)
        val headers = buildMap {
            put("Content-Type", content.mimeType)
            put("Accept-Ranges", "bytes")
            put("Content-Length", (last - from + 1).toString())
            if (range != null) put("Content-Range", "bytes $from-$last/${content.total}")
            putAll(content.headers)
        }
        out.head(if (range != null) "206 Partial Content" else "200 OK", headers)
        if (method == "GET") send(content, from, last, out)
    }

    /** Sends bytes [from] to [last]; a source that lets go in between is asked for the rest. */
    private fun send(content: Content, from: Long, last: Long, out: OutputStream) {
        val buffer = ByteArray(BUFFER_BYTES)
        var at = from
        var failures = 0
        while (at <= last) {
            var broke: IOException? = null
            runBlocking { content.open(at) }.use { read ->
                if (read.start != at) throw IOException("The source can't start in the middle")
                while (at <= last) {
                    val count = try {
                        read.stream.read(buffer, 0, minOf(buffer.size.toLong(), last - at + 1).toInt())
                    } catch (e: IOException) {
                        broke = e
                        break
                    }
                    if (count < 0) {
                        broke = IOException("The source ended early")
                        break
                    }
                    out.write(buffer, 0, count)
                    at += count
                    failures = 0
                }
            }
            broke?.let { if (++failures > MAX_FAILURES) throw it }
        }
        out.flush()
    }

    /** The request line and headers, or null for something that isn't HTTP. */
    private fun readHead(client: Socket): List<String>? {
        val input = client.getInputStream()
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) {
            val byte = input.read()
            if (byte < 0 || head.length > MAX_HEAD) return null
            head.append(byte.toChar())
        }
        return head.trim().split("\r\n").filter { it.isNotEmpty() }.ifEmpty { null }
    }

    private fun OutputStream.head(status: String, headers: Map<String, String>) {
        val text = buildString {
            append("HTTP/1.1 ").append(status).append("\r\n")
            for ((name, value) in headers) append(name).append(": ").append(value).append("\r\n")
            append("Connection: close\r\n\r\n")
        }
        write(text.toByteArray(Charsets.ISO_8859_1))
        flush()
    }

    private companion object {
        const val TAG = "LocalVideoServer"
        const val BACKLOG = 16
        const val MAX_CLIENTS = 16
        const val MAX_HEAD = 16_384
        const val MAX_FAILURES = 2
        const val REQUEST_TIMEOUT_MS = 15_000
        const val BUFFER_BYTES = 128 * 1024

        fun randomName(): String = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
    }
}

/** The bytes a "Range" header asks for. */
internal object ByteRange {
    val OUTSIDE: LongRange = LongRange.EMPTY
    private val RANGE = Regex("""bytes\s*=\s*(\d*)\s*-\s*(\d*)""")

    /** Null for a header that means nothing here (the whole file then); [OUTSIDE] past the end. */
    fun parse(header: String, total: Long): LongRange? {
        val (from, to) = RANGE.matchEntire(header.trim())?.destructured ?: return null
        if (from.isEmpty()) {
            val length = to.toLongOrNull() ?: return null
            return if (length <= 0 || total <= 0) OUTSIDE else (total - length).coerceAtLeast(0) until total
        }
        val start = from.toLongOrNull() ?: return null
        val end = if (to.isEmpty()) total - 1 else (to.toLongOrNull() ?: return null).coerceAtMost(total - 1)
        return if (start >= total || end < start) OUTSIDE else start..end
    }
}
