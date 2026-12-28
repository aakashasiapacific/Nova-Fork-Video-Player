package com.aakash.novafork.data

import android.util.Log
import com.aakash.novafork.CrashReporter
import com.aakash.novafork.core.library.LibraryKeys
import com.aakash.novafork.core.parse.ParsedKind
import com.aakash.novafork.core.parse.ParsedName
import com.aakash.novafork.core.tmdb.TmdbClient
import com.aakash.novafork.core.tmdb.TmdbDisabledException
import com.aakash.novafork.core.tmdb.TmdbEpisode
import com.aakash.novafork.core.tmdb.TmdbException
import com.aakash.novafork.core.tmdb.TmdbMovieDetails
import com.aakash.novafork.core.tmdb.TmdbSeasonDetails
import com.aakash.novafork.core.tmdb.TmdbSeasonSummary
import com.aakash.novafork.core.tmdb.TmdbTvDetails
import com.aakash.novafork.data.db.MatchCacheEntity
import com.aakash.novafork.data.db.MatchState
import com.aakash.novafork.data.db.MetadataEntity
import com.aakash.novafork.data.db.NovaDatabase
import com.aakash.novafork.data.db.SQL_CHUNK
import com.aakash.novafork.data.db.VideoEntity
import com.aakash.novafork.data.db.VideoKind
import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "MetadataEnricher"

/** Failed lookups and cached misses are retried after a week. */
private const val MATCH_RETRY_AFTER_MS = 7L * 24 * 60 * 60 * 1000

private const val CONCURRENCY = 3

/** This many titles met with a server error in one pass: TMDB itself is down. */
private const val OUTAGE_ERRORS = 3
private const val KEY_REJECTED = "TMDB rejected the API key"
private const val UNREACHABLE = "Couldn't reach TMDB"
private val PASS_ERRORS = setOf(KEY_REJECTED, UNREACHABLE)

/**
 * Matches movies and episodes against TMDB in the background: PENDING ones, and UNMATCHED ones
 * last tried a week ago (never MANUAL, nor the MATCHED ones a media server described: the scan
 * stores those with [withServerMetadata]). Each distinct title is looked up once per pass and the
 * answer is kept in the match cache. A pass also re-fetches metadata that videos point at but the
 * database lacks, which is how manual matches get their data back after [LibraryRepository.clearMetadata].
 *
 * Offline (no validated network) a pass changes nothing and shows no error: the next refresh, or
 * the network coming back, starts it again. [TmdbClient] retries transient failures and keeps to
 * TMDB's rate limit.
 */
internal class MetadataEnricher(
    private val database: NovaDatabase,
    private val tmdb: TmdbClient,
    private val scanState: MutableStateFlow<ScanState>,
    scope: CoroutineScope,
    private val connectivity: Connectivity,
) {
    private val videoDao = database.videoDao()
    private val metadataDao = database.metadataDao()
    private val matchCacheDao = database.matchCacheDao()
    private val noteDao = database.titleNoteDao()

    private val savedItems = SavedItems(database)

    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val generation = AtomicInteger()

    /** A pass was skipped or stopped for lack of network; the next validated network runs it again. */
    private val waitingForNetwork = AtomicBoolean(false)

    init {
        connectivity.whenValidated {
            if (waitingForNetwork.compareAndSet(true, false)) request()
        }
        scope.launch(Dispatchers.IO) {
            while (true) {
                requests.receive()
                try {
                    runPass()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Metadata pass failed", e)
                    CrashReporter.log("Metadata pass failed", e)
                } finally {
                    scanState.update { it.copy(enriching = false) }
                }
            }
        }
    }

    /** Asks for a pass. Requests made while one runs coalesce into a single pass after it. */
    fun request() {
        requests.trySend(Unit)
    }

    /** Stops the running pass before its next write: what it fetched is outdated (e.g. language changed). */
    fun invalidate() {
        generation.incrementAndGet()
    }

    /** Leaves the videos as they are until the network is back (or the next refresh). */
    private fun waitForNetwork() {
        waitingForNetwork.set(true)
        // The network may have come back before the flag was set; its callback found nothing to do.
        if (connectivity.isOnline && waitingForNetwork.compareAndSet(true, false)) request()
    }

    private suspend fun runPass() {
        if (!tmdb.isEnabled) return
        val pass = Pass(generation.get())
        val orphanKeys = videoDao.orphanMetadataKeys()
        // Rows from before a schema version that added details get those once.
        val detailKeys = metadataDao.keysWithoutDetails() - orphanKeys.toSet()
        val candidates = videoDao.needingMatch(retryBefore = pass.now - MATCH_RETRY_AFTER_MS)
        if (orphanKeys.isEmpty() && detailKeys.isEmpty() && candidates.isEmpty()) return
        if (!connectivity.isOnline) {
            waitForNetwork()
            return
        }

        val groups = candidates.groupBy { it.matchQueryKey() }
        scanState.update {
            it.copy(enriching = true, enrichDone = 0, enrichTotal = orphanKeys.size + detailKeys.size + candidates.size)
        }
        try {
            coroutineScope {
                val permits = Semaphore(CONCURRENCY)
                // Newest first, ahead of the touch-ups: what Home and Recently Added show gets its
                // poster and title before the older shelves (the semaphore hands out turns in order).
                for ((query, group) in groups.entries.sortedByDescending { entry -> entry.value.maxOf { it.dateAdded } }) {
                    launch {
                        permits.withPermit { isolated("Matching $query") { pass.match(query, group) } }
                        advance(group.size)
                    }
                }
                for (key in orphanKeys) {
                    launch {
                        permits.withPermit { isolated("Restoring $key") { pass.restore(key) } }
                        advance(1)
                    }
                }
                for (key in detailKeys) {
                    launch {
                        permits.withPermit { isolated("Refreshing $key") { pass.refreshDetails(key) } }
                        advance(1)
                    }
                }
            }
            if (pass.nothingAnswered) throw StopPass(UNREACHABLE)
            // A pass that went through clears the TMDB error an earlier one left.
            scanState.update { if (it.lastError in PASS_ERRORS) it.copy(lastError = null) else it }
        } catch (e: StopPass) {
            val message = e.message
            if (message != null) scanState.update { it.copy(lastError = message) }
        }
    }

    private fun advance(count: Int) {
        scanState.update { it.copy(enrichDone = it.enrichDone + count) }
    }

    /**
     * One title's lookup or write (e.g. a database error) failing must not end the whole pass;
     * those videos are simply tried again on a later pass. [StopPass] still ends it.
     */
    private suspend fun isolated(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: StopPass) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "$what failed", e)
            CrashReporter.log("$what failed", e)
        }
    }

    /** Ends the whole pass; [message] (if any) is shown as [ScanState.lastError]. Videos stay as they are. */
    private class StopPass(message: String?) : Exception(message)

    private class SeasonLookup(val details: TmdbSeasonDetails?)

    /** State of one pass: its start time and the seasons fetched so far. */
    private inner class Pass(private val passGeneration: Int) {
        val now: Long = System.currentTimeMillis()
        private val answered = AtomicInteger()
        private val serverErrors = AtomicInteger()

        /** TMDB had only server errors to give. */
        val nothingAnswered: Boolean get() = answered.get() == 0 && serverErrors.get() > 0
        private val seasons = ConcurrentHashMap<Pair<Int, Int>, SeasonLookup>()

        /** Matches every video of one title (same [LibraryKeys.matchQueryKey]). */
        suspend fun match(query: String, group: List<VideoEntity>) {
            ensureCurrent()
            tmdbStep(onNotFound = { recordMiss(query, group) }) {
                val cached = matchCacheDao.get(query)
                val cachedKey = cached?.metadataKey
                when {
                    cachedKey != null && cachedKey.startsWith(keyPrefix(group)) ->
                        try {
                            applyCachedMatch(cachedKey, group)
                        } catch (e: TmdbException) {
                            if (e.code != 404) throw e
                            // TMDB removed it, or merged it with another: the name may find that one.
                            lookUp(query, group)
                        }
                    cached != null && cachedKey == null && cached.checkedAt >= now - MATCH_RETRY_AFTER_MS ->
                        markUnmatched(group, cached.checkedAt)
                    else -> lookUp(query, group)
                }
            }
        }

        /** Fetches a stored movie's or show's details again: what an upgrade added, or the language a backup brought. */
        suspend fun refreshDetails(key: String) {
            ensureCurrent()
            val tmdbId = LibraryKeys.tmdbId(key) ?: return
            tmdbStep(onNotFound = { metadataDao.markDetailsChecked(key, now) }) {
                val language = noteDao.language(key)
                val isMovie = key.startsWith("movie:")
                val row = if (isMovie) tmdb.movie(tmdbId).toMetadata(now) else tmdb.tv(tmdbId).toMetadata(now)
                ensureCurrent()
                // A show with a language of its own came from a backup: its episodes are named in it too.
                // They go first, so a pass that breaks off here starts this show again.
                if (!isMovie && language != null) refreshEpisodes(key, tmdbId)
                storeIn(language, row)
            }
        }

        /**
         * Stores [row], fetched while its title's own language was [language]. When another was picked
         * meanwhile, what came with it stays, and a new pass fetches the title if nothing did.
         */
        private suspend fun storeIn(language: String?, row: MetadataEntity): Boolean {
            val stored = database.withTransaction {
                (noteDao.language(row.key) == language).also { if (it) metadataDao.upsert(row) }
            }
            if (!stored) request()
            return stored
        }

        /** Re-fetches a movie or show some videos point at (manual matches included). */
        suspend fun restore(key: String) {
            ensureCurrent()
            val tmdbId = LibraryKeys.tmdbId(key) ?: return
            tmdbStep(onNotFound = { Log.i(TAG, "$key no longer exists on TMDB") }) {
                val language = noteDao.language(key)
                if (key.startsWith("movie:")) {
                    val movie = tmdb.movie(tmdbId)
                    ensureCurrent()
                    storeIn(language, movie.toMetadata(now))
                } else {
                    val show = tmdb.tv(tmdbId)
                    ensureCurrent()
                    if (!storeIn(language, show.toMetadata(now))) return@tmdbStep
                    refreshEpisodes(key, tmdbId)
                }
            }
        }

        private suspend fun refreshEpisodes(key: String, tvId: Int) {
            for (video in videoDao.byMetadataKey(key)) {
                val season = video.season ?: continue
                val number = video.episode ?: continue
                val episode = episode(tvId, season, number) ?: continue
                ensureCurrent()
                videoDao.setEpisodeDetails(
                    id = video.id,
                    episodeTitle = episode.name.nonBlank(),
                    episodeOverview = episode.overview.nonBlank(),
                    episodeStillPath = episode.stillPath.nonBlank(),
                    episodeAirDate = episode.airDate.nonBlank(),
                )
            }
        }

        private suspend fun lookUp(query: String, group: List<VideoEntity>) {
            val parsed = group.first().toParsedName()
            if (parsed.kind == ParsedKind.EPISODE) {
                val show = tmdb.findShow(parsed)
                ensureCurrent()
                if (show != null) metadataDao.upsert(show.toMetadata(now))
                val key = show?.let { LibraryKeys.tvKey(it.id) }
                matchCacheDao.put(MatchCacheEntity(query = query, metadataKey = key, checkedAt = now))
                if (show != null) applyShow(show.id, show.seasons, group) else markUnmatched(group, now)
            } else {
                val movie = tmdb.findMovie(parsed)
                ensureCurrent()
                if (movie != null) metadataDao.upsert(movie.toMetadata(now))
                val key = movie?.let { LibraryKeys.movieKey(it.id) }
                matchCacheDao.put(MatchCacheEntity(query = query, metadataKey = key, checkedAt = now))
                if (key != null) markMovie(group, key) else markUnmatched(group, now)
            }
        }

        private suspend fun applyCachedMatch(key: String, group: List<VideoEntity>) {
            val tmdbId = LibraryKeys.tmdbId(key) ?: return
            if (group.first().kind == VideoKind.EPISODE) {
                // Absolute episode numbers need the season list to be placed.
                val needsShow = metadataDao.get(key) == null || group.any { it.season == null && it.episode != null }
                val seasonList = if (needsShow) {
                    val show = tmdb.tv(tmdbId)
                    ensureCurrent()
                    metadataDao.upsert(show.toMetadata(now))
                    show.seasons
                } else {
                    emptyList()
                }
                applyShow(tmdbId, seasonList, group)
            } else {
                if (metadataDao.get(key) == null) {
                    val movie = tmdb.movie(tmdbId)
                    ensureCurrent()
                    metadataDao.upsert(movie.toMetadata(now))
                }
                markMovie(group, key)
            }
        }

        /**
         * Looks the group's episodes up first and writes them in one go: every write on its own
         * would have the library built again for each episode. A lookup that fails ends the group,
         * keeping what was found before it.
         */
        private suspend fun applyShow(tvId: Int, seasonList: List<TmdbSeasonSummary>, group: List<VideoEntity>) {
            val placed = ArrayList<PlacedEpisode>(group.size)
            var failure: IOException? = null
            for (video in group) {
                val (season, number) = resolveEpisodeNumbers(video.season, video.episode, seasonList)
                val episode = try {
                    if (season != null && number != null) episode(tvId, season, number) else null
                } catch (e: IOException) {
                    failure = e
                    break
                }
                placed += PlacedEpisode(video, season, number, episode)
            }
            ensureCurrent()
            if (placed.isNotEmpty()) writeEpisodes(LibraryKeys.tvKey(tvId), placed)
            failure?.let { throw it }
        }

        private suspend fun writeEpisodes(key: String, placed: List<PlacedEpisode>) {
            database.withTransaction {
                val written = placed.filter { (video, season, number, episode) ->
                    videoDao.setEpisodeMatch(
                        id = video.id,
                        metadataKey = key,
                        season = season,
                        episode = number,
                        episodeTitle = episode?.name.nonBlank(),
                        episodeOverview = episode?.overview.nonBlank(),
                        episodeStillPath = episode?.stillPath.nonBlank(),
                        episodeAirDate = episode?.airDate.nonBlank(),
                        attemptAt = now,
                        fileName = video.fileName,
                        parsedTitle = video.parsedTitle,
                        parsedYear = video.parsedYear,
                    ) > 0
                }
                savedItems.followShows(written.map { it.video.showKey to key })
            }
        }

        private suspend fun episode(tvId: Int, season: Int, number: Int): TmdbEpisode? =
            seasonDetails(tvId, season)?.episodes?.firstOrNull { it.episodeNumber == number }

        private suspend fun seasonDetails(tvId: Int, season: Int): TmdbSeasonDetails? {
            val ref = tvId to season
            seasons[ref]?.let { return it.details }
            val details = try {
                tmdb.season(tvId, season)
            } catch (e: TmdbException) {
                if (e.code == 404) null else throw e
            }
            seasons[ref] = SeasonLookup(details)
            return details
        }

        private suspend fun markMovie(group: List<VideoEntity>, key: String) {
            ensureCurrent()
            for ((parse, videos) in group.groupBy { it.parseSnapshot() }) {
                for (chunk in videos.map { it.id }.chunked(SQL_CHUNK)) {
                    videoDao.setMovieMatch(chunk, key, now, parse.kind.name, parse.title, parse.year)
                }
            }
        }

        private suspend fun markUnmatched(group: List<VideoEntity>, attemptAt: Long) {
            ensureCurrent()
            for ((parse, videos) in group.groupBy { it.parseSnapshot() }) {
                for (chunk in videos.map { it.id }.chunked(SQL_CHUNK)) {
                    videoDao.setUnmatched(chunk, attemptAt, parse.kind.name, parse.title, parse.year)
                }
            }
        }

        private suspend fun recordMiss(query: String, group: List<VideoEntity>) {
            ensureCurrent()
            matchCacheDao.put(MatchCacheEntity(query = query, metadataKey = null, checkedAt = now))
            markUnmatched(group, now)
        }

        private fun ensureCurrent() {
            if (generation.get() != passGeneration) throw StopPass(null)
        }

        /** Runs one lookup; turns the errors that make the rest of the pass pointless into [StopPass]. */
        private suspend fun tmdbStep(onNotFound: suspend () -> Unit, block: suspend () -> Unit) {
            try {
                block()
                answered.incrementAndGet()
            } catch (e: CancellationException) {
                throw e
            } catch (e: StopPass) {
                throw e
            } catch (e: TmdbDisabledException) {
                throw StopPass(null)
            } catch (e: TmdbException) {
                when (e.code) {
                    401 -> throw StopPass(KEY_REJECTED)
                    404 -> {
                        onNotFound()
                        answered.incrementAndGet()
                    }
                    // TMDB can fail on one title and answer the rest: that one waits for the next
                    // pass. Several of them are an outage.
                    in 500..599 -> if (serverErrors.incrementAndGet() >= OUTAGE_ERRORS) throw StopPass(UNREACHABLE)
                    else -> throw StopPass(UNREACHABLE)
                }
            } catch (e: IOException) {
                // Offline now (the network dropped mid-pass): stop quietly and carry on once it is back.
                if (connectivity.isOnline) throw StopPass(UNREACHABLE)
                waitForNetwork()
                throw StopPass(null)
            } catch (e: Exception) {
                // One odd response must not block every other title: treat it as no match.
                Log.w(TAG, "Lookup failed", e)
                onNotFound()
            }
        }
    }
}

/** An episode with its place in the show it matched, and what TMDB says about it. */
private data class PlacedEpisode(val video: VideoEntity, val season: Int?, val number: Int?, val details: TmdbEpisode?)

/** What a lookup was made for; writes only land on rows that still carry it (see VideoDao). */
private data class ParseSnapshot(val kind: VideoKind, val title: String, val year: Int?)

private fun VideoEntity.parseSnapshot() = ParseSnapshot(kind, parsedTitle, parsedYear)

private fun keyPrefix(group: List<VideoEntity>): String =
    if (group.first().kind == VideoKind.EPISODE) "tv:" else "movie:"

private fun VideoEntity.matchQueryKey(): String =
    LibraryKeys.matchQueryKey(if (kind == VideoKind.EPISODE) "tv" else "movie", parsedTitle, parsedYear)

private fun VideoEntity.toParsedName(): ParsedName = ParsedName(
    kind = if (kind == VideoKind.EPISODE) ParsedKind.EPISODE else ParsedKind.MOVIE,
    title = parsedTitle,
    year = parsedYear,
    season = season,
    episode = episode,
)

internal fun String?.nonBlank(): String? = this?.takeIf { it.isNotBlank() }

internal fun TmdbMovieDetails.toMetadata(now: Long): MetadataEntity = MetadataEntity(
    key = LibraryKeys.movieKey(id),
    tmdbId = id,
    type = "movie",
    title = title.ifBlank { originalTitle.orEmpty() },
    originalTitle = originalTitle.nonBlank(),
    year = year,
    overview = overview.nonBlank(),
    tagline = tagline.nonBlank(),
    posterPath = posterPath.nonBlank(),
    backdropPath = backdropPath.nonBlank(),
    rating = voteAverage.takeIf { it > 0.0 },
    genres = genres.joinToString(", ") { it.name },
    runtimeMin = runtime?.takeIf { it > 0 },
    updatedAt = now,
    textlessPosterPath = images.textlessPoster,
    logoPath = logoPath,
    castNames = credits.topCast().joinToString(", "),
    directors = credits.directors.joinToString(", "),
    collectionId = collection?.id?.takeIf { it > 0 },
    collectionName = collection?.name.nonBlank(),
    originalLanguage = originalLanguage.nonBlank(),
    imdbId = imdbId.nonBlank(),
)

internal fun TmdbTvDetails.toMetadata(now: Long): MetadataEntity {
    val seasonPosters = buildJsonObject {
        for (season in seasons) {
            val poster = season.posterPath
            if (!poster.isNullOrBlank()) put(season.seasonNumber.toString(), poster)
        }
    }
    return MetadataEntity(
        key = LibraryKeys.tvKey(id),
        tmdbId = id,
        type = "tv",
        title = name.ifBlank { originalName.orEmpty() },
        originalTitle = originalName.nonBlank(),
        year = year,
        overview = overview.nonBlank(),
        tagline = tagline.nonBlank(),
        posterPath = posterPath.nonBlank(),
        backdropPath = backdropPath.nonBlank(),
        rating = voteAverage.takeIf { it > 0.0 },
        genres = genres.joinToString(", ") { it.name },
        runtimeMin = episodeRunTime.firstOrNull { it > 0 },
        seasonPostersJson = if (seasonPosters.isEmpty()) null else seasonPosters.toString(),
        updatedAt = now,
        textlessPosterPath = images.textlessPoster,
        logoPath = logoPath,
        castNames = credits.topCast().joinToString(", "),
        directors = createdBy.map { it.name }.filter { it.isNotBlank() }.joinToString(", "),
        originalLanguage = originalLanguage.nonBlank(),
        imdbId = externalIds.imdbId.nonBlank(),
    )
}

/** Metadata worth storing: it names the item and has an id to group by. */
internal fun ServerMetadata.isUsable(): Boolean = id.isNotBlank() && title.isNotBlank()

/**
 * The video as its media server describes it: kind, numbering and episode data from [metadata],
 * MATCHED under [ServerMetadata.key], so TMDB is never asked about it. Returns [this] unchanged
 * (no write) when the server says what the row holds already.
 */
internal fun VideoEntity.withServerMetadata(sourceId: Long, metadata: ServerMetadata, now: Long): VideoEntity {
    val key = ServerMetadata.key(sourceId, metadata)
    val matched = when (metadata.type) {
        ServerItemType.MOVIE -> copy(
            kind = VideoKind.MOVIE,
            metadataKey = key,
            showKey = null,
            season = null,
            episode = null,
            episodeEnd = null,
            episodeTitle = null,
            episodeOverview = null,
            episodeStillPath = null,
            episodeAirDate = null,
            matchState = MatchState.MATCHED,
            matchAttemptAt = now,
        )
        ServerItemType.EPISODE -> {
            val first = metadata.episode
            copy(
                kind = VideoKind.EPISODE,
                metadataKey = key,
                showKey = key,
                season = metadata.season,
                episode = first,
                episodeEnd = metadata.episodeEnd?.takeIf { first != null && it > first },
                episodeTitle = metadata.episodeTitle.nonBlank(),
                episodeOverview = metadata.episodeOverview.nonBlank(),
                episodeStillPath = metadata.episodeStillUrl.nonBlank(),
                episodeAirDate = metadata.episodeAirDate.nonBlank(),
                matchState = MatchState.MATCHED,
                matchAttemptAt = now,
            )
        }
    }
    return if (matched.copy(matchAttemptAt = matchAttemptAt) == this) this else matched
}

/**
 * One metadata row per movie or show that [scanned] (one scan of source [sourceId]) describes. A
 * show's fields come from its first episode that has them; its season posters from all of them.
 */
internal fun serverMetadataRows(sourceId: Long, scanned: List<ScannedVideo>, now: Long): List<MetadataEntity> {
    val byKey = LinkedHashMap<String, MutableList<ServerMetadata>>()
    for (file in scanned) {
        val metadata = file.serverMetadata?.takeIf { it.isUsable() } ?: continue
        byKey.getOrPut(ServerMetadata.key(sourceId, metadata)) { ArrayList() }.add(metadata)
    }
    return byKey.map { (key, items) -> serverMetadataRow(key, items, now) }
}

private fun serverMetadataRow(key: String, items: List<ServerMetadata>, now: Long): MetadataEntity {
    val first = items.first()
    val isShow = first.type == ServerItemType.EPISODE
    val seasonPosters = sortedMapOf<Int, String>()
    if (isShow) {
        for (item in items) {
            val season = item.season ?: continue
            val poster = item.seasonPosterUrl.nonBlank() ?: continue
            seasonPosters.getOrPut(season) { poster }
        }
    }
    val seasonPostersJson = buildJsonObject {
        for ((season, poster) in seasonPosters) put(season.toString(), poster)
    }
    val tmdbId = items.firstNotNullOfOrNull { item ->
        item.providerIds.entries.firstOrNull { it.key.equals("tmdb", ignoreCase = true) }?.value?.trim()?.toIntOrNull()
    }
    return MetadataEntity(
        key = key,
        tmdbId = tmdbId ?: 0,
        type = if (isShow) "tv" else "movie",
        title = first.title.trim(),
        originalTitle = items.firstNotNullOfOrNull { it.originalTitle.nonBlank() },
        year = items.firstNotNullOfOrNull { it.year },
        overview = items.firstNotNullOfOrNull { it.overview.nonBlank() },
        tagline = items.firstNotNullOfOrNull { it.tagline.nonBlank() },
        posterPath = items.firstNotNullOfOrNull { it.posterUrl.nonBlank() },
        backdropPath = items.firstNotNullOfOrNull { it.backdropUrl.nonBlank() },
        rating = items.firstNotNullOfOrNull { item -> item.rating?.takeIf { it > 0.0 && it <= 10.0 } },
        genres = items.flatMap { it.genres }.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(", "),
        runtimeMin = items.firstNotNullOfOrNull { item -> item.runtimeMin?.takeIf { it > 0 } },
        seasonPostersJson = if (seasonPostersJson.isEmpty()) null else seasonPostersJson.toString(),
        updatedAt = now,
        imdbId = items.firstNotNullOfOrNull { item ->
            item.providerIds.entries.firstOrNull { it.key.equals("imdb", ignoreCase = true) }?.value?.trim().nonBlank()
        },
    )
}

/**
 * Places an anime-style absolute episode number (season == null) into TMDB's seasons using their
 * episode counts, specials (season 0) excluded. Numbers past the listed episodes stay absolute.
 */
internal fun resolveEpisodeNumbers(season: Int?, episode: Int?, seasons: List<TmdbSeasonSummary>): Pair<Int?, Int?> {
    if (season != null || episode == null || episode <= 0) return season to episode
    var remaining: Int = episode
    for (summary in seasons.filter { it.seasonNumber > 0 && it.episodeCount > 0 }.sortedBy { it.seasonNumber }) {
        if (remaining <= summary.episodeCount) return summary.seasonNumber to remaining
        remaining -= summary.episodeCount
    }
    return null to episode
}
