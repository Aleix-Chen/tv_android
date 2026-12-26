package com.aleix.tvfornas.data.metadata

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap

/**
 * Automatic Multi-Source Metadata Scraper that works OUT-OF-THE-BOX with ZERO API keys:
 * 1. Douban (豆瓣评分, 评价人数, 中文海报, 16:9 剧照背景图, 导演与演员头像, 中文简介)
 * 2. TMDB (optional v3/v4 key: 4K 16:9 Fanart Backdrops, Movie Collections, per-episode stills & titles)
 * 3. Apple iTunes / TVMaze zero-key fallback for international titles when TMDB key is absent
 */
class AutoMetadataScraper(
    private val doubanClient: DoubanScraperClient,
    private val tmdbClient: TmdbApiClient,
    private val okHttpClient: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    // Series-level cache so 24 episodes of the same TV show only scrape Douban once!
    private val seriesDoubanCache = ConcurrentHashMap<String, DoubanScrapedInfo>()

    suspend fun scrape(
        parsed: ParsedMediaFilename,
        tmdbApiKey: String
    ): ScrapedMetadata? = coroutineScope {
        val seriesCacheKey = "${parsed.cleanTitle.lowercase()}_${parsed.year ?: ""}_${parsed.isTvShow}"

        val doubanDeferred = async {
            seriesDoubanCache[seriesCacheKey] ?: doubanClient.scrapeByParsedFilename(parsed)?.also {
                if (parsed.isTvShow) {
                    seriesDoubanCache[seriesCacheKey] = it
                }
            }
        }
        val tmdbDeferred = async {
            if (tmdbApiKey.isNotBlank()) {
                tmdbClient.scrapeForParsedFile(parsed, tmdbApiKey)
            } else {
                null
            }
        }

        val douban = doubanDeferred.await()
        val tmdb = tmdbDeferred.await()

        // If neither Douban nor TMDB matched, try Apple iTunes zero-key artwork fallback
        val itunesFallback = if (douban == null && tmdb == null && !parsed.isTvShow) {
            fetchItunesFallback(parsed.cleanTitle)
        } else {
            null
        }

        if (douban == null && tmdb == null && itunesFallback == null) {
            return@coroutineScope null
        }

        val resolvedTitle = douban?.title?.takeIf { it.isNotBlank() }
            ?: tmdb?.title?.takeIf { it.isNotBlank() }
            ?: itunesFallback?.trackName?.takeIf { it.isNotBlank() }
            ?: parsed.cleanTitle

        val resolvedCollection = tmdb?.collectionName
            ?: inferFranchiseCollectionName(resolvedTitle)

        ScrapedMetadata(
            tmdbId = tmdb?.tmdbId,
            imdbId = tmdb?.imdbId,
            doubanId = douban?.doubanId,
            title = resolvedTitle,
            originalTitle = douban?.originalTitle ?: tmdb?.originalTitle,
            overview = tmdb?.overview?.takeIf { it.isNotBlank() }
                ?: douban?.overview?.takeIf { it.isNotBlank() }
                ?: itunesFallback?.longDescription?.takeIf { it.isNotBlank() }
                ?: "已自动关联影片信息",
            // Prefer TMDB crisp poster or Douban Chinese poster
            posterUrl = tmdb?.posterUrl ?: douban?.posterUrl ?: itunesFallback?.highResPoster,
            // Prefer TMDB 16:9 4K fanart backdrop, then Douban 16:9 stage photo, then poster
            backdropUrl = tmdb?.backdropUrl ?: douban?.backdropUrl ?: tmdb?.posterUrl ?: douban?.posterUrl ?: itunesFallback?.highResPoster,
            year = douban?.year ?: tmdb?.year ?: parsed.year,
            rating = tmdb?.rating ?: 0.0,
            doubanRating = douban?.doubanRating ?: 0.0,
            doubanVotes = douban?.doubanVotes ?: 0,
            runtimeMinutes = tmdb?.runtimeMinutes ?: douban?.runtimeMinutes,
            genres = (douban?.genres.orEmpty() + tmdb?.genres.orEmpty()).distinct().take(4),
            cast = if (!douban?.cast.isNullOrEmpty()) douban!!.cast else tmdb?.cast.orEmpty(),
            collectionName = resolvedCollection,
            isTvShow = parsed.isTvShow || (tmdb?.isTvShow == true) || (douban?.isTvShow == true),
            episodeTitle = tmdb?.episodeTitle,
            episodeOverview = tmdb?.episodeOverview,
            episodeStillUrl = tmdb?.episodeStillUrl
        )
    }

    suspend fun scrapeByDoubanId(doubanId: String): ScrapedMetadata? {
        val douban = doubanClient.fetchFullSubject(doubanId) ?: return null
        return ScrapedMetadata(
            doubanId = douban.doubanId,
            title = douban.title,
            originalTitle = douban.originalTitle,
            overview = douban.overview.ifBlank { "来自豆瓣条目 #${douban.doubanId}" },
            posterUrl = douban.posterUrl,
            backdropUrl = douban.backdropUrl ?: douban.posterUrl,
            year = douban.year,
            doubanRating = douban.doubanRating,
            doubanVotes = douban.doubanVotes,
            runtimeMinutes = douban.runtimeMinutes,
            genres = douban.genres,
            cast = douban.cast,
            collectionName = inferFranchiseCollectionName(douban.title),
            isTvShow = douban.isTvShow
        )
    }

    private suspend fun fetchItunesFallback(query: String): ItunesMovieTrack? =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "https://itunes.apple.com/search".toHttpUrl().newBuilder()
                    .addQueryParameter("term", query)
                    .addQueryParameter("country", "TW")
                    .addQueryParameter("media", "movie")
                    .addQueryParameter("limit", "1")
                    .build()
                val req = Request.Builder().url(url).build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    val parsed = json.decodeFromString<ItunesSearchResponse>(resp.body?.string().orEmpty())
                    parsed.results.firstOrNull()
                }
            }.getOrNull()
        }

    companion object {
        private val SEQUEL_SUFFIX_REGEX = Regex(
            """(?:\s*[2-9ⅡⅢⅣⅤ二三四五]|\s*(?:第[一二三四五六七八九十0-9]+部|Part\s*(?:Two|Three|Four|[2-9]|II|III|IV))|[:：]\s*.+)$""",
            RegexOption.IGNORE_CASE
        )

        /**
         * Infers franchise collection name (e.g. "流浪地球2" -> "流浪地球 系列") when no TMDB collection is set.
         */
        fun inferFranchiseCollectionName(title: String): String? {
            val trimmed = title.trim()
            val match = Regex("""^([\u4e00-\u9fffA-Za-z]{2,14}?)(?:\s*(?:[2-9]|II|III|IV)|[:：].+|\s+Part\s+(?:Two|Three|[2-9]))$""", RegexOption.IGNORE_CASE)
                .matchEntire(trimmed)
            val base = match?.groupValues?.get(1)?.trim()
            return if (!base.isNullOrBlank() && base.length >= 2) {
                "$base 合集"
            } else {
                null
            }
        }
    }
}

@Serializable
private data class ItunesSearchResponse(
    val results: List<ItunesMovieTrack> = emptyList()
)

@Serializable
private data class ItunesMovieTrack(
    val trackName: String? = null,
    val artworkUrl100: String? = null,
    val longDescription: String? = null
) {
    val highResPoster: String?
        get() = artworkUrl100?.replace("100x100bb", "600x900bb")
}
