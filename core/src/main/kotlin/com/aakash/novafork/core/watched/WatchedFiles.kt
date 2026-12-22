package com.aakash.novafork.core.watched

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.util.Locale
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/** One film or one episode a watched list names. [season] and [episode] are set for an episode only. */
data class WatchedTitle(
    val isShow: Boolean,
    /** The film's or the show's title. */
    val title: String,
    val year: Int? = null,
    val tmdbId: Int? = null,
    val imdbId: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    /** An episode's number counted through all seasons, as anime files often have it; null when not known. */
    val absolute: Int? = null,
)

/** A file that is not a watched list this app can read; [message] says why, for people. */
class WatchedFileException(message: String) : Exception(message)

/**
 * Reads what other apps export as watched: Letterboxd's CSV files (watched.csv, diary.csv, …) and
 * Trakt's JSON (watched movies, watched shows, history), or the zip either comes in. Only entries
 * that say they were watched are taken: a watchlist, collection or rating list from Trakt gives none.
 */
object WatchedFiles {
    /** A zip may unpack to far more than it weighs; no real export comes near this. */
    private const val MAX_UNPACKED_BYTES = 64 * 1024 * 1024
    private const val MAX_DEPTH = 4
    private const val NOTHING_WATCHED = "No watched films or episodes were found in this file."
    private const val WATCHLIST = "This is a watchlist: it lists what you want to watch, not what you have."

    private val YEAR = Regex("\\d{4}")
    private val IMDB_ID = Regex("tt\\d{5,}")

    /** The entries of the file [name] holding [bytes], each once. Throws [WatchedFileException]. */
    fun read(name: String, bytes: ByteArray): List<WatchedTitle> {
        val titles = if (bytes.size > 3 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            readZip(bytes)
        } else {
            if (name.lowercase(Locale.ROOT).startsWith("watchlist")) throw WatchedFileException(WATCHLIST)
            readText(textOf(bytes))
        }
        if (titles.isEmpty()) throw WatchedFileException(NOTHING_WATCHED)
        return titles.distinct()
    }

    /** The exports are UTF-8; a spreadsheet that saved one again may have written UTF-16 or Windows' Latin letters. */
    private fun textOf(bytes: ByteArray): String {
        fun startsWith(first: Int, second: Int) = bytes.size > 1 && bytes[0] == first.toByte() && bytes[1] == second.toByte()
        if (startsWith(0xFF, 0xFE)) return bytes.toString(Charsets.UTF_16LE)
        if (startsWith(0xFE, 0xFF)) return bytes.toString(Charsets.UTF_16BE)
        return try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            bytes.toString(charset("windows-1252"))
        }
    }

    private fun readText(raw: String): List<WatchedTitle> {
        val text = raw.removePrefix("\uFEFF").trim()
        return if (text.startsWith("{") || text.startsWith("[")) readJson(text) else readCsv(text)
    }

    /** Letterboxd's zip has deleted entries, likes and lists beside the lists of what was watched. */
    private fun readZip(bytes: ByteArray): List<WatchedTitle> {
        val found = ArrayList<WatchedTitle>()
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                var left = MAX_UNPACKED_BYTES
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory || !isWatchedList(entry.name)) continue
                    val content = ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = zip.read(buffer)
                        if (read < 0) break
                        left -= read
                        if (left < 0) throw WatchedFileException("This file is too large.")
                        content.write(buffer, 0, read)
                    }
                    found += try {
                        readText(textOf(content.toByteArray()))
                    } catch (e: WatchedFileException) {
                        emptyList()
                    }
                }
            }
        } catch (e: ZipException) {
            throw WatchedFileException("This zip file is damaged.")
        } catch (e: IllegalArgumentException) {
            throw WatchedFileException("This zip file is damaged.")
        }
        return found
    }

    private fun isWatchedList(path: String): Boolean {
        val folders = path.lowercase(Locale.ROOT).split('/')
        if (folders.dropLast(1).any { it == "deleted" || it == "orphaned" || it == "lists" || it == "likes" }) return false
        val file = folders.last()
        return when {
            file.endsWith(".csv") -> file == "watched.csv" || file == "diary.csv"
            file.endsWith(".json") -> "watched" in file || "history" in file
            else -> false
        }
    }

    // Letterboxd

    private fun readCsv(text: String): List<WatchedTitle> {
        val firstLine = text.lineSequence().first()
        // Spreadsheets set to a language with decimal commas save with semicolons.
        val rows = csvRows(text, listOf(',', ';', '\t').maxBy { separator -> firstLine.count { it == separator } })
        val header = rows.firstOrNull()?.map { it.trim().lowercase(Locale.ROOT) }.orEmpty()
        fun column(vararg names: String) = names.firstNotNullOfOrNull { name -> header.indexOf(name).takeIf { it >= 0 } }
        val title = column("name", "title")
        val year = column("year")
        if (title == null || year == null) {
            throw WatchedFileException("This file is not a Letterboxd CSV or a Trakt JSON export.")
        }
        val tmdb = column("tmdbid", "tmdb id", "tmdb_id")
        val imdb = column("imdbid", "imdb id", "imdb_id")
        return rows.drop(1).mapNotNull { row ->
            val name = row.getOrNull(title)?.trim().orEmpty()
            if (name.isEmpty()) return@mapNotNull null
            WatchedTitle(
                isShow = false,
                title = name,
                year = yearOf(row.getOrNull(year)),
                tmdbId = tmdb?.let(row::getOrNull)?.trim()?.toIntOrNull()?.takeIf { it > 0 },
                imdbId = imdbOf(imdb?.let(row::getOrNull)),
            )
        }
    }

    /**
     * RFC 4180: quoted fields may hold commas, doubled quotes and line breaks (Letterboxd's reviews
     * do). A quote inside a field that doesn't start with one is part of its text.
     */
    internal fun csvRows(text: String, separator: Char = ','): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        fun endField() {
            row.add(field.toString())
            field.setLength(0)
        }
        fun endRow() {
            endField()
            if (row.size > 1 || row[0].isNotBlank()) rows.add(row)
            row = ArrayList()
        }
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> {
                    field.append('"')
                    i++
                }
                quoted && c == '"' -> quoted = false
                quoted -> field.append(c)
                c == '"' && field.isBlank() -> {
                    field.setLength(0)
                    quoted = true
                }
                c == separator -> endField()
                c == '\n' || c == '\r' -> endRow()
                else -> field.append(c)
            }
            i++
        }
        endRow()
        return rows
    }

    // Trakt

    private fun readJson(text: String): List<WatchedTitle> {
        val root = try {
            Json.parseToJsonElement(text)
        } catch (e: IllegalArgumentException) {
            throw WatchedFileException("This file is damaged or not a Trakt export.")
        }
        return ArrayList<WatchedTitle>().also { collect(root, it, 0) }
    }

    /** A list of entries, or an object holding such lists ({"movies": [...], "shows": [...]}). */
    private fun collect(element: JsonElement, into: MutableList<WatchedTitle>, depth: Int) {
        when (element) {
            is JsonArray -> for (item in element) collect(item, into, depth)
            is JsonObject -> {
                val movie = element["movie"] as? JsonObject
                val show = element["show"] as? JsonObject
                when {
                    movie != null -> if (element.saysWatched()) titleOf(movie, isShow = false)?.let(into::add)
                    show != null -> collectShow(element, show, into)
                    depth < MAX_DEPTH -> for (value in element.values) if (value !is JsonPrimitive) collect(value, into, depth + 1)
                }
            }
            is JsonPrimitive -> Unit
        }
    }

    private fun collectShow(entry: JsonObject, show: JsonObject, into: MutableList<WatchedTitle>) {
        val title = titleOf(show, isShow = true) ?: return
        val episode = entry["episode"] as? JsonObject
        if (episode != null) {
            if (entry.saysWatched()) into += title.copy(season = episode.int("season"), episode = episode.int("number"), absolute = episode.absolute(episode.int("season")))
            return
        }
        val showWatched = entry.saysWatched()
        var any = false
        for (season in entry["seasons"] as? JsonArray ?: JsonArray(emptyList())) {
            val seasonObject = season as? JsonObject ?: continue
            for (item in seasonObject["episodes"] as? JsonArray ?: continue) {
                val watched = item as? JsonObject ?: continue
                // Inside a watched show an episode is only listed when it was played, unless it counts none.
                val plays = watched.int("plays")
                if (!(watched.saysWatched() || (showWatched && plays == null))) continue
                into += title.copy(season = seasonObject.int("number"), episode = watched.int("number"), absolute = watched.absolute(seasonObject.int("number")))
                any = true
            }
        }
        // Which episodes isn't said: listed as not found rather than guessed.
        if (!any && showWatched) into += title
    }

    /** Trakt's "number_abs" where it has one. The first season counts the same either way. */
    private fun JsonObject.absolute(season: Int?): Int? =
        int("number_abs")?.takeIf { it > 0 } ?: int("number").takeIf { season == null || season == 1 }

    private fun JsonObject.saysWatched(): Boolean =
        (int("plays") ?: 0) > 0 || text("last_watched_at") != null || text("watched_at") != null

    private fun titleOf(item: JsonObject, isShow: Boolean): WatchedTitle? {
        val title = item.text("title") ?: return null
        val ids = item["ids"] as? JsonObject
        return WatchedTitle(
            isShow = isShow,
            title = title,
            year = yearOf(item.text("year")),
            tmdbId = ids?.int("tmdb")?.takeIf { it > 0 },
            imdbId = imdbOf(ids?.text("imdb")),
        )
    }

    private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.int(key: String): Int? = text(key)?.toIntOrNull()

    private fun yearOf(text: String?): Int? = text?.trim()?.takeIf { YEAR.matches(it) }?.toInt()

    private fun imdbOf(text: String?): String? = text?.trim()?.takeIf { IMDB_ID.matches(it) }
}
