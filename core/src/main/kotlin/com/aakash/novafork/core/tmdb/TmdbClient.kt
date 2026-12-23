package com.aakash.novafork.core.tmdb

import com.aakash.novafork.core.match.TitleMatcher
import com.aakash.novafork.core.parse.ParsedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resumeWithException

/** A TMDB v3 API key (32 hex chars, sent as `api_key=`) or a v4 read access token (JWT, sent as Bearer). */
data class TmdbCredentials(val key: String) {
    val isBearer: Boolean get() = key.startsWith("eyJ") && key.length > 60
}

/** HTTP error from TMDB. 401 = bad key, 404 = not found, 429 = rate limited. */
class TmdbException(val code: Int, message: String) : IOException(message)

/** Thrown when no credentials are configured. */
class TmdbDisabledException : IOException("No TMDB API key")

/**
 * Small TMDB v3 client. All functions are main-safe (they switch to Dispatchers.IO) and
 * cancellable. Responses decode with ignoreUnknownKeys / coerceInputValues.
 *
 * Every request waits for a slot under TMDB's rate limit (about 40 requests per 10 seconds).
 * A 429 is retried once after the Retry-After delay (default 2 s), capped at 10 s. Transient
 * failures (network errors, HTTP 5xx) are retried after each of [retryDelaysMs]; other 4xx
 * answers and a missing key are not.
 */
class TmdbClient(
    private val http: OkHttpClient,
    /** Read on every call; null disables the client ([TmdbDisabledException]). */
    private val credentials: () -> TmdbCredentials?,
    /** Read on every call, e.g. [DEFAULT_BASE_URL] or [ALT_BASE_URL]. Must end with "/". */
    private val baseUrl: () -> String = { DEFAULT_BASE_URL },
    /** Read on every call, e.g. "en-US". */
    private val language: () -> String = { "en-US" },
    /** Waits before each retry of a transient failure; its size is the number of retries. */
    private val retryDelaysMs: List<Long> = DEFAULT_RETRY_DELAYS_MS,
    /** At most this many requests start in any [rateLimitWindowMs]; 0 turns the limit off. */
    rateLimitRequests: Int = RATE_LIMIT_REQUESTS,
    rateLimitWindowMs: Long = RATE_LIMIT_WINDOW_MS,
    /**
     * The language the user chose for one title's details, by its library key ("movie:603",
     * "tv:1396"); null = [language]. Asked for every movie, show and season fetched.
     */
    private val titleLanguage: suspend (key: String) -> String? = { null },
) {
    private val rateLimiter = TmdbRateLimiter(rateLimitRequests, rateLimitWindowMs)

    val isEnabled: Boolean get() = credentials() != null

    suspend fun searchMovie(query: String, year: Int? = null): List<TmdbMovieSummary> {
        if (query.isBlank()) return emptyList()
        val params = listOf(
            "query" to query.trim(),
            "year" to year?.toString(),
            "include_adult" to "false",
            "language" to language(),
            "page" to "1",
        )
        return get("search/movie", params, TmdbPage.serializer(TmdbMovieSummary.serializer())).results
    }

    suspend fun searchTv(query: String, year: Int? = null): List<TmdbTvSummary> = searchTvHits(query, year).map { it.summary }

    /** With its images (textless and English posters and backdrops) and credits, in one request. */
    suspend fun movie(id: Int, language: String? = null): TmdbMovieDetails {
        val used = languageOf("movie:$id", language)
        return get("movie/$id", detailParams(used), TmdbMovieDetails.serializer()).let { it.copy(logoPath = it.images.logo(baseOf(used))) }
    }

    /** Like [movie]; [language] (here and there) overrides both the title's own language and the app's. */
    suspend fun tv(id: Int, language: String? = null): TmdbTvDetails {
        val used = languageOf("tv:$id", language)
        return get("tv/$id", detailParams(used, "external_ids"), TmdbTvDetails.serializer()).let { it.copy(logoPath = it.images.logo(baseOf(used))) }
    }

    /** The age rating of a movie ("PG-13") for [country], else the US one; null when TMDB has none. */
    suspend fun movieCertification(id: Int, country: String): String? =
        get("movie/$id/release_dates", emptyList(), TmdbReleaseDates.serializer()).certification(country)

    /** The age rating of a show ("TV-MA") for [country], else the US one; null when TMDB has none. */
    suspend fun tvCertification(id: Int, country: String): String? =
        get("tv/$id/content_ratings", emptyList(), TmdbContentRatings.serializer()).certification(country)

    /** The episode of a show that TMDB says airs next (see [TmdbEpisode.airDate]), or null. */
    suspend fun tvNextEpisode(id: Int): TmdbEpisode? =
        get("tv/$id", listOf("language" to language()), TmdbTvNextEpisode.serializer()).nextEpisodeToAir

    /**
     * The YouTube key of a movie's or show's trailer ([type] "movie" or "tv"), preferring the device
     * [languages] then English; null when TMDB lists none.
     */
    suspend fun trailerKey(type: String, id: Int, languages: List<String>): String? {
        val videoLanguages = (languages.map { it.substringBefore('-').lowercase() } + listOf(logoLanguage(), "en", "null"))
            .distinct()
            .joinToString(",")
        val videos = get(
            "$type/$id/videos",
            listOf("language" to language(), "include_video_language" to videoLanguages),
            TmdbVideos.serializer(),
        )
        return videos.trailerKey(languages)
    }

    /** The top-billed cast of a movie ("movie") or show ("tv"), with photo paths, at most 15. */
    suspend fun castOf(type: String, id: Int): List<CastMember> {
        val path = if (type == "tv") "tv/$id/aggregate_credits" else "movie/$id/credits"
        return get(path, listOf("language" to language()), TmdbCastCredits.serializer()).topCast()
    }

    private fun logoLanguage(): String = baseOf(language())

    /** "hi-IN" → "hi", as TMDB names an image's language. */
    private fun baseOf(language: String): String = language.substringBefore('-').lowercase()

    private suspend fun languageOf(key: String, override: String?): String =
        override?.takeIf { it.isNotBlank() } ?: titleLanguage(key)?.takeIf { it.isNotBlank() } ?: language()

    /** Every poster and backdrop TMDB has for a title, for "Change artwork" (any language). */
    suspend fun images(type: String, id: Int): TmdbImages =
        get("$type/$id/images", emptyList(), TmdbImages.serializer())

    private fun detailParams(language: String, vararg more: String): List<Pair<String, String?>> {
        val lang = baseOf(language)
        // "null" = images without text (textless key art), for the tall Home hero.
        val imageLanguages = listOf("null", lang, "en").distinct().joinToString(",")
        return listOf(
            "language" to language,
            "append_to_response" to (listOf("images", "credits") + more).joinToString(","),
            "include_image_language" to imageLanguages,
        )
    }

    suspend fun season(tvId: Int, seasonNumber: Int, language: String? = null): TmdbSeasonDetails =
        get("tv/$tvId/season/$seasonNumber", listOf("language" to languageOf("tv:$tvId", language)), TmdbSeasonDetails.serializer())

    /**
     * Search + [com.aakash.novafork.core.match.TitleMatcher.best] + details for a parsed movie.
     * Asks again without the year when the year-filtered search finds nothing, or only a similar
     * name. Null = no confident match.
     */
    suspend fun findMovie(parsed: ParsedName): TmdbMovieDetails? {
        val id = findId(
            parsed = parsed,
            search = { query, year -> searchMovie(query, year).map { Hit(it.id, it.title, it.originalTitle, it.year, it.popularity) } },
            otherTitles = { otherTitles("movie/$it") },
        )
        return id?.let { movie(it) }
    }

    /** Same as [findMovie] for the show of a parsed episode (uses parsed.title / parsed.year). */
    suspend fun findShow(parsed: ParsedName): TmdbTvDetails? {
        val id = findId(
            parsed = parsed,
            search = { query, year ->
                searchTvHits(query, year).map { (show, countries) ->
                    Hit(show.id, show.name, show.originalName, show.year, show.popularity, countries)
                }
            },
            otherTitles = { otherTitles("tv/$it") },
        )
        return id?.let { tv(it) }
    }

    /** A movie or show in a search result. */
    private class Hit(
        val id: Int,
        val title: String,
        val originalTitle: String?,
        val year: Int?,
        val popularity: Double,
        val originCountries: List<String> = emptyList(),
    )

    private suspend fun findId(
        parsed: ParsedName,
        search: suspend (query: String, year: Int?) -> List<Hit>,
        otherTitles: suspend (id: Int) -> List<String>,
    ): Int? {
        val refused = LinkedHashMap<Int, Hit>()
        for (query in searchQueries(parsed.title)) {
            var similar: Hit? = null
            for (year in yearAttempts(parsed.year)) {
                val hits = search(query.text, year)
                // "The Office UK" and "The Office US" share a name: prefer the show from that country.
                val preferred = query.country
                    ?.let { country -> hits.filter { country in it.originCountries } }
                    ?.takeIf { it.isNotEmpty() }
                    ?: hits
                val match = bestOf(parsed, query.text, preferred)
                val named = match != null && match.isNamed(parsed.title, query.text)
                if (similar != null) {
                    // TMDB's year filter hides the title itself when the file's year is one off.
                    return if (match != null && named && TitleMatcher.isNearYear(parsed.year, match.year)) match.id else similar.id
                }
                if (match != null && (named || year == null)) return match.id
                similar = match
                if (match == null) for (hit in hits) refused.putIfAbsent(hit.id, hit)
            }
        }
        // Nothing by its main or original name, all a result carries: TMDB also finds titles by
        // what they are called elsewhere ("Shingeki no Kyojin"), so ask the first few for that.
        return refused.values.filter { TitleMatcher.isNearYear(parsed.year, it.year) }.take(OTHER_TITLE_LOOKUPS)
            .firstOrNull { hit -> otherTitles(hit.id).any { TitleMatcher.isSameTitle(it, parsed.title) } }?.id
    }

    private fun Hit.isNamed(vararg names: String): Boolean =
        names.any { name -> TitleMatcher.isSameTitle(name, title) || originalTitle?.let { TitleMatcher.isSameTitle(name, it) } == true }

    /** What a movie or show is called in other countries and languages; empty when TMDB no longer has it. */
    private suspend fun otherTitles(path: String): List<String> =
        try {
            get(path, listOf("append_to_response" to "alternative_titles,translations"), TmdbOtherTitles.serializer()).all
        } catch (e: TmdbException) {
            if (e.code != HTTP_NOT_FOUND) throw e
            emptyList()
        }

    /** Calls /configuration; success means the key works. */
    suspend fun testCredentials(): Result<Unit> =
        try {
            get("configuration", emptyList(), JsonObject.serializer())
            Result.success(Unit)
        } catch (e: IOException) {
            Result.failure(e)
        }

    private class SearchQuery(val text: String, /** ISO 3166 code when a country suffix was dropped. */ val country: String?)

    private data class TvHit(val summary: TmdbTvSummary, val originCountries: List<String>)

    /**
     * The parsed title, then shortened forms: without a trailing country code ("The Office US")
     * and before a " - " subtitle ("Show - Something").
     */
    private fun searchQueries(title: String): List<SearchQuery> {
        val full = title.trim()
        val country = countryOf(full)
        val queries = buildList {
            add(SearchQuery(full, country))
            if (country != null) add(SearchQuery(full.substringBeforeLast(' ').trim(), country))
            if (" - " in full) add(SearchQuery(full.substringBefore(" - ").trim(), null))
        }
        return queries.filter { it.text.isNotEmpty() }.distinctBy { it.text }
    }

    /** "The Office US" → "US", "The Office UK" → "GB"; null when the title has no country suffix. */
    private fun countryOf(title: String): String? {
        val lastWord = title.substringAfterLast(' ', "")
        if (lastWord.length != 2 || lastWord !in COUNTRY_SUFFIXES) return null
        return if (lastWord == "UK") "GB" else lastWord
    }

    private fun yearAttempts(year: Int?): List<Int?> = if (year != null) listOf(year, null) else listOf(null)

    /** Matches against the full parsed title first, then against the shortened query that found [hits]. */
    private fun bestOf(parsed: ParsedName, queryText: String, hits: List<Hit>): Hit? {
        fun pick(wanted: String): Hit? = TitleMatcher.best(
            query = wanted,
            year = parsed.year,
            candidates = hits,
            title = { it.title },
            originalTitle = { it.originalTitle },
            candidateYear = { it.year },
            popularity = { it.popularity },
        )
        if (hits.isEmpty()) return null
        return pick(parsed.title) ?: if (queryText != parsed.title.trim()) pick(queryText) else null
    }

    private suspend fun searchTvHits(query: String, year: Int?): List<TvHit> {
        if (query.isBlank()) return emptyList()
        val params = listOf(
            "query" to query.trim(),
            "first_air_date_year" to year?.toString(),
            "include_adult" to "false",
            "language" to language(),
        )
        val page = get("search/tv", params, TmdbPage.serializer(JsonObject.serializer()))
        return page.results.mapNotNull { item ->
            // One malformed result should not hide the others. (SerializationException is an IllegalArgumentException.)
            val summary = try {
                json.decodeFromJsonElement(TmdbTvSummary.serializer(), item)
            } catch (e: IllegalArgumentException) {
                return@mapNotNull null
            }
            val countries = (item["origin_country"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                .orEmpty()
            TvHit(summary, countries)
        }
    }

    private suspend fun <T> get(path: String, params: List<Pair<String, String?>>, deserializer: DeserializationStrategy<T>): T {
        val body = fetch(path, params)
        return try {
            json.decodeFromString(deserializer, body)
        } catch (e: IllegalArgumentException) {
            throw IOException("Unexpected TMDB response for $path", e)
        }
    }

    private suspend fun fetch(path: String, params: List<Pair<String, String?>>): String {
        val key = credentials() ?: throw TmdbDisabledException()
        val request = buildRequest(key, path, params)
        return withContext(Dispatchers.IO) { sendWithRetries(request) }
    }

    private suspend fun sendWithRetries(request: Request): String {
        var retries = 0
        while (true) {
            try {
                return send(request)
            } catch (e: IOException) {
                val wait = retryDelaysMs.getOrNull(retries)
                if (wait == null || !isTransient(e)) throw e
                retries++
                delay(wait)
            }
        }
    }

    private suspend fun send(request: Request): String {
        rateLimiter.acquire()
        var response = http.newCall(request).await()
        if (response.code == HTTP_TOO_MANY_REQUESTS) {
            val waitSeconds = retryAfterSeconds(response.header("Retry-After"))
            response.close()
            delay(waitSeconds * 1000L)
            rateLimiter.acquire()
            response = http.newCall(request).await()
        }
        return response.use { readBody(it) }
    }

    /**
     * Network errors and server errors may go away; a 4xx answer (bad key, not found, still rate
     * limited after waiting) or a missing key will not.
     */
    private fun isTransient(e: IOException): Boolean = when (e) {
        is TmdbDisabledException -> false
        is TmdbException -> e.code in 500..599
        else -> true
    }

    private fun buildRequest(credentials: TmdbCredentials, path: String, params: List<Pair<String, String?>>): Request {
        val address = baseUrl()
        val base: HttpUrl = address.toHttpUrlOrNull() ?: throw IOException("Invalid TMDB address: $address")
        val key = credentials.key.trim()
        val url = base.newBuilder().apply {
            addPathSegments(path)
            if (!credentials.isBearer) addQueryParameter("api_key", key)
            for ((name, value) in params) {
                if (!value.isNullOrBlank()) addQueryParameter(name, value)
            }
        }.build()
        val builder = Request.Builder().url(url).header("Accept", "application/json")
        if (credentials.isBearer) {
            try {
                builder.header("Authorization", "Bearer $key")
            } catch (e: IllegalArgumentException) {
                // OkHttp rejects control or non-ASCII characters in header values.
                throw IOException("The TMDB access token contains invalid characters", e)
            }
        }
        return builder.get().build()
    }

    private fun readBody(response: Response): String {
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
            throw TmdbException(response.code, statusMessage(body) ?: "TMDB request failed (HTTP ${response.code})")
        }
        return body
    }

    /** TMDB errors look like {"status_code":7,"status_message":"Invalid API key…","success":false}. */
    private fun statusMessage(body: String): String? =
        try {
            ((json.parseToJsonElement(body) as? JsonObject)?.get("status_message") as? JsonPrimitive)
                ?.contentOrNull
                ?.takeIf { it.isNotBlank() }
        } catch (e: IllegalArgumentException) {
            null
        }

    private fun retryAfterSeconds(header: String?): Long =
        (header?.trim()?.toLongOrNull() ?: DEFAULT_RETRY_AFTER_SECONDS).coerceIn(0L, MAX_RETRY_AFTER_SECONDS)

    /** Enqueues the call and cancels it when the coroutine is cancelled. */
    private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    // Arrived after cancellation: nobody reads it, so release the connection.
                    continuation.resume(response) { _, unread, _ -> unread.close() }
                }
            },
        )
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://api.themoviedb.org/3/"
        /** Official alias that some ISPs (e.g. in India) do not block when they block the main host. */
        const val ALT_BASE_URL = "https://api.tmdb.org/3/"
        const val IMAGE_BASE_URL = "https://image.tmdb.org/t/p/"

        /** Waits before the first and second retry of a transient failure. */
        val DEFAULT_RETRY_DELAYS_MS: List<Long> = listOf(1_000L, 3_000L)

        /** TMDB's documented limit: about 40 requests every 10 seconds. */
        const val RATE_LIMIT_REQUESTS = 40
        const val RATE_LIMIT_WINDOW_MS = 10_000L

        /** Results asked for their other titles when none matches by name. */
        private const val OTHER_TITLE_LOOKUPS = 3

        private const val HTTP_NOT_FOUND = 404
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private const val DEFAULT_RETRY_AFTER_SECONDS = 2L
        private const val MAX_RETRY_AFTER_SECONDS = 10L

        /** Suffixes that tell versions of a show apart ("The Office US"); "UK" is GB on TMDB. */
        private val COUNTRY_SUFFIXES = setOf(
            "US", "UK", "AU", "NZ", "CA", "IE", "IN", "FR", "DE", "JP", "KR", "ES", "IT", "NL", "SE", "DK", "NO", "BR", "MX",
        )

        @OptIn(ExperimentalSerializationApi::class)
        private val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            explicitNulls = false
            isLenient = true
        }

        /**
         * Full image URL or null. Sizes: posters w185/w342/w500/w780, backdrops w780/w1280/original, stills w300/w780.
         * A full http(s) URL (artwork a media server supplied) is returned as it is.
         */
        fun imageUrl(path: String?, size: String): String? = when {
            path.isNullOrBlank() -> null
            path.startsWith("http://", ignoreCase = true) || path.startsWith("https://", ignoreCase = true) -> path
            else -> IMAGE_BASE_URL + size + (if (path.startsWith("/")) path else "/$path")
        }

        fun posterUrl(path: String?, size: String = "w500"): String? = imageUrl(path, size)
        fun backdropUrl(path: String?, size: String = "w1280"): String? = imageUrl(path, size)
        fun stillUrl(path: String?, size: String = "w780"): String? = imageUrl(path, size)
    }
}
