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

data class DoubanScrapedInfo(
    val doubanId: String,
    val title: String,
    val originalTitle: String? = null,
    val year: Int? = null,
    val doubanRating: Double = 0.0,
    val doubanVotes: Int = 0,
    val overview: String = "",
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val runtimeMinutes: Int? = null,
    val genres: List<String> = emptyList(),
    val cast: List<CastMemberInfo> = emptyList(),
    val isTvShow: Boolean = false
)

data class ManualMetadataCandidate(
    val source: String,
    val externalId: String,
    val title: String,
    val subtitle: String,
    val year: Int?,
    val posterUrl: String?,
    val rating: Double,
    val isTvShow: Boolean
)

/**
 * Zero-API-key Douban metadata & rating client fetching:
 * - Douban score & vote count
 * - High-res Chinese poster cover
 * - 16:9 stage photo / fanart home backdrop
 * - Plot summary, genres, runtime, and director/actor portraits
 */
class DoubanScraperClient(
    private val okHttpClient: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    suspend fun scrapeByParsedFilename(parsed: ParsedMediaFilename): DoubanScrapedInfo? =
        withContext(Dispatchers.IO) {
            val queries = buildCandidateQueries(parsed.cleanTitle)
            for (q in queries) {
                val hit = findBestSuggestMatch(q, parsed.year, parsed.isTvShow)
                if (hit != null) {
                    fetchFullSubject(hit.id, hit)?.let { return@withContext it }
                }
            }
            null
        }

    suspend fun searchCandidates(query: String): List<ManualMetadataCandidate> =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isEmpty()) return@withContext emptyList()
            val suggests = fetchSubjectSuggests(clean)
            suggests.map { item ->
                ManualMetadataCandidate(
                    source = "豆瓣",
                    externalId = item.id,
                    title = item.title,
                    subtitle = item.subTitle.orEmpty(),
                    year = item.year?.toIntOrNull(),
                    posterUrl = upgradeDoubanPosterUrl(item.img),
                    rating = 0.0,
                    isTvShow = item.type.equals("tv", ignoreCase = true) || !item.episode.isNullOrBlank()
                )
            }
        }

    suspend fun fetchFullSubject(
        doubanId: String,
        suggestHint: DoubanSuggestItem? = null
    ): DoubanScrapedInfo? = withContext(Dispatchers.IO) {
        if (doubanId.isBlank()) return@withContext null

        // 1. Try Douban Rexxar mobile detail endpoint (richest JSON: intro, rating, cast avatars, cover)
        val rexxar = fetchRexxarDetail(doubanId, isTvHint = suggestHint?.type == "tv")
        // 2. Try subject_abstract as fast reliable supplement/fallback
        val abstractInfo = fetchSubjectAbstract(doubanId)?.subject
        // 3. Fetch 16:9 stage photo for Infuse home fanart backdrop
        val stageBackdrop = fetchStageBackdropUrl(doubanId, isTv = rexxar?.isTv ?: abstractInfo?.isTv ?: false)

        if (rexxar == null && abstractInfo == null && suggestHint == null) {
            return@withContext null
        }

        val ratingVal = rexxar?.rating?.value?.takeIf { it > 0.0 }
            ?: abstractInfo?.rate?.toDoubleOrNull()?.takeIf { it > 0.0 }
            ?: 0.0
        val voteCount = rexxar?.rating?.count ?: 0

        val rawPoster = rexxar?.pic?.large
            ?: rexxar?.coverUrl
            ?: suggestHint?.img
        val posterUrl = upgradeDoubanPosterUrl(rawPoster)

        val backdropUrl = stageBackdrop
            ?: rexxar?.pic?.large?.let { upgradeDoubanPosterUrl(it) }
            ?: posterUrl

        val castList = buildList {
            if (rexxar != null && (rexxar.directors.isNotEmpty() || rexxar.actors.isNotEmpty())) {
                rexxar.directors.take(2).forEach { dir ->
                    if (dir.name.isNotBlank()) {
                        add(
                            CastMemberInfo(
                                name = dir.name,
                                role = "导演",
                                avatarUrl = dir.avatar?.normal ?: dir.coverUrl
                            )
                        )
                    }
                }
                rexxar.actors.take(10).forEach { act ->
                    if (act.name.isNotBlank()) {
                        add(
                            CastMemberInfo(
                                name = act.name,
                                role = act.roles.firstOrNull()?.takeIf { it.isNotBlank() }
                                    ?: act.character.orEmpty().ifBlank { "主演" },
                                avatarUrl = act.avatar?.normal ?: act.coverUrl
                            )
                        )
                    }
                }
            } else if (abstractInfo != null) {
                abstractInfo.directors.take(2).forEach { name ->
                    add(CastMemberInfo(name = name, role = "导演"))
                }
                abstractInfo.actors.take(8).forEach { name ->
                    add(CastMemberInfo(name = name, role = "主演"))
                }
            }
        }

        val overview = rexxar?.intro?.trim()?.takeIf { it.isNotBlank() }
            ?: abstractInfo?.shortComment?.content?.trim()?.takeIf { it.isNotBlank() }
                ?.let { "豆瓣短评：$it" }
            ?: ""

        val runtimeMin = parseMinutes(rexxar?.durations?.firstOrNull() ?: abstractInfo?.duration)
        val parsedYear = rexxar?.year?.toIntOrNull()
            ?: abstractInfo?.releaseYear?.toIntOrNull()
            ?: suggestHint?.year?.toIntOrNull()

        val cleanTitle = (rexxar?.title ?: abstractInfo?.title ?: suggestHint?.title.orEmpty())
            .substringBefore(" ")
            .ifBlank { rexxar?.title ?: suggestHint?.title ?: "未知影片" }

        DoubanScrapedInfo(
            doubanId = doubanId,
            title = rexxar?.title?.ifBlank { cleanTitle } ?: cleanTitle,
            originalTitle = rexxar?.originalTitle?.takeIf { it.isNotBlank() }
                ?: suggestHint?.subTitle?.takeIf { it.isNotBlank() },
            year = parsedYear,
            doubanRating = ratingVal,
            doubanVotes = voteCount,
            overview = overview,
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            runtimeMinutes = runtimeMin,
            genres = rexxar?.genres?.ifEmpty { abstractInfo?.types.orEmpty() } ?: abstractInfo?.types.orEmpty(),
            cast = castList,
            isTvShow = rexxar?.isTv ?: abstractInfo?.isTv ?: (suggestHint?.type == "tv")
        )
    }

    private fun findBestSuggestMatch(
        query: String,
        targetYear: Int?,
        isTvHint: Boolean
    ): DoubanSuggestItem? {
        val list = fetchSubjectSuggests(query)
        if (list.isEmpty()) return null

        return list.maxByOrNull { item ->
            var score = 0
            val qLower = query.lowercase()
            val tLower = item.title.lowercase()
            val subLower = item.subTitle.orEmpty().lowercase()

            if (tLower == qLower || subLower == qLower) score += 100
            else if (tLower.contains(qLower) || qLower.contains(tLower)) score += 65
            else if (subLower.isNotBlank() && (subLower.contains(qLower) || qLower.contains(subLower))) score += 60

            val itemYear = item.year?.toIntOrNull()
            if (targetYear != null && itemYear != null) {
                if (itemYear == targetYear) score += 50
                else if (kotlin.math.abs(itemYear - targetYear) <= 1) score += 20
                else score -= 25
            }

            val itemIsTv = item.type == "tv" || !item.episode.isNullOrBlank()
            if (isTvHint == itemIsTv) score += 20
            score
        }
    }

    private fun fetchSubjectSuggests(query: String): List<DoubanSuggestItem> {
        return runCatching {
            val url = "https://movie.douban.com/j/subject_suggest".toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .build()
            val req = Request.Builder()
                .url(url)
                .header("Referer", "https://movie.douban.com/")
                .header("User-Agent", DESKTOP_UA)
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                if (!body.trimStart().startsWith("[")) return emptyList()
                json.decodeFromString<List<DoubanSuggestItem>>(body)
                    .filter { it.id.isNotBlank() }
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchSubjectAbstract(doubanId: String): DoubanAbstractEnvelope? {
        return runCatching {
            val url = "https://movie.douban.com/j/subject_abstract".toHttpUrl().newBuilder()
                .addQueryParameter("subject_id", doubanId)
                .build()
            val req = Request.Builder()
                .url(url)
                .header("Referer", "https://movie.douban.com/subject/$doubanId/")
                .header("User-Agent", DESKTOP_UA)
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                json.decodeFromString<DoubanAbstractEnvelope>(resp.body?.string().orEmpty())
            }
        }.getOrNull()
    }

    private fun fetchRexxarDetail(doubanId: String, isTvHint: Boolean): DoubanRexxarSubject? {
        val paths = if (isTvHint) listOf("tv", "movie") else listOf("movie", "tv")
        for (kind in paths) {
            val hit = runCatching {
                val url = "https://m.douban.com/rexxar/api/v2/$kind/$doubanId"
                val req = Request.Builder()
                    .url(url)
                    .header("Referer", "https://m.douban.com/movie/subject/$doubanId/")
                    .header("User-Agent", MOBILE_UA)
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    json.decodeFromString<DoubanRexxarSubject>(resp.body?.string().orEmpty())
                }
            }.getOrNull()
            if (hit != null && hit.title.isNotBlank()) return hit
        }
        return null
    }

    private fun fetchStageBackdropUrl(doubanId: String, isTv: Boolean): String? {
        val kind = if (isTv) "tv" else "movie"
        return runCatching {
            val url = "https://m.douban.com/rexxar/api/v2/$kind/$doubanId/photos?count=6"
            val req = Request.Builder()
                .url(url)
                .header("Referer", "https://m.douban.com/movie/subject/$doubanId/")
                .header("User-Agent", MOBILE_UA)
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val parsed = json.decodeFromString<DoubanPhotosResponse>(resp.body?.string().orEmpty())
                // Prefer wide landscape stage stills (width > height) for 16:9 TV fanart backdrop
                val landscape = parsed.photos.firstOrNull { photo ->
                    val img = photo.image?.large ?: photo.image?.normal
                    img != null && img.width > img.height && !img.url.isNullOrBlank()
                } ?: parsed.photos.firstOrNull()
                landscape?.image?.large?.url ?: landscape?.image?.normal?.url
            }
        }.getOrNull()
    }

    private fun buildCandidateQueries(cleanTitle: String): List<String> {
        val list = mutableListOf(cleanTitle)
        val cjk = Regex("""[\u4e00-\u9fff0-9：:·\s]{2,}""").find(cleanTitle)?.value?.trim()
        val latin = Regex("""[A-Za-z][A-Za-z0-9'&:\-\s]{2,}""").find(cleanTitle)?.value?.trim()
        if (!cjk.isNullOrBlank() && cjk != cleanTitle) list += cjk
        if (!latin.isNullOrBlank() && latin != cleanTitle) list += latin
        return list.distinct()
    }

    private fun parseMinutes(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        return Regex("""(\d{1,3})\s*(?:分钟|min)""").find(raw)?.groupValues?.get(1)?.toIntOrNull()
    }

    companion object {
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        private const val MOBILE_UA =
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_4 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4 Mobile/15E148 Safari/604.1"

        fun upgradeDoubanPosterUrl(rawUrl: String?): String? {
            if (rawUrl.isNullOrBlank()) return null
            return rawUrl
                .replace("/s_ratio_poster/", "/l_ratio_poster/")
                .replace("/img1.doubanio.com/", "/img2.doubanio.com/")
        }
    }
}

@Serializable
data class DoubanSuggestItem(
    val id: String = "",
    val title: String = "",
    @SerialName("sub_title") val subTitle: String? = null,
    val img: String? = null,
    val year: String? = null,
    val type: String? = null,
    val episode: String? = null
)

@Serializable
private data class DoubanAbstractEnvelope(
    val r: Int = 0,
    val subject: DoubanAbstractSubject? = null
)

@Serializable
private data class DoubanAbstractSubject(
    val id: String = "",
    val title: String = "",
    val rate: String? = null,
    val duration: String? = null,
    @SerialName("release_year") val releaseYear: String? = null,
    val directors: List<String> = emptyList(),
    val actors: List<String> = emptyList(),
    val types: List<String> = emptyList(),
    @SerialName("is_tv") val isTv: Boolean = false,
    @SerialName("short_comment") val shortComment: DoubanShortComment? = null
)

@Serializable
private data class DoubanShortComment(
    val content: String? = null
)

@Serializable
private data class DoubanRexxarSubject(
    val id: String = "",
    val title: String = "",
    @SerialName("original_title") val originalTitle: String? = null,
    val year: String? = null,
    val intro: String? = null,
    @SerialName("is_tv") val isTv: Boolean = false,
    val genres: List<String> = emptyList(),
    val durations: List<String> = emptyList(),
    val rating: DoubanRexxarRating? = null,
    val pic: DoubanRexxarPic? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
    val directors: List<DoubanRexxarPerson> = emptyList(),
    val actors: List<DoubanRexxarPerson> = emptyList()
)

@Serializable
private data class DoubanRexxarRating(
    val value: Double = 0.0,
    val count: Int = 0
)

@Serializable
private data class DoubanRexxarPic(
    val large: String? = null,
    val normal: String? = null
)

@Serializable
private data class DoubanRexxarPerson(
    val name: String = "",
    val roles: List<String> = emptyList(),
    val character: String? = null,
    val avatar: DoubanRexxarPic? = null,
    @SerialName("cover_url") val coverUrl: String? = null
)

@Serializable
private data class DoubanPhotosResponse(
    val photos: List<DoubanPhotoEntry> = emptyList()
)

@Serializable
private data class DoubanPhotoEntry(
    val image: DoubanPhotoSizes? = null
)

@Serializable
private data class DoubanPhotoSizes(
    val large: DoubanPhotoImage? = null,
    val normal: DoubanPhotoImage? = null
)

@Serializable
private data class DoubanPhotoImage(
    val url: String? = null,
    val width: Int = 0,
    val height: Int = 0
)
