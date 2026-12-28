package com.aakash.novafork.ui

import com.aakash.novafork.ui.model.Artwork
import com.aakash.novafork.ui.model.HeroTarget
import com.aakash.novafork.ui.model.HeroUi
import com.aakash.novafork.ui.model.HomeUi
import com.aakash.novafork.ui.model.LibraryCounts
import com.aakash.novafork.ui.model.LibraryItemUi
import com.aakash.novafork.ui.model.MediaKind
import com.aakash.novafork.ui.model.ShowCardUi
import com.aakash.novafork.ui.model.VideoCardUi
import java.io.File
import java.util.concurrent.FutureTask
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * The last Home page, kept on disk so the next start draws it at once and the real library
 * replaces it a moment later (the way VLC opens on what it already knows). Only what Home
 * shows is kept: the banner and the rows. Anything unreadable gives null and the app starts
 * the usual way.
 */
object HomeSnapshot {
    private const val VERSION = 1

    /** The Watchlist row's first screens; the rest joins it as the library is read. */
    private const val WATCHLIST_KEPT = 12
    private val json = Json { ignoreUnknownKeys = true }

    fun file(dir: File): File = File(dir, "home_snapshot.json")

    fun encode(home: HomeUi): String = buildJsonObject {
        put("v", VERSION)
        put("hero", buildJsonArray { home.hero.forEach { add(hero(it)) } })
        put("continueWatching", cards(home.continueWatching))
        put("upNext", cards(home.upNext))
        // Kept too, or the row would push the ones under it down a moment after every start.
        put("watchlist", buildJsonArray { home.watchlist.take(WATCHLIST_KEPT).forEach { add(item(it)) } })
        put("favorites", home.libraryCounts.favorites)
        put("all", home.libraryCounts.all)
    }.toString()

    fun decode(text: String): HomeUi? = try {
        val o = json.parseToJsonElement(text).jsonObject
        if (o["v"]?.int() != VERSION) {
            null
        } else {
            val heroes = o.list("hero").mapNotNull { hero(it) }
            val cw = o.list("continueWatching").mapNotNull { card(it) }
            val next = o.list("upNext").mapNotNull { card(it) }
            val saved = o.list("watchlist").mapNotNull { item(it) }
            val all = o["all"]?.int() ?: 0
            if (heroes.isEmpty() && cw.isEmpty() && all == 0) {
                null
            } else {
                HomeUi(
                    hero = heroes,
                    continueWatching = cw,
                    upNext = next,
                    watchlist = saved,
                    isEmpty = false,
                    libraryCounts = LibraryCounts(favorites = o["favorites"]?.int() ?: 0, all = all),
                )
            }
        }
    } catch (e: Exception) {
        null
    }

    /** The snapshot being read ahead of the first screen, and the file it was read from. */
    private class Ahead(val file: File, val changedAt: Long, val home: FutureTask<HomeUi?>)

    private val ahead = AtomicReference<Ahead?>(null)

    /** Starts reading the snapshot in the background as the app starts, so the first screen finds it ready. */
    fun readAhead(dir: File) {
        val file = file(dir)
        val task = Ahead(file, file.lastModified(), FutureTask { load(file) })
        ahead.set(task)
        thread(name = "home-snapshot") { task.home.run() }
    }

    /** The snapshot being read ahead, once it is read; null when there is none or it has been used. */
    fun peek(): HomeUi? = ahead.get()?.home?.get()

    fun read(dir: File): HomeUi? {
        val file = file(dir)
        // Used once, and only while the file is still the one it was read from.
        val early = ahead.getAndSet(null)?.takeIf { it.file == file && it.changedAt == file.lastModified() }
        return if (early != null) early.home.get() else load(file)
    }

    private fun load(file: File): HomeUi? = try {
        file.takeIf { it.isFile }?.readText()?.let(::decode)
    } catch (e: Exception) {
        null
    }

    /** Keeps [home] for the next start; an empty one takes the old one away instead. */
    fun write(dir: File, home: HomeUi) {
        try {
            val target = file(dir)
            if (home.isEmpty) {
                target.delete()
                return
            }
            val temp = File(dir, "home_snapshot.tmp")
            temp.writeText(encode(home))
            if (!temp.renameTo(target)) {
                target.writeText(temp.readText())
                temp.delete()
            }
        } catch (e: Exception) {
            // The next start just opens the usual way.
        }
    }

    // Encoding

    private fun cards(list: List<VideoCardUi>): JsonArray = buildJsonArray { list.forEach { add(card(it)) } }

    private fun art(a: Artwork): JsonObject = buildJsonObject {
        put("poster", a.posterUrl)
        put("backdrop", a.backdropUrl)
        put("still", a.stillUrl)
        put("frame", a.frameSource)
        put("tall", a.tallUrl)
        put("logo", a.logoUrl)
        put("aspect", a.frameAspect)
        put("seed", a.seed)
        put("frameAt", a.frameAtMs)
    }

    private fun card(c: VideoCardUi): JsonObject = buildJsonObject {
        put("id", c.id)
        put("title", c.title)
        put("subtitle", c.subtitle)
        put("art", art(c.artwork))
        put("kind", c.kind.name)
        put("year", c.year)
        put("rating", c.rating)
        put("duration", c.durationMs)
        put("progress", c.progress)
        put("watched", c.watched)
        put("showTitle", c.showTitle)
        put("season", c.season)
        put("episode", c.episode)
        put("source", c.sourceLabel)
        put("sourceId", c.sourceId)
        put("newEpisode", c.newEpisode)
        put("uhd", c.uhd)
    }

    /** A saved movie or video is its card, a show its own few fields. */
    private fun item(i: LibraryItemUi): JsonObject = when (i) {
        is LibraryItemUi.Video -> card(i.card)
        is LibraryItemUi.Show -> buildJsonObject {
            put("showKey", i.card.key)
            put("title", i.card.title)
            put("art", art(i.card.artwork))
            put("year", i.card.year)
            put("rating", i.card.rating)
            put("seasons", i.card.seasonCount)
            put("episodes", i.card.episodeCount)
            put("unwatched", i.card.unwatchedCount)
        }
    }

    private fun hero(h: HeroUi): JsonObject = buildJsonObject {
        when (val t = h.target) {
            is HeroTarget.Video -> {
                put("targetType", "video")
                put("targetId", t.id)
            }
            is HeroTarget.Show -> {
                put("targetType", "show")
                put("targetKey", t.key)
            }
        }
        put("title", h.title)
        put("overview", h.overview)
        put("art", art(h.artwork))
        put("meta", h.metaLine)
        put("rating", h.rating)
        put("genres", buildJsonArray { h.genres.forEach { add(JsonPrimitive(it)) } })
        put("progress", h.progress)
        put("playVideoId", h.playVideoId)
        put("playLabel", h.playLabel)
        put("onWatchlist", h.onWatchlist)
        put("favorite", h.favorite)
    }

    // Decoding

    private fun JsonElement.int(): Int? = (this as? JsonPrimitive)?.intOrNull
    private fun JsonObject.list(key: String): List<JsonObject> =
        (this[key] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.intv(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.float(key: String): Float? = (this[key] as? JsonPrimitive)?.floatOrNull
    private fun JsonObject.bool(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull ?: false

    private fun art(o: JsonObject?): Artwork = if (o == null) {
        Artwork()
    } else {
        Artwork(
            posterUrl = o.str("poster"),
            backdropUrl = o.str("backdrop"),
            stillUrl = o.str("still"),
            frameSource = o.str("frame"),
            tallUrl = o.str("tall"),
            logoUrl = o.str("logo"),
            frameAspect = o.float("aspect"),
            seed = o.str("seed") ?: "",
            frameAtMs = o.long("frameAt"),
        )
    }

    private fun card(o: JsonObject): VideoCardUi? {
        val id = o.long("id") ?: return null
        val title = o.str("title") ?: return null
        return VideoCardUi(
            id = id,
            title = title,
            subtitle = o.str("subtitle"),
            artwork = art(o["art"] as? JsonObject),
            kind = o.str("kind")?.let { name -> MediaKind.values().firstOrNull { it.name == name } } ?: MediaKind.VIDEO,
            year = o.intv("year"),
            rating = o.float("rating"),
            durationMs = o.long("duration"),
            progress = o.float("progress"),
            watched = o.bool("watched"),
            showTitle = o.str("showTitle"),
            season = o.intv("season"),
            episode = o.intv("episode"),
            sourceLabel = o.str("source"),
            sourceId = o.long("sourceId"),
            newEpisode = o.bool("newEpisode"),
            uhd = o.bool("uhd"),
        )
    }

    private fun item(o: JsonObject): LibraryItemUi? {
        val key = o.str("showKey") ?: return card(o)?.let { LibraryItemUi.Video(it) }
        return LibraryItemUi.Show(
            ShowCardUi(
                key = key,
                title = o.str("title") ?: return null,
                artwork = art(o["art"] as? JsonObject),
                year = o.intv("year"),
                rating = o.float("rating"),
                seasonCount = o.intv("seasons") ?: 0,
                episodeCount = o.intv("episodes") ?: 0,
                unwatchedCount = o.intv("unwatched") ?: 0,
            ),
        )
    }

    private fun hero(o: JsonObject): HeroUi? {
        val target = when (o.str("targetType")) {
            "video" -> o.long("targetId")?.let { HeroTarget.Video(it) }
            "show" -> o.str("targetKey")?.let { HeroTarget.Show(it) }
            else -> null
        } ?: return null
        return HeroUi(
            target = target,
            title = o.str("title") ?: return null,
            overview = o.str("overview"),
            artwork = art(o["art"] as? JsonObject),
            metaLine = o.str("meta"),
            rating = o.float("rating"),
            genres = (o["genres"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList(),
            progress = o.float("progress"),
            playVideoId = o.long("playVideoId"),
            playLabel = o.str("playLabel") ?: "Play",
            previewUri = null,
            onWatchlist = o.bool("onWatchlist"),
            favorite = o.bool("favorite"),
        )
    }
}
