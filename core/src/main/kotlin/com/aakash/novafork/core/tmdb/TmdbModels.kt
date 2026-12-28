package com.aakash.novafork.core.tmdb

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

// Wire models for the TMDB v3 API. Every field has a default so partial responses still decode.

@Serializable
data class TmdbPage<T>(
    val page: Int = 1,
    val results: List<T> = emptyList(),
    @SerialName("total_results") val totalResults: Int = 0,
    @SerialName("total_pages") val totalPages: Int = 0,
)

@Serializable
data class TmdbGenre(val id: Int = 0, val name: String = "")

@Serializable
data class TmdbMovieSummary(
    val id: Int,
    val title: String = "",
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    val overview: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    val popularity: Double = 0.0,
) {
    val year: Int? get() = releaseDate?.take(4)?.toIntOrNull()
}

@Serializable
data class TmdbTvSummary(
    val id: Int,
    val name: String = "",
    @SerialName("original_name") val originalName: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    val overview: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    val popularity: Double = 0.0,
) {
    val year: Int? get() = firstAirDate?.take(4)?.toIntOrNull()
}

@Serializable
data class TmdbMovieDetails(
    val id: Int,
    val title: String = "",
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    val overview: String? = null,
    val tagline: String? = null,
    val runtime: Int? = null,
    val genres: List<TmdbGenre> = emptyList(),
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("imdb_id") val imdbId: String? = null,
    val images: TmdbImages = TmdbImages(),
    /** The title logo in the app's language ([TmdbImages.logo]), picked by [TmdbClient]. */
    @Transient val logoPath: String? = null,
    val credits: TmdbCredits = TmdbCredits(),
    /** The series of films it belongs to ("Dune Collection"), if TMDB groups it in one. */
    @SerialName("belongs_to_collection") val collection: TmdbCollectionRef? = null,
    /** ISO 639-1 code of the language it was made in ("ko"). */
    @SerialName("original_language") val originalLanguage: String? = null,
) {
    val year: Int? get() = releaseDate?.take(4)?.toIntOrNull()
}

/** A movie's collection as its details name it: the id and name are all the library needs. */
@Serializable
data class TmdbCollectionRef(
    val id: Int,
    val name: String = "",
)

@Serializable
data class TmdbSeasonSummary(
    @SerialName("season_number") val seasonNumber: Int = 0,
    val name: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("episode_count") val episodeCount: Int = 0,
    @SerialName("air_date") val airDate: String? = null,
)

@Serializable
data class TmdbTvDetails(
    val id: Int,
    val name: String = "",
    @SerialName("original_name") val originalName: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    val overview: String? = null,
    val tagline: String? = null,
    val genres: List<TmdbGenre> = emptyList(),
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("number_of_seasons") val numberOfSeasons: Int = 0,
    @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    val seasons: List<TmdbSeasonSummary> = emptyList(),
    @SerialName("created_by") val createdBy: List<TmdbPerson> = emptyList(),
    val images: TmdbImages = TmdbImages(),
    /** The title logo in the app's language ([TmdbImages.logo]), picked by [TmdbClient]. */
    @Transient val logoPath: String? = null,
    val credits: TmdbCredits = TmdbCredits(),
    /** ISO 639-1 code of the language it was made in ("ko"). */
    @SerialName("original_language") val originalLanguage: String? = null,
    @SerialName("external_ids") val externalIds: TmdbExternalIds = TmdbExternalIds(),
) {
    val year: Int? get() = firstAirDate?.take(4)?.toIntOrNull()
}

/** A show's ids elsewhere; a movie's IMDb id is in its details. */
@Serializable
data class TmdbExternalIds(@SerialName("imdb_id") val imdbId: String? = null)

@Serializable
data class TmdbEpisode(
    val id: Int = 0,
    val name: String = "",
    val overview: String? = null,
    @SerialName("episode_number") val episodeNumber: Int = 0,
    @SerialName("season_number") val seasonNumber: Int = 0,
    @SerialName("still_path") val stillPath: String? = null,
    @SerialName("air_date") val airDate: String? = null,
    val runtime: Int? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
)

@Serializable
data class TmdbSeasonDetails(
    @SerialName("season_number") val seasonNumber: Int = 0,
    val name: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    val overview: String? = null,
    val episodes: List<TmdbEpisode> = emptyList(),
)

@Serializable
data class TmdbImage(
    @SerialName("file_path") val filePath: String = "",
    /** Null for an image without text (textless key art). */
    @SerialName("iso_639_1") val language: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
)

@Serializable
data class TmdbImages(
    val posters: List<TmdbImage> = emptyList(),
    val backdrops: List<TmdbImage> = emptyList(),
    val logos: List<TmdbImage> = emptyList(),
) {
    /** The best-voted poster without text, for a tall hero; null when TMDB has none. */
    val textlessPoster: String?
        get() = posters.filter { it.language == null && it.filePath.isNotBlank() }
            .maxByOrNull { it.voteAverage }?.filePath

    /**
     * The title logo (transparent artwork of the title, as Apple TV shows over its hero): the
     * best-voted one in [language] ("hi"), else English, else one without a language. PNG only:
     * TMDB also has SVG logos, which the image loader can't draw. Null when TMDB has none.
     */
    fun logo(language: String): String? {
        val usable = logos.filter { it.filePath.endsWith(".png", ignoreCase = true) }
        return listOf(language.lowercase(), "en", null).distinct().firstNotNullOfOrNull { lang ->
            usable.filter { it.language == lang }.maxByOrNull { it.voteAverage }?.filePath
        }
    }
}

@Serializable
data class TmdbPerson(val id: Int = 0, val name: String = "", val job: String? = null, val character: String? = null)

@Serializable
data class TmdbCredits(
    val cast: List<TmdbPerson> = emptyList(),
    val crew: List<TmdbPerson> = emptyList(),
) {
    /** The first billed actors. */
    fun topCast(limit: Int = 12): List<String> = cast.map { it.name }.filter { it.isNotBlank() }.distinct().take(limit)

    val directors: List<String> get() = crew.filter { it.job == "Director" }.map { it.name }.filter { it.isNotBlank() }.distinct()
}

/** A movie's or show's names in other countries ("alternative_titles") and languages ("translations"). */
@Serializable
internal data class TmdbOtherTitles(
    @SerialName("alternative_titles") val alternative: Alternative = Alternative(),
    val translations: Translations = Translations(),
) {
    val all: List<String>
        get() = (alternative.titles.map { it.title } + alternative.results.map { it.title } +
            translations.translations.flatMap { listOf(it.data.title, it.data.name) })
            .filterNotNull().filter { it.isNotBlank() }

    /** [titles] for a movie, [results] for a show. */
    @Serializable
    data class Alternative(val titles: List<Name> = emptyList(), val results: List<Name> = emptyList())

    @Serializable
    data class Translations(val translations: List<Translation> = emptyList())

    @Serializable
    data class Translation(val data: Name = Name())

    @Serializable
    data class Name(val title: String? = null, val name: String? = null)
}
