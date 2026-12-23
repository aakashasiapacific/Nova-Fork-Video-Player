package com.aakash.novafork.data

import java.io.ByteArrayOutputStream
import java.io.IOException
import okhttp3.CacheControl
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** One channel of an IPTV list: its name, stream address, logo and group, as #EXTINF gives them. */
data class IptvChannel(val name: String, val url: String, val logo: String?, val group: String?)

/** Reads an extended M3U channel list (IPTV): "#EXTINF:-1 tvg-logo=… group-title=…,Name" then the address. */
object IptvPlaylist {
    private const val MAX_BYTES = 8 * 1024 * 1024
    private val SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")
    private val ATTRIBUTE = Regex("""([a-zA-Z-]+)="([^"]*)"""")

    /** A link that names a channel list rather than one stream (HLS .m3u8 plays as a stream). */
    fun isChannelList(url: String): Boolean =
        url.substringBefore('?').substringBefore('#').lowercase().endsWith(".m3u")

    fun parse(text: String): List<IptvChannel> {
        val out = ArrayList<IptvChannel>()
        var pending: Triple<String, String?, String?>? = null
        for (raw in text.lineSequence()) {
            // Windows tools put a byte order mark before the first line.
            val line = raw.removePrefix("\uFEFF").trim()
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val attributes = ATTRIBUTE.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    val name = nameOf(line).ifEmpty { attributes["tvg-name"].orEmpty() }
                    pending = Triple(name, attributes["tvg-logo"]?.takeIf { it.isNotBlank() }, attributes["group-title"]?.takeIf { it.isNotBlank() })
                }
                line.startsWith("#") -> Unit
                else -> {
                    val info = pending
                    val name = info?.first?.takeIf { it.isNotBlank() } ?: line.substringAfterLast('/').substringBefore('?')
                    out += IptvChannel(name, line, info?.second, info?.third)
                    pending = null
                }
            }
        }
        return out
    }

    /**
     * What follows the first comma outside quotes: a name may hold commas, and so may an attribute.
     * A comma with more attributes behind it comes before the name ("-1,tvg-id="1",One").
     */
    private fun nameOf(line: String): String {
        var quoted = false
        for ((i, c) in line.withIndex()) {
            if (c == '"') quoted = !quoted
            if (c != ',' || quoted) continue
            val rest = line.substring(i + 1).trim()
            if (ATTRIBUTE.matchesAt(rest, 0) && ',' in rest) continue
            return rest
        }
        return line.substringAfterLast(',', "").trim()
    }

    /** Downloads and reads the list at [url]. Blocking; call off the main thread. */
    fun load(http: OkHttpClient, url: String): List<IptvChannel> {
        val address = url.trim().toHttpUrlOrNull() ?: throw IOException("Not a web address")
        val request = Request.Builder().url(address).cacheControl(CacheControl.Builder().noCache().noStore().build())
        // "http://bob:secret@host/tv.m3u": the login isn't sent by itself.
        if (address.username.isNotEmpty()) {
            request.header("Authorization", Credentials.basic(address.username, address.password, Charsets.UTF_8))
        }
        return http.newCall(request.build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("The server answered ${response.code}")
            val input = response.body?.byteStream() ?: return@use emptyList()
            val buffer = ByteArrayOutputStream()
            val chunk = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(chunk)
                if (read < 0) break
                buffer.write(chunk, 0, read)
                if (buffer.size() > MAX_BYTES) break
            }
            val list = response.request.url
            parse(String(buffer.toByteArray(), Charsets.UTF_8)).map { channel ->
                // "stream/1.ts" stands beside the list.
                if (SCHEME.containsMatchIn(channel.url)) channel else channel.copy(url = list.resolve(channel.url)?.toString() ?: channel.url)
            }
        }
    }
}
