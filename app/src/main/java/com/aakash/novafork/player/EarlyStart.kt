package com.aakash.novafork.player

import android.util.Log
import com.aakash.novafork.sources.LocalVideoServer
import com.aakash.novafork.sources.RemoteFiles
import com.aakash.novafork.sources.RemoteRead
import com.aakash.novafork.sources.abortable
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.net.InetAddress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The bytes of a video kept in memory: its start, and its end where many files hold their index. */
internal class PrefetchedVideo(
    override val total: Long,
    private val head: ByteArray,
    private val tail: ByteArray,
    private val openRest: suspend (from: Long) -> RemoteRead,
) : LocalVideoServer.Content {
    // libVLC looks at the file, not at this.
    override val mimeType = "application/octet-stream"

    override suspend fun open(from: Long): RemoteRead {
        val tailAt = total - tail.size
        if (from >= tailAt && tail.isNotEmpty()) {
            return RemoteRead(ByteArrayInputStream(tail, (from - tailAt).toInt(), (total - from).toInt()), from, total)
        }
        if (from >= head.size) return openRest(from)
        val kept = ByteArrayInputStream(head, from.toInt(), head.size - from.toInt())
        if (head.size >= total) return RemoteRead(kept, from, total)
        // The rest is only asked for once the start has been read.
        return RemoteRead(SequenceInputStream(kept, LateStream { openRest(head.size.toLong()) }), from, total)
    }

    private class LateStream(private val open: suspend () -> RemoteRead) : InputStream() {
        private var read: RemoteRead? = null
        private fun source(): InputStream = (read ?: kotlinx.coroutines.runBlocking { open() }.also { read = it }).stream
        override fun read(): Int = source().read()
        override fun read(b: ByteArray, off: Int, len: Int): Int = source().read(b, off, len)
        override fun close() {
            read?.close()
        }
    }

    companion object {
        private const val HEAD_BYTES = 8 * 1024 * 1024
        private const val TAIL_BYTES = 1024 * 1024

        /** Reads the start and the end through [open]; null when the source can't start in the middle. */
        suspend fun load(
            open: suspend (from: Long, validator: String?) -> RemoteRead,
            headBytes: Int = HEAD_BYTES,
            tailBytes: Int = TAIL_BYTES,
        ): PrefetchedVideo? {
            val first = open(0L, null)
            val total = first.total
            val validator = first.validator
            val head = first.abortable { if (total <= 0) null else it.stream.readUpTo(minOf(headBytes.toLong(), total).toInt()) } ?: return null
            if (head.size < minOf(headBytes.toLong(), total)) return null
            val tailSize = minOf(tailBytes.toLong(), total - head.size).toInt()
            // Asked for even when small: it shows that the source can start in the middle.
            val tail = if (tailSize == 0) ByteArray(0) else open(total - tailSize, validator).abortable { read ->
                if (read.start != total - tailSize || (read.total > 0 && read.total != total)) null else read.stream.readUpTo(tailSize)
            } ?: return null
            if (tail.size < tailSize) return null
            return PrefetchedVideo(total, head, tail) { from ->
                open(from, validator).also { read ->
                    if (read.start != from) {
                        read.close()
                        throw IOException("The file changed")
                    }
                }
            }
        }

        private fun InputStream.readUpTo(size: Int): ByteArray {
            val bytes = ByteArray(size)
            var length = 0
            while (length < size) {
                val count = read(bytes, length, size - length)
                if (count < 0) return bytes.copyOf(length)
                length += count
            }
            return bytes
        }
    }
}

/**
 * Loads the start of the next network video while this one ends (owner's pick 21), so that it
 * starts at once. libVLC can't take bytes loaded ahead, but it reads a local address like any
 * other: the next video opens through a server on this phone that has the first megabytes in
 * memory already and fetches the rest as it is asked for. Measured with VLC 3 on a slow server:
 * 0.7 s to start instead of 2.3 to 4.5 s. Main thread only.
 */
internal class EarlyStart(
    private val scope: CoroutineScope,
    private val load: suspend (videoId: Long) -> Pair<String, PrefetchedVideo>?,
) {
    private var wanted: Long? = null
    private var job: Job? = null
    private var ready: Pair<String, PrefetchedVideo>? = null

    /** The server of the video playing now; the one before it is closed as the next opens. */
    private var server: LocalVideoServer? = null

    /** [uri] plays through the server at the moment, and not a second time if that fails. */
    var playing: String? = null
        private set

    /** This video has [remainingMs] to go and [next] follows it. */
    fun onTime(remainingMs: Long, next: () -> Long?) {
        if (remainingMs !in 1..BEFORE_END_MS) return
        val nextId = next()
        if (nextId == null || nextId == wanted) return
        wanted = nextId
        ready = null
        job?.cancel()
        job = scope.launch {
            try {
                ready = load(nextId)
                if (ready != null) PlayerDiagnostics.record("next video: its start is loaded")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // It starts the usual way then.
                Log.w("EarlyStart", "Loading the next start failed: ${e.javaClass.simpleName}")
            }
        }
    }

    /** The local address to open instead of [uri] when its start is loaded; whatever else was loaded goes. */
    suspend fun take(uri: String): String? {
        val video = ready?.takeIf { it.first == uri }?.second
        clear()
        if (video == null) return null
        return try {
            val own = LocalVideoServer(InetAddress.getByName("127.0.0.1"))
            server = own
            val extension = uri.substringBefore('?').substringAfterLast('.', "").takeIf { it.length in 1..4 } ?: "mkv"
            val address = withContext(Dispatchers.IO) { own.serve(video, extension) }
            playing = uri
            address
        } catch (e: IOException) {
            Log.w("EarlyStart", "No local server", e)
            null
        }
    }

    fun clear() {
        job?.cancel()
        wanted = null
        ready = null
        playing = null
        server?.close()
        server = null
    }

    private companion object {
        const val BEFORE_END_MS = 60_000L
    }
}
