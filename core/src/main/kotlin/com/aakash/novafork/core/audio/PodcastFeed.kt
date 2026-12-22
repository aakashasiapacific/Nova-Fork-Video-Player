package com.aakash.novafork.core.audio

import com.aakash.novafork.core.webdav.XmlScanner
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/** One episode of a feed. [id] is the feed's own (its guid), else the audio's address. */
data class FeedEpisode(
    val id: String,
    val title: String,
    val audioUrl: String,
    val publishedAt: Long?,
    val durationMs: Long?,
    val imageUrl: String?,
    val summary: String?,
)

/** A podcast as its feed describes it, episodes newest first. */
data class PodcastFeed(val title: String, val author: String?, val imageUrl: String?, val episodes: List<FeedEpisode>)

/** Reads a podcast's RSS feed; null when [xml] isn't one with episodes to hear. */
object PodcastFeedParser {
    fun parse(xml: String): PodcastFeed? {
        val handler = FeedHandler()
        XmlScanner.scan(xml, handler)
        val title = handler.title?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return PodcastFeed(
            title = title,
            author = handler.author?.trim()?.takeIf { it.isNotEmpty() },
            imageUrl = handler.image,
            episodes = handler.episodes.distinctBy { it.id }.sortedByDescending { it.publishedAt ?: 0L },
        ).takeIf { it.episodes.isNotEmpty() }
    }

    /** "1:02:03", "62:03" or plain seconds, as iTunes' duration tag is written. */
    internal fun duration(value: String): Long? {
        val parts = value.trim().split(':').map { it.trim().toDoubleOrNull()?.toLong() ?: return null }
        if (parts.size > 3) return null
        return parts.fold(0L) { total, part -> total * 60 + part }.takeIf { it > 0 }?.times(1_000)
    }

    internal fun date(value: String): Long? {
        // "Tue, 05 Mar 2024 10:00:00 GMT"; some feeds spell a zone Java doesn't know, read as GMT.
        val text = value.trim()
        return parseDate(text) ?: parseDate(text.substringBeforeLast(' ') + " GMT")
    }

    private fun parseDate(text: String): Long? = try {
        ZonedDateTime.parse(text, DateTimeFormatter.RFC_1123_DATE_TIME.withLocale(Locale.US)).toInstant().toEpochMilli()
    } catch (e: DateTimeParseException) {
        null
    }

    private class FeedHandler : XmlScanner.Handler {
        var title: String? = null
        var author: String? = null
        var image: String? = null
        val episodes = ArrayList<FeedEpisode>()

        private val path = ArrayList<String>()
        private val text = StringBuilder()
        private var item: HashMap<String, String>? = null

        override fun start(name: String, attributes: List<Pair<String, String>>) {
            val tag = name.lowercase()
            path += tag
            text.setLength(0)
            fun attribute(key: String) = attributes.firstOrNull { it.first.equals(key, ignoreCase = true) }?.second?.trim()?.takeIf { it.isNotEmpty() }
            val current = item
            when (tag) {
                "item" -> item = HashMap()
                "enclosure" -> if (current != null) {
                    val url = attribute("url")
                    val type = attribute("type").orEmpty()
                    // Video episodes play their sound; a picture or a PDF isn't an episode.
                    if (url != null && "audio" !in current && !type.startsWith("image") && !type.startsWith("application/pdf")) current["audio"] = url
                }
                "itunes:image" -> attribute("href")?.let { if (current != null) current["image"] = it else image = it }
            }
        }

        override fun text(value: String) {
            text.append(value)
        }

        override fun end(name: String) {
            val tag = name.lowercase()
            val value = text.toString().trim()
            text.setLength(0)
            val current = item
            val parent = path.getOrNull(path.size - 2)
            if (path.lastOrNull() == tag) path.removeAt(path.lastIndex)
            if (tag == "item") {
                item = null
                val audio = current?.get("audio") ?: return
                episodes += FeedEpisode(
                    id = current["guid"] ?: audio,
                    title = current["title"] ?: "Episode",
                    audioUrl = audio,
                    publishedAt = current["pubdate"]?.let(::date),
                    durationMs = current["itunes:duration"]?.let(::duration),
                    imageUrl = current["image"],
                    summary = (current["itunes:summary"] ?: current["description"])?.let(::plain),
                )
                return
            }
            if (value.isEmpty()) return
            if (current != null) {
                if (parent == "item") current.putIfAbsent(tag, value)
            } else {
                when {
                    tag == "title" && parent == "channel" -> title = value
                    tag == "itunes:author" && parent == "channel" -> author = value
                    tag == "url" && parent == "image" && image == null -> image = value
                }
            }
        }

        override fun finish() = Unit

        /** A description without its HTML. */
        private fun plain(html: String): String? {
            val out = StringBuilder()
            var inTag = false
            for (c in html) {
                when {
                    c == '<' -> inTag = true
                    c == '>' && inTag -> {
                        inTag = false
                        out.append(' ')
                    }
                    !inTag -> out.append(c)
                }
            }
            return XmlScanner.decodeEntities(out.toString()).replace("&nbsp;", " ").replace('\u00A0', ' ').split(' ', '\n', '\t', '\r').filter { it.isNotEmpty() }.joinToString(" ").takeIf { it.isNotEmpty() }
        }
    }
}

/** The stream address inside a small .pls or .m3u playlist, as radio stations hand them out. */
object StationPlaylist {
    fun isPlaylist(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return path.endsWith(".pls") || path.endsWith(".m3u")
    }

    fun firstStream(text: String): String? = text.removePrefix("\uFEFF").lineSequence()
        .map { it.trim() }
        .map { line -> if (line.startsWith("File", ignoreCase = true) && '=' in line) line.substringAfter('=').trim() else line }
        .firstOrNull { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
}
