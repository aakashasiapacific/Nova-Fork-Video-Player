package com.aakash.novafork.sources

import com.aakash.novafork.data.LibraryRepository
import com.aakash.novafork.data.db.SourceEntity
import com.aakash.novafork.data.db.VideoEntity
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * How fast videos come from a network source (owner's pick 27): reads part of the largest one
 * there for a few seconds and throws it away.
 */
internal class SpeedTest(
    private val open: suspend (SourceEntity, String, Long) -> RemoteRead,
    private val limitMs: Long = LIMIT_MS,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    /** The speed in Mbit/s; [onSpeed] hears it as it goes. Throws with a message fit for the user. */
    suspend fun run(source: SourceEntity, video: VideoEntity, onSpeed: (Double) -> Unit): Double = withContext(Dispatchers.IO) {
        // From inside the file: servers tend to hold a file's start in memory.
        val from = (video.sizeBytes ?: 0L) / 3
        open(source, video.uri, from).abortable { read ->
            val buffer = ByteArray(BUFFER_BYTES)
            if (read.stream.read(buffer) < 0) throw IOException("The server sent nothing")
            // Timed from the first bytes on: finding the file is not its speed.
            val started = now()
            var bytes = 0L
            var told = started
            while (true) {
                coroutineContext.ensureActive()
                val time = now()
                if (time - started >= limitMs || bytes >= LIMIT_BYTES) break
                if (time - told >= TELL_MS) {
                    told = time
                    onSpeed(mbps(bytes, time - started))
                }
                val count = read.stream.read(buffer)
                if (count < 0) break
                bytes += count
            }
            if (bytes == 0L) throw IOException("The video is too small to test with")
            mbps(bytes, now() - started)
        }
    }

    companion object {
        private const val LIMIT_MS = 8_000L

        /** A gigabit network needs no longer to show itself. */
        private const val LIMIT_BYTES = 400_000_000L
        private const val TELL_MS = 300L
        private const val BUFFER_BYTES = 256 * 1024

        /** The video of [sourceId] to read: the largest, which lasts the longest. Null when there is none. */
        suspend fun pick(library: LibraryRepository, sourceId: Long): VideoEntity? = withContext(Dispatchers.Default) {
            library.observeVideos().first().map { it.video }.filter { it.sourceId == sourceId }.maxByOrNull { it.sizeBytes ?: 0L }
        }

        fun mbps(bytes: Long, ms: Long): Double = bytes * 8.0 / 1000.0 / ms.coerceAtLeast(1)

        /** "84 Mbps". */
        fun label(mbps: Double): String =
            if (mbps < 10) String.format(Locale.ROOT, "%.1f Mbps", mbps) else "${mbps.toInt()} Mbps"

        /** What a video may need at most to play without waiting, with some to spare. */
        fun enoughFor(mbps: Double): String = when {
            mbps >= 120 -> "Enough for everything, 4K Blu-ray copies too"
            mbps >= 50 -> "Enough for most 4K and any 1080p"
            mbps >= 25 -> "Enough for 1080p and lighter 4K"
            mbps >= 10 -> "Enough for most 1080p, not for 4K"
            mbps >= 5 -> "Enough for 720p and lighter 1080p"
            mbps >= 2 -> "Enough for DVD quality only"
            else -> "Too slow for most videos"
        }
    }
}
