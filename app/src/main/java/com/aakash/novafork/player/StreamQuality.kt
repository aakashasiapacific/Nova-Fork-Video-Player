package com.aakash.novafork.player

import com.aakash.novafork.sources.RemoteFiles
import com.aakash.novafork.ui.model.StreamQualityUi
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * The versions a .m3u8 stream comes in (owner's pick 29), read from its main playlist, and the
 * libVLC options that keep to one of them. Without any, libVLC picks by the speed it measures.
 */
internal object StreamQuality {
    private const val MAX_PLAYLIST_BYTES = 512 * 1024
    private const val VARIANT = "#EXT-X-STREAM-INF:"

    /** NAME=value pairs; a quoted value can hold commas. */
    private val ATTRIBUTE = Regex("""([A-Z0-9\-]+)=("[^"]*"|[^,]*)""")

    fun isPlaylist(uri: String): Boolean =
        uri.startsWith("http", ignoreCase = true) && uri.substringBefore('#').contains(".m3u8", ignoreCase = true)

    /** The versions of the stream at [uri], best first; empty for one with a single version. */
    suspend fun load(client: OkHttpClient, uri: String): List<StreamQualityUi> = withContext(Dispatchers.IO) {
        val text = RemoteFiles.openUrl(client, uri, emptyList(), 0L, null).use { read ->
            val buffer = ByteArray(MAX_PLAYLIST_BYTES)
            var length = 0
            while (length < buffer.size) {
                val count = read.stream.read(buffer, length, buffer.size - length)
                if (count < 0) break
                length += count
            }
            String(buffer, 0, length, Charsets.UTF_8)
        }
        if (!text.trimStart('\uFEFF', ' ', '\r', '\n').startsWith("#EXTM3U")) throw IOException("Not a playlist")
        parse(text)
    }

    fun parse(playlist: String): List<StreamQualityUi> {
        val variants = playlist.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith(VARIANT) }
            .mapNotNull { line ->
                val attributes = ATTRIBUTE.findAll(line.removePrefix(VARIANT)).associate { it.groupValues[1] to it.groupValues[2].trim('"') }
                val bandwidth = attributes["BANDWIDTH"]?.toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
                bandwidth to attributes["RESOLUTION"]?.substringAfter('x', "")?.toIntOrNull()
            }
            // The same picture with another sound track is listed once for each of them.
            .distinct()
            .sortedByDescending { it.first }
            .toList()
        if (variants.size < 2) return emptyList()
        return variants.map { (bandwidth, height) ->
            val speed = if (bandwidth >= 1_000_000) {
                String.format(Locale.ROOT, "%.1f Mbps", bandwidth / 1_000_000.0)
            } else {
                "${bandwidth / 1000} kbps"
            }
            StreamQualityUi(if (height != null) "${height}p · $speed" else speed, bandwidth)
        }
    }

    /**
     * Keeps libVLC to the version of [bandwidth] bits a second: it takes the best one that fits a
     * fixed speed, given in KiB a second.
     */
    fun options(bandwidth: Long): List<String> =
        listOf(":adaptive-logic=fixedrate", ":adaptive-bw=${bandwidth / 8192 + 1}")
}
