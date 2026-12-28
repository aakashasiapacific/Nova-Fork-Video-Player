package com.aakash.novafork.sources

import com.aakash.novafork.data.PlaybackOptions
import com.aakash.novafork.data.SmbBrowser
import com.aakash.novafork.data.db.SourceEntity
import com.aakash.novafork.data.db.SourceType
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import kotlin.coroutines.coroutineContext

/**
 * Part of a network video, being read. [start] is the byte the [stream] really begins at: 0 when
 * the server can't start in the middle, or when the file is no longer the one asked about.
 */
internal class RemoteRead(
    val stream: InputStream,
    val start: Long,
    /** The whole file's size, or -1 when the server doesn't tell. */
    val total: Long,
    /** The server's name for this version of the file (ETag or date), to ask for the rest of the same one later. */
    val validator: String? = null,
    private val call: Call? = null,
) : Closeable {
    /** Stops a read that is under way, from any thread; [close] alone would wait for it. */
    fun abort() {
        if (call != null) call.cancel() else close()
    }

    override fun close() {
        try {
            stream.close()
        } catch (e: IOException) {
            // Being dropped anyway.
        }
    }
}

/**
 * Reads with [block] and closes. A read waits for the network, not for a cancel: it is cut off then.
 */
internal suspend fun <T> RemoteRead.abortable(block: suspend (RemoteRead) -> T): T = coroutineScope {
    // Undispatched: it is there however soon the cancel comes.
    val watch = launch(Dispatchers.IO, CoroutineStart.UNDISPATCHED) {
        try {
            awaitCancellation()
        } finally {
            abort()
        }
    }
    try {
        block(this@abortable)
    } catch (e: IOException) {
        // Cancelled, rather than broken.
        coroutineContext.ensureActive()
        throw e
    } finally {
        close()
        watch.cancel()
    }
}

/** Opens with [open] off the main thread; what a cancelled caller no longer gets is closed. */
internal suspend fun openOnIo(open: suspend () -> RemoteRead): RemoteRead {
    val opened = AtomicReference<RemoteRead?>(null)
    try {
        withContext(Dispatchers.IO) { opened.set(open()) }
    } catch (e: CancellationException) {
        opened.getAndSet(null)?.run {
            abort()
            close()
        }
        throw e
    }
    return opened.getAndSet(null) ?: throw IOException("Couldn't open the file")
}

/** Like [Call.execute], but a cancel ends the wait for the server's answer. */
private suspend fun Call.answer(): Response {
    val call = this
    var response: Response? = null
    try {
        return coroutineScope {
            val answered = AtomicBoolean()
            val watch = launch(Dispatchers.IO, CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    if (!answered.get()) call.cancel()
                }
            }
            try {
                call.execute().also { response = it }
            } catch (e: IOException) {
                // Cancelled, rather than broken.
                coroutineContext.ensureActive()
                throw e
            } finally {
                answered.set(true)
                watch.cancel()
            }
        }
    } catch (e: CancellationException) {
        response?.close()
        throw e
    }
}

/** The server answered, but not with the file: [code] is its HTTP status. */
internal class RemoteRefusedException(val code: Int) : IOException(
    when (code) {
        401, 403 -> "The server refused the login"
        404, 410 -> "The file is no longer on the server"
        else -> "The server answered $code"
    },
)

/**
 * Reads the original files of network sources from any place: SMB shares through the app's smbj
 * browser, everything else over HTTP with the login or token playback uses. What downloads, the
 * speed test and the servers for the player and for TVs read with. FTP, SFTP and NFS are only
 * read by libVLC's own modules, so not here ([canRead]).
 */
internal class RemoteFiles(
    http: () -> OkHttpClient,
    private val smb: () -> SmbBrowser,
    private val playbackOptions: () -> Map<SourceType, PlaybackOptions>,
    /** Throws when the network may not be used now (see [com.aakash.novafork.data.WifiOnly]). */
    private val mayRead: () -> Unit = {},
) {
    private val client by lazy {
        // No cache (a film would fill it) and patience with slow servers.
        http().newBuilder()
            .cache(null)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Opens [uri], a video of [source], at byte [from]. With the [validator] of an earlier read a
     * file that changed since comes from its start again (see [RemoteRead.start]).
     */
    suspend fun open(source: SourceEntity, uri: String, from: Long = 0L, validator: String? = null): RemoteRead =
        openOnIo {
            mayRead()
            if (source.type == SourceType.SMB) openSmb(uri, from) else openHttp(source, uri, from, validator)
        }

    private suspend fun openSmb(uri: String, from: Long): RemoteRead {
        val handle = smb().open(uri)
        val start = if (from in 0..handle.length) from else 0L
        try {
            // smbj moves its read offset without reading; anything else skips what it must.
            var left = start
            while (left > 0) {
                val skipped = handle.stream.skip(left)
                if (skipped <= 0) throw IOException("Couldn't read on from the middle of the file")
                left -= skipped
            }
        } catch (e: IOException) {
            handle.stream.close()
            throw e
        }
        return RemoteRead(handle.stream, start, handle.length)
    }

    private suspend fun openHttp(source: SourceEntity, uri: String, from: Long, validator: String?): RemoteRead {
        val hook = playbackOptions()[source.type]
        val playUri = hook?.playUri(source, uri) ?: uri
        val options = hook?.mediaOptions(source, uri).orEmpty()
        return openUrl(client, playUri, options, from, validator)
    }

    companion object {
        private const val READ_TIMEOUT_SECONDS = 60L
        private val RANGE = Regex("""bytes\s+(\d+)-\d*/(\d+|\*)""")
        private val WHOLE = Regex("""bytes\s+\*/(\d+)""")

        fun canRead(type: SourceType?): Boolean = when (type) {
            SourceType.SMB, SourceType.WEBDAV, SourceType.UPNP, SourceType.JELLYFIN, SourceType.EMBY, SourceType.PLEX -> true
            else -> false
        }

        /** Opens a web address at byte [from], signed in as libVLC would be by its user info and [options]. */
        suspend fun openUrl(client: OkHttpClient, playUri: String, options: List<String>, from: Long, validator: String?): RemoteRead {
            // The address may hold a token: never put it in an error message.
            val url = playUri.toHttpUrlOrNull() ?: throw IOException("Not a web address")
            val request = Request.Builder()
                .url(url.newBuilder().username("").password("").build())
                // As it is on the server: a compressed copy has other byte positions.
                .header("Accept-Encoding", "identity")
            // libVLC takes a WebDAV login inside the address; HTTP wants it as a header.
            if (url.username.isNotEmpty()) request.header("Authorization", Credentials.basic(url.username, url.password))
            for (option in options) {
                when {
                    option.startsWith(":http-user-agent=") -> request.header("User-Agent", option.substringAfter('='))
                    option.startsWith(":http-referrer=") -> request.header("Referer", option.substringAfter('='))
                }
            }
            if (from > 0) {
                request.header("Range", "bytes=$from-")
                // Weak validators may not be used for ranges (RFC 9110); the size is compared instead.
                if (validator != null && !validator.startsWith("W/")) request.header("If-Range", validator)
            }
            val call = client.newCall(request.build())
            val response = call.answer()
            val contentRange = response.header("Content-Range").orEmpty()
            if (response.code == 416 && from > 0) {
                response.close()
                val total = WHOLE.find(contentRange)?.groupValues?.get(1)?.toLongOrNull() ?: -1L
                // Nothing left to read, or a shorter file than before: from the start then.
                return if (total == from) RemoteRead(ByteArrayInputStream(ByteArray(0)), from, total, validator)
                else openUrl(client, playUri, options, 0L, null)
            }
            if (!response.isSuccessful) {
                response.close()
                throw RemoteRefusedException(response.code)
            }
            val body = response.body ?: throw IOException("The server sent nothing")
            val sent = response.header("ETag")?.takeIf { it.isNotBlank() && !it.startsWith("W/") } ?: response.header("Last-Modified")
            if (response.code != 206) return RemoteRead(body.byteStream(), 0L, body.contentLength(), sent, call)
            val range = RANGE.find(contentRange)
            val start = range?.groupValues?.get(1)?.toLongOrNull()
            if (start != from) {
                response.close()
                throw IOException("The server sent another part of the file")
            }
            return RemoteRead(body.byteStream(), start, range.groupValues[2].toLongOrNull() ?: -1L, sent, call)
        }
    }
}
