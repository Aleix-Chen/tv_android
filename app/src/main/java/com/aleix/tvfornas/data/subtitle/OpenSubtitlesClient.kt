package com.aleix.tvfornas.data.subtitle

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Client for OpenSubtitles REST API v1 (https://api.opensubtitles.com/api/v1)
 * supporting 64-bit moviehash exact frame sync matching, IMDb/TMDB ID lookup, and query search.
 */
class OpenSubtitlesClient(
    private val okHttpClient: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    suspend fun search(
        apiKey: String,
        query: String,
        imdbId: String? = null,
        tmdbId: Int? = null,
        movieHash: String? = null,
        season: Int? = null,
        episode: Int? = null,
        languages: String = "zh-cn,zh-tw,ze,en"
    ): Result<List<OnlineSubtitleCandidate>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = apiKey.trim()
            require(cleanKey.isNotEmpty()) { "未配置 OpenSubtitles API Key" }

            val urlBuilder = "$BASE_URL/subtitles".toHttpUrl().newBuilder()
                .addQueryParameter("languages", languages)

            if (!movieHash.isNullOrBlank()) {
                urlBuilder.addQueryParameter("moviehash", movieHash)
            }
            if (!imdbId.isNullOrBlank()) {
                val numericImdb = imdbId.removePrefix("tt").trimStart('0').ifEmpty { imdbId }
                urlBuilder.addQueryParameter("imdb_id", numericImdb)
            } else if (tmdbId != null && tmdbId > 0) {
                urlBuilder.addQueryParameter("tmdb_id", tmdbId.toString())
            }
            if (query.isNotBlank()) {
                urlBuilder.addQueryParameter("query", query)
            }
            if (season != null) {
                urlBuilder.addQueryParameter("season_number", season.toString())
            }
            if (episode != null) {
                urlBuilder.addQueryParameter("episode_number", episode.toString())
            }

            val req = Request.Builder()
                .url(urlBuilder.build())
                .header("Api-Key", cleanKey)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()

            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("OpenSubtitles 搜索失败 (HTTP ${resp.code})")
                }
                val parsed = json.decodeFromString<OpenSubSearchResponse>(resp.body?.string().orEmpty())
                parsed.data.mapNotNull { item ->
                    val attr = item.attributes ?: return@mapNotNull null
                    val fileObj = attr.files.firstOrNull() ?: return@mapNotNull null
                    if (fileObj.fileId <= 0L) return@mapNotNull null

                    val fileName = fileObj.fileName?.takeIf { it.isNotBlank() }
                        ?: attr.release?.takeIf { it.isNotBlank() }
                        ?: "opensub_${fileObj.fileId}.srt"

                    OnlineSubtitleCandidate(
                        id = "os_${fileObj.fileId}",
                        provider = SubtitleSourceProvider.OPENSUBTITLES,
                        title = attr.release?.takeIf { it.isNotBlank() } ?: fileName,
                        languageLabel = formatOpenSubLang(attr.language),
                        format = fileName.substringAfterLast('.', "SRT").uppercase(),
                        downloadCount = attr.downloadCount,
                        isHashMatched = attr.moviehashMatch,
                        downloadTokenOrUrl = fileObj.fileId.toString(),
                        fileNameHint = if (fileName.contains('.')) fileName else "$fileName.srt"
                    )
                }.sortedWith(
                    compareByDescending<OnlineSubtitleCandidate> { it.isHashMatched }
                        .thenByDescending { it.languageLabel.contains("中文") || it.languageLabel.contains("双语") }
                        .thenByDescending { it.downloadCount }
                )
            }
        }
    }

    suspend fun downloadSubtitleBytes(
        apiKey: String,
        fileId: String
    ): Result<Pair<ByteArray, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = """{"file_id":${fileId.toLong()}}"""
                .toRequestBody("application/json; charset=utf-8".toMediaType())

            val postReq = Request.Builder()
                .url("$BASE_URL/download")
                .post(payload)
                .header("Api-Key", apiKey.trim())
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()

            val linkInfo = okHttpClient.newCall(postReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("OpenSubtitles 请求下载链接失败 (HTTP ${resp.code})")
                }
                json.decodeFromString<OpenSubDownloadResponse>(resp.body?.string().orEmpty())
            }

            val dlLink = linkInfo.link ?: throw IllegalStateException("OpenSubtitles 未返回下载链接")
            val dlReq = Request.Builder()
                .url(dlLink)
                .header("User-Agent", USER_AGENT)
                .build()

            okHttpClient.newCall(dlReq).execute().use { dlResp ->
                if (!dlResp.isSuccessful) {
                    throw IllegalStateException("下载 OpenSubtitles 字幕失败 (HTTP ${dlResp.code})")
                }
                val bytes = dlResp.body?.bytes() ?: throw IllegalStateException("下载的字幕内容为空")
                bytes to (linkInfo.fileName ?: "$fileId.srt")
            }
        }
    }

    private fun formatOpenSubLang(code: String?): String {
        return when (code?.lowercase()) {
            "zh-cn", "zh" -> "简体中文"
            "zh-tw" -> "繁体中文"
            "ze" -> "中英双语"
            "en" -> "English"
            else -> code ?: "未知语言"
        }
    }

    companion object {
        private const val BASE_URL = "https://api.opensubtitles.com/api/v1"
        private const val USER_AGENT = "tv_for_nas v0.1.0"
    }
}

@Serializable
private data class OpenSubSearchResponse(
    val data: List<OpenSubDataItem> = emptyList()
)

@Serializable
private data class OpenSubDataItem(
    val id: String = "",
    val attributes: OpenSubAttributes? = null
)

@Serializable
private data class OpenSubAttributes(
    val language: String? = null,
    @SerialName("download_count") val downloadCount: Int = 0,
    @SerialName("moviehash_match") val moviehashMatch: Boolean = false,
    val release: String? = null,
    val files: List<OpenSubFileObj> = emptyList()
)

@Serializable
private data class OpenSubFileObj(
    @SerialName("file_id") val fileId: Long = 0L,
    @SerialName("file_name") val fileName: String? = null
)

@Serializable
private data class OpenSubDownloadResponse(
    val link: String? = null,
    @SerialName("file_name") val fileName: String? = null
)
