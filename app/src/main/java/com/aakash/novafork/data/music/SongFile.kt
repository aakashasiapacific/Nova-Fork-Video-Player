package com.aakash.novafork.data.music

import android.content.Context
import android.net.Uri
import android.util.Log
import com.aakash.novafork.core.audio.ByteSource
import com.aakash.novafork.core.audio.EmbeddedLyrics
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** Reads what a music file on the device holds besides its sound. Blocking; call off the main thread. */
internal object SongFile {
    private const val TAG = "SongFile"

    /** The lyrics stored in the file's tags, as text; null when it has none or can't be read. */
    fun lyrics(context: Context, uri: String): String? = try {
        val parsed = Uri.parse(uri)
        if (parsed.scheme == "content") {
            context.contentResolver.openFileDescriptor(parsed, "r")?.use { file ->
                FileInputStream(file.fileDescriptor).use { EmbeddedLyrics.read(source(it.channel)) }
            }
        } else {
            FileInputStream(parsed.path ?: uri).use { EmbeddedLyrics.read(source(it.channel)) }
        }
    } catch (e: Exception) {
        // Gone, not allowed, or a provider that can't jump about in the file: no lyrics.
        Log.w(TAG, "Couldn't read a song's own lyrics", e)
        null
    }

    private fun source(channel: FileChannel) = ByteSource { position, length ->
        val left = (channel.size() - position).coerceIn(0L, length.toLong()).toInt()
        val buffer = ByteBuffer.allocate(left)
        while (buffer.hasRemaining()) {
            if (channel.read(buffer, position + buffer.position()) < 0) break
        }
        buffer.array().copyOf(buffer.position())
    }
}
