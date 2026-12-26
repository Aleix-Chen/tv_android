package com.aleix.tvfornas.data.metadata

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

data class ScrapedMetadata(
    val tmdbId: Int,
    val imdbId: String? = null,
    val title: String,
    val originalTitle: String? = null,
    val overview: String,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val year: Int? = null,
    val rating: Double = 0.0,
    val runtimeMinutes: Int? = null,
    val genres: List<String> = emptyList(),
    val credits: String? = null,
    val collectionName: String? = null,
    val isTvShow: Boolean = false
)

/**
 * TMDB REST API v3 metadata client supporting both v3 32-char API Keys and v4 JWT Read Access Tokens.
 */
class TmdbApiClient(
    private val okHttpClient: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    suspend fun scrapeForParsedFile(
        parsed: ParsedMediaFilename,
        apiKeyOrBearer: String
    ): ScrapedMetadata? = withContext(Dispatchers.IO) {
        val cleanKey = apiKeyOrBearer.trim()
        if (cleanKey.isEmpty()) return@withContext null

        val queriesToTry = buildCandidateQueries(parsed.cleanTitle)
        for (query in queriesToTry) {
            val result = if (parsed.isTvShow) {
                searchTv(query, parsed.year, cleanKey)
            } else {
                searchMovie(query, parsed.year, cleanKey)
                    ?: if (parsed.year != null) searchMovie(query, null, cleanKey) else null
            }
            if (result != null) return@withContext result
        }
        null
    }

    private fun buildCandidateQueries(cleanTitle: String): List<String> {
        val candidates = mutableListOf(cleanTitle)
        // Handle bilingual NAS names like "沙丘2 Dune Part Two" -> try CJK part and Latin part separately too
        val cjkMatch = Regex("""[\u4e00-\u9fff0-9：:·\s]{2,}""").find(cleanTitle)?.value?.trim()
        val latinMatch = Regex("""[A-Za-z][A-Za-z0-9'&:\-\s]{2,}""").find(cleanTitle)?.value?.trim()
        if (!cjkMatch.isNullOrBlank() && cjkMatch != cleanTitle) candidates += cjkMatch
        if (!latinMatch.isNullOrBlank() && latinMatch != cleanTitle) candidates += latinMatch
        return candidates.distinct()
    }

    private fun searchMovie(query: String, year: Int?, key: String): ScrapedMetadata? {
        val searchUrl = "$BASE_URL/search/movie".toHttpUrl().newBuilder()
            .addQueryParameter("query", query)
            .addQueryParameter("language", "zh-CN")
            .addQueryParameter("include_adult", "false")
            .apply {
                if (year != null) addQueryParameter("year", year.toString())
                if (!isBearerToken(key)) addQueryParameter("api_key", key)
            }
            .build()

        val searchResp = executeGet<TmdbSearchMovieResponse>(searchUrl.toString(), key) ?: return null
        val hit = searchResp.results.firstOrNull() ?: return null

        val detailUrl = "$BASE_URL/movie/${hit.id}".toHttpUrl().newBuilder()
            .addQueryParameter("language", "zh-CN")
            .addQueryParameter("append_to_response", "external_ids,credits")
            .apply {
                if (!isBearerToken(key)) addQueryParameter("api_key", key)
            }
            .build()

        val detail = executeGet<TmdbMovieDetailResponse>(detailUrl.toString(), key)
        val posterPath = detail?.posterPath ?: hit.posterPath
        val backdropPath = detail?.backdropPath ?: hit.backdropPath
        val releaseDate = detail?.releaseDate ?: hit.releaseDate

        return ScrapedMetadata(
            tmdbId = hit.id,
            imdbId = detail?.imdbId?.takeIf { it.isNotBlank() } ?: detail?.externalIds?.imdbId,
            title = (detail?.title ?: hit.title).ifBlank { query },
            originalTitle = detail?.originalTitle ?: hit.originalTitle,
            overview = (detail?.overview?.takeIf { it.isNotBlank() } ?: hit.overview).ifBlank { "暂无剧情简介" },
            posterUrl = posterPath?.let { "$IMAGE_POSTER_BASE$it" },
            backdropUrl = backdropPath?.let { "$IMAGE_BACKDROP_BASE$it" },
            year = releaseDate?.take(4)?.toIntOrNull(),
            rating = detail?.voteAverage ?: hit.voteAverage,
            runtimeMinutes = detail?.runtime?.takeIf { it > 0 },
            genres = detail?.genres?.map { it.name }.orEmpty(),
            credits = detail?.credits?.summary(),
            collectionName = detail?.collection?.name,
            isTvShow = false
        )
    }

    private fun searchTv(query: String, year: Int?, key: String): ScrapedMetadata? {
        val searchUrl = "$BASE_URL/search/tv".toHttpUrl().newBuilder()
            .addQueryParameter("query", query)
            .addQueryParameter("language", "zh-CN")
            .apply {
                if (year != null) addQueryParameter("first_air_date_year", year.toString())
                if (!isBearerToken(key)) addQueryParameter("api_key", key)
            }
            .build()

        val searchResp = executeGet<TmdbSearchTvResponse>(searchUrl.toString(), key) ?: return null
        val hit = searchResp.results.firstOrNull() ?: return null

        val detailUrl = "$BASE_URL/tv/${hit.id}".toHttpUrl().newBuilder()
            .addQueryParameter("language", "zh-CN")
            .addQueryParameter("append_to_response", "external_ids,credits")
            .apply {
                if (!isBearerToken(key)) addQueryParameter("api_key", key)
            }
            .build()

        val detail = executeGet<TmdbTvDetailResponse>(detailUrl.toString(), key)
        val posterPath = detail?.posterPath ?: hit.posterPath
        val backdropPath = detail?.backdropPath ?: hit.backdropPath
        val firstAirDate = detail?.firstAirDate ?: hit.firstAirDate

        return ScrapedMetadata(
            tmdbId = hit.id,
            imdbId = detail?.externalIds?.imdbId,
            title = (detail?.name ?: hit.name).ifBlank { query },
            originalTitle = detail?.originalName ?: hit.originalName,
            overview = (detail?.overview?.takeIf { it.isNotBlank() } ?: hit.overview).ifBlank { "暂无剧集简介" },
            posterUrl = posterPath?.let { "$IMAGE_POSTER_BASE$it" },
            backdropUrl = backdropPath?.let { "$IMAGE_BACKDROP_BASE$it" },
            year = firstAirDate?.take(4)?.toIntOrNull(),
            rating = detail?.voteAverage ?: hit.voteAverage,
            runtimeMinutes = detail?.episodeRunTime?.firstOrNull(),
            genres = detail?.genres?.map { it.name }.orEmpty(),
            credits = detail?.credits?.summary(),
            isTvShow = true
        )
    }

    private inline fun <reified T> executeGet(url: String, key: String): T? {
        val request = Request.Builder().url(url).header("Accept", "application/json")
        if (isBearerToken(key)) request.header("Authorization", "Bearer $key")
        return okHttpClient.newCall(request.build()).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) throw IOException("TMDB HTTP ${response.code}")
            val body = response.body?.string() ?: return null
            json.decodeFromString<T>(body)
        }
    }

    private fun isBearerToken(key: String): Boolean {
        return key.startsWith("eyJ") || key.length > 64
    }

    companion object {
        private const val BASE_URL = "https://api.themoviedb.org/3"
        private const val IMAGE_POSTER_BASE = "https://image.tmdb.org/t/p/w500"
        private const val IMAGE_BACKDROP_BASE = "https://image.tmdb.org/t/p/w1280"
    }
}

@Serializable
private data class TmdbSearchMovieResponse(
    val results: List<TmdbMovieHit> = emptyList()
)

@Serializable
private data class TmdbMovieHit(
    val id: Int,
    val title: String = "",
    @SerialName("original_title") val originalTitle: String? = null,
    val overview: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0
)

@Serializable
private data class TmdbMovieDetailResponse(
    val id: Int,
    val title: String = "",
    @SerialName("original_title") val originalTitle: String? = null,
    val overview: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("belongs_to_collection") val collection: TmdbCollection? = null,
    val runtime: Int? = null,
    @SerialName("imdb_id") val imdbId: String? = null,
    val genres: List<TmdbGenre> = emptyList(),
    val credits: TmdbCredits? = null,
    @SerialName("external_ids") val externalIds: TmdbExternalIds? = null
)

@Serializable
private data class TmdbSearchTvResponse(
    val results: List<TmdbTvHit> = emptyList()
)

@Serializable
private data class TmdbTvHit(
    val id: Int,
    val name: String = "",
    @SerialName("original_name") val originalName: String? = null,
    val overview: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0
)

@Serializable
private data class TmdbTvDetailResponse(
    val id: Int,
    val name: String = "",
    @SerialName("original_name") val originalName: String? = null,
    val overview: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    val genres: List<TmdbGenre> = emptyList(),
    val credits: TmdbCredits? = null,
    @SerialName("external_ids") val externalIds: TmdbExternalIds? = null
)

@Serializable
private data class TmdbGenre(
    val id: Int = 0,
    val name: String = ""
)

@Serializable
private data class TmdbExternalIds(
    @SerialName("imdb_id") val imdbId: String? = null
)


@Serializable
private data class TmdbCollection(val name: String? = null)

@Serializable
private data class TmdbPerson(val name: String = "", val job: String? = null)

@Serializable
private data class TmdbCredits(
    val cast: List<TmdbPerson> = emptyList(),
    val crew: List<TmdbPerson> = emptyList()
) {
    fun summary(): String? = buildList {
        val directors = crew.filter { it.job == "Director" }.map { it.name }.take(2)
        if (directors.isNotEmpty()) add("导演  " + directors.joinToString(" / "))
        if (cast.isNotEmpty()) add("主演  " + cast.take(5).joinToString(" / ") { it.name })
    }.joinToString("    ").ifBlank { null }
}
