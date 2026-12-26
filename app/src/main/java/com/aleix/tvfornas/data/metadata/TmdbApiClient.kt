package com.aleix.tvfornas.data.metadata

import com.aleix.tvfornas.data.local.CastMemberInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap

data class ScrapedMetadata(
    val tmdbId: Int? = null,
    val imdbId: String? = null,
    val doubanId: String? = null,
    val title: String,
    val originalTitle: String? = null,
    val overview: String,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val year: Int? = null,
    val rating: Double = 0.0,
    val doubanRating: Double = 0.0,
    val doubanVotes: Int = 0,
    val runtimeMinutes: Int? = null,
    val genres: List<String> = emptyList(),
    val cast: List<CastMemberInfo> = emptyList(),
    val collectionName: String? = null,
    val isTvShow: Boolean = false,
    val episodeTitle: String? = null,
    val episodeOverview: String? = null,
    val episodeStillUrl: String? = null
)

/**
 * TMDB REST API v3 metadata client supporting v3 API Keys and v4 JWT Read Access Tokens,
 * now enriched with Cast & Crew portraits, Movie Collections, and cached TV Season/Episode stills.
 */
class TmdbApiClient(
    private val okHttpClient: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val seasonCache = ConcurrentHashMap<String, TmdbSeasonDetailResponse>()

    suspend fun scrapeForParsedFile(
        parsed: ParsedMediaFilename,
        apiKeyOrBearer: String
    ): ScrapedMetadata? = withContext(Dispatchers.IO) {
        val cleanKey = apiKeyOrBearer.trim()
        if (cleanKey.isEmpty()) return@withContext null

        val queriesToTry = buildCandidateQueries(parsed.cleanTitle)
        for (query in queriesToTry) {
            val result = if (parsed.isTvShow) {
                searchTv(query, parsed.year, parsed.season, parsed.episode, cleanKey)
            } else {
                searchMovie(query, parsed.year, cleanKey)
                    ?: searchMovie(query, null, cleanKey)
            }
            if (result != null) return@withContext result
        }
        null
    }

    private fun buildCandidateQueries(cleanTitle: String): List<String> {
        val candidates = mutableListOf(cleanTitle)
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
            overview = (detail?.overview?.takeIf { it.isNotBlank() } ?: hit.overview).ifBlank { "" },
            posterUrl = posterPath?.let { "$IMAGE_POSTER_BASE$it" },
            backdropUrl = backdropPath?.let { "$IMAGE_BACKDROP_BASE$it" },
            year = releaseDate?.take(4)?.toIntOrNull(),
            rating = detail?.voteAverage ?: hit.voteAverage,
            runtimeMinutes = detail?.runtime?.takeIf { it > 0 },
            genres = detail?.genres?.map { it.name }.orEmpty(),
            cast = extractCast(detail?.credits),
            collectionName = detail?.belongsToCollection?.name?.takeIf { it.isNotBlank() },
            isTvShow = false
        )
    }

    private fun searchTv(
        query: String,
        year: Int?,
        seasonNum: Int?,
        episodeNum: Int?,
        key: String
    ): ScrapedMetadata? {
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

        val epInfo = if (seasonNum != null && episodeNum != null) {
            fetchEpisodeDetail(hit.id, seasonNum, episodeNum, key)
        } else {
            null
        }

        return ScrapedMetadata(
            tmdbId = hit.id,
            imdbId = detail?.externalIds?.imdbId,
            title = (detail?.name ?: hit.name).ifBlank { query },
            originalTitle = detail?.originalName ?: hit.originalName,
            overview = (detail?.overview?.takeIf { it.isNotBlank() } ?: hit.overview).ifBlank { "" },
            posterUrl = posterPath?.let { "$IMAGE_POSTER_BASE$it" },
            backdropUrl = backdropPath?.let { "$IMAGE_BACKDROP_BASE$it" },
            year = firstAirDate?.take(4)?.toIntOrNull(),
            rating = detail?.voteAverage ?: hit.voteAverage,
            runtimeMinutes = epInfo?.runtime?.takeIf { it > 0 } ?: detail?.episodeRunTime?.firstOrNull(),
            genres = detail?.genres?.map { it.name }.orEmpty(),
            cast = extractCast(detail?.credits),
            isTvShow = true,
            episodeTitle = epInfo?.name?.takeIf { it.isNotBlank() },
            episodeOverview = epInfo?.overview?.takeIf { it.isNotBlank() },
            episodeStillUrl = epInfo?.stillPath?.let { "$IMAGE_POSTER_BASE$it" }
        )
    }

    private fun fetchEpisodeDetail(
        tvId: Int,
        seasonNumber: Int,
        episodeNumber: Int,
        key: String
    ): TmdbEpisodeItem? {
        val cacheKey = "${tvId}_s$seasonNumber"
        val seasonResp = seasonCache[cacheKey] ?: run {
            val url = "$BASE_URL/tv/$tvId/season/$seasonNumber".toHttpUrl().newBuilder()
                .addQueryParameter("language", "zh-CN")
                .apply {
                    if (!isBearerToken(key)) addQueryParameter("api_key", key)
                }
                .build()
            executeGet<TmdbSeasonDetailResponse>(url.toString(), key)?.also {
                seasonCache[cacheKey] = it
            }
        }
        return seasonResp?.episodes?.firstOrNull { it.episodeNumber == episodeNumber }
    }

    private fun extractCast(credits: TmdbCredits?): List<CastMemberInfo> {
        if (credits == null) return emptyList()
        return buildList {
            credits.crew.filter { it.job.equals("Director", ignoreCase = true) }
                .take(2)
                .forEach { dir ->
                    add(
                        CastMemberInfo(
                            name = dir.name,
                            role = "导演",
                            avatarUrl = dir.profilePath?.let { "$IMAGE_AVATAR_BASE$it" }
                        )
                    )
                }
            credits.cast.take(10).forEach { actor ->
                add(
                    CastMemberInfo(
                        name = actor.name,
                        role = actor.character.ifBlank { "主演" },
                        avatarUrl = actor.profilePath?.let { "$IMAGE_AVATAR_BASE$it" }
                    )
                )
            }
        }
    }

    private inline fun <reified T> executeGet(url: String, key: String): T? {
        return runCatching {
            val requestBuilder = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
            if (isBearerToken(key)) {
                requestBuilder.header("Authorization", "Bearer $key")
            }
            okHttpClient.newCall(requestBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                json.decodeFromString<T>(body)
            }
        }.getOrNull()
    }

    private fun isBearerToken(key: String): Boolean {
        return key.startsWith("eyJ") || key.length > 64
    }

    companion object {
        private const val BASE_URL = "https://api.themoviedb.org/3"
        private const val IMAGE_POSTER_BASE = "https://image.tmdb.org/t/p/w500"
        private const val IMAGE_BACKDROP_BASE = "https://image.tmdb.org/t/p/w1280"
        private const val IMAGE_AVATAR_BASE = "https://image.tmdb.org/t/p/w185"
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
private data class TmdbCollectionInfo(
    val id: Int = 0,
    val name: String = ""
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
    val runtime: Int? = null,
    @SerialName("imdb_id") val imdbId: String? = null,
    @SerialName("belongs_to_collection") val belongsToCollection: TmdbCollectionInfo? = null,
    val genres: List<TmdbGenre> = emptyList(),
    @SerialName("external_ids") val externalIds: TmdbExternalIds? = null,
    val credits: TmdbCredits? = null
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
    @SerialName("external_ids") val externalIds: TmdbExternalIds? = null,
    val credits: TmdbCredits? = null
)

@Serializable
private data class TmdbSeasonDetailResponse(
    val episodes: List<TmdbEpisodeItem> = emptyList()
)

@Serializable
private data class TmdbEpisodeItem(
    @SerialName("episode_number") val episodeNumber: Int = 0,
    val name: String = "",
    val overview: String = "",
    val runtime: Int? = null,
    @SerialName("still_path") val stillPath: String? = null
)

@Serializable
private data class TmdbCredits(
    val cast: List<TmdbCastPerson> = emptyList(),
    val crew: List<TmdbCrewPerson> = emptyList()
)

@Serializable
private data class TmdbCastPerson(
    val name: String = "",
    val character: String = "",
    @SerialName("profile_path") val profilePath: String? = null
)

@Serializable
private data class TmdbCrewPerson(
    val name: String = "",
    val job: String = "",
    @SerialName("profile_path") val profilePath: String? = null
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
