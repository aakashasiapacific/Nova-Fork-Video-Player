package com.aakash.novafork.download

import com.aakash.novafork.sources.RemoteRead
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext

/** The unfinished copy on the phone. */
internal interface PartialFile {
    fun size(): Long

    /** For writing on after the first [keep] bytes; whatever is behind them goes. */
    fun append(keep: Long): OutputStream
}

/** The phone couldn't take the file (full, or no access): trying again soon would not help. */
internal class CopyWriteException(cause: IOException) : IOException(cause.message, cause)

/**
 * Copies a network video into a [PartialFile], going on where an earlier try stopped: what is on
 * disk is counted, and only the rest is asked for. A server that can't start in the middle sends
 * the file from its start, and a file that is no longer the same one is copied afresh.
 */
internal class ResumableCopy(
    private val open: suspend (from: Long, validator: String?) -> RemoteRead,
    private val file: PartialFile,
) {
    /** What is known of the file being copied. */
    data class Known(val total: Long, val validator: String?)

    /** Copies the rest; returns once the whole file is there. Throws [IOException] when the connection breaks. */
    suspend fun run(
        known: Known,
        checkRoom: (needed: Long) -> Unit = {},
        onStart: suspend (Known) -> Unit = {},
        onProgress: suspend (copied: Long, total: Long) -> Unit,
    ) {
        val have = file.size()
        if (known.total > 0 && have == known.total) {
            onProgress(have, known.total)
            return
        }
        // Without its size it can't be told whether what is there is of this file.
        val from = if (known.total > 0 && have < known.total) have else 0L
        var read = open(from, known.validator)
        if (read.start > 0 && read.total > 0 && read.total != known.total) {
            read.close()
            read = open(0L, null)
        }
        copy(read, checkRoom, onStart, onProgress)
    }

    private suspend fun copy(
        read: RemoteRead,
        checkRoom: (Long) -> Unit,
        onStart: suspend (Known) -> Unit,
        onProgress: suspend (Long, Long) -> Unit,
    ) = coroutineScope {
        // A read waits for the network, not for a cancel: cut it off then.
        val watch = launch(Dispatchers.IO) {
            try {
                awaitCancellation()
            } finally {
                read.abort()
            }
        }
        try {
            val total = read.total.coerceAtLeast(0L)
            if (total > 0) checkRoom(total - read.start)
            onStart(Known(total, read.validator))
            var copied = read.start
            writing { file.append(copied) }.use { out ->
                val buffer = ByteArray(BUFFER_BYTES)
                while (true) {
                    coroutineContext.ensureActive()
                    val count = try {
                        read.stream.read(buffer)
                    } catch (e: IOException) {
                        // Cancelled, rather than broken.
                        coroutineContext.ensureActive()
                        throw e
                    }
                    if (count < 0) break
                    writing { out.write(buffer, 0, count) }
                    copied += count
                    onProgress(copied, total)
                }
            }
            coroutineContext.ensureActive()
            // A connection that broke can look like the end.
            if (total > 0 && copied < total) throw IOException("The connection was lost")
        } finally {
            read.close()
            watch.cancel()
        }
    }

    private inline fun <T> writing(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw CopyWriteException(e)
    }

    private companion object {
        const val BUFFER_BYTES = 256 * 1024
    }
}
