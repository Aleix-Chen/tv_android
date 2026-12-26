package com.aleix.tvfornas.data.subtitle

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Client for Assrt (射手网伪站 https://api.assrt.net/v1) Chinese movie & TV subtitle API.
 */
class AssrtSubtitleClient(
    private val okHttpClient: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    suspend fun search(
        query: String,
        token: String
    ): Result<List<OnlineSubtitleCandidate>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanToken = token.trim()
            require(cleanToken.isNotEmpty()) { "未配置射手网 (Assrt) API Token" }

            val url = "$BASE_URL/sub/search".toHttpUrl().newBuilder()
                .addQueryParameter("token", cleanToken)
                .addQueryParameter("q", query.trim())
                .addQueryParameter("cnt", "15")
                .addQueryParameter("pos", "0")
                .build()

            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()

            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Assrt 搜索请求失败 (HTTP ${resp.code})")
                }
                val body = resp.body?.string().orEmpty()
                val parsed = json.decodeFromString<AssrtSearchEnvelope>(body)
                if (parsed.status != 0) {
                    throw IllegalStateException("Assrt 接口返回状态 ${parsed.status}: ${parsed.errmsg ?: "请检查 Token"}")
                }
                parsed.sub?.subs.orEmpty().map { item ->
                    val langDesc = item.lang?.desc?.takeIf { it.isNotBlank() } ?: "中文字幕"
                    val subType = item.subtype?.takeIf { it.isNotBlank() } ?: "ASS/SRT"
                    val displayName = item.nativeName?.takeIf { it.isNotBlank() }
                        ?: item.videoName?.takeIf { it.isNotBlank() }
                        ?: "字幕 #${item.id}"

                    OnlineSubtitleCandidate(
                        id = "assrt_${item.id}",
                        provider = SubtitleSourceProvider.ASSRT,
                        title = displayName,
                        languageLabel = langDesc,
                        format = subType.uppercase(),
                        downloadCount = item.downCount,
                        isHashMatched = false,
                        downloadTokenOrUrl = item.id.toString(),
                        fileNameHint = item.filename?.takeIf { it.isNotBlank() } ?: "${item.id}.zip"
                    )
                }
            }
        }
    }

    suspend fun fetchSubtitleBytes(
        subId: String,
        token: String,
        season: Int?,
        episode: Int?
    ): Result<Pair<ByteArray, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val detailUrl = "$BASE_URL/sub/detail".toHttpUrl().newBuilder()
                .addQueryParameter("token", token.trim())
                .addQueryParameter("id", subId)
                .build()

            val detailReq = Request.Builder()
                .url(detailUrl)
                .header("User-Agent", USER_AGENT)
                .build()

            val detail = okHttpClient.newCall(detailReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("获取 Assrt 字幕详情失败 (HTTP ${resp.code})")
                }
                json.decodeFromString<AssrtDetailEnvelope>(resp.body?.string().orEmpty())
            }

            val subDetail = detail.sub?.subs?.firstOrNull()
                ?: throw IllegalStateException("未找到 Assrt 字幕详情 (#$subId)")

            // Prefer direct single-file URL from filelist matching episode if present; else archive url
            val chosenFileEntry = subDetail.filelist
                .filter { !it.url.isNullOrBlank() }
                .maxByOrNull { entry ->
                    val name = entry.fileName.orEmpty().lowercase()
                    var score = 0
                    if (name.endsWith(".ass") || name.endsWith(".ssa")) score += 20
                    if (name.endsWith(".srt")) score += 15
                    if (name.contains("chs") || name.contains("简") || name.contains("双语")) score += 25
                    if (episode != null) {
                        val ep2 = "%02d".format(episode)
                        val s2e2 = if (season != null) "s%02de%02d".format(season, episode) else "e$ep2"
                        if (name.contains(s2e2) || name.contains("e$ep2")) score += 80
                    }
                    score
                }

            val downloadUrl = chosenFileEntry?.url ?: subDetail.url
                ?: throw IllegalStateException("Assrt 未返回有效的字幕下载地址")
            val nameHint = chosenFileEntry?.fileName ?: subDetail.filename ?: "$subId.srt"

            val downloadReq = Request.Builder()
                .url(downloadUrl)
                .header("User-Agent", USER_AGENT)
                .build()

            okHttpClient.newCall(downloadReq).execute().use { dlResp ->
                if (!dlResp.isSuccessful) {
                    throw IllegalStateException("下载 Assrt 字幕文件失败 (HTTP ${dlResp.code})")
                }
                val bytes = dlResp.body?.bytes() ?: throw IllegalStateException("字幕内容为空")
                bytes to nameHint
            }
        }
    }

    companion object {
        private const val BASE_URL = "https://api.assrt.net/v1"
        private const val USER_AGENT = "tv_for_nas/0.1.0 (Android TV)"
    }
}

@Serializable
private data class AssrtSearchEnvelope(
    val status: Int = -1,
    val errmsg: String? = null,
    val sub: AssrtSubContainer? = null
)

@Serializable
private data class AssrtDetailEnvelope(
    val status: Int = -1,
    val errmsg: String? = null,
    val sub: AssrtDetailContainer? = null
)

@Serializable
private data class AssrtSubContainer(
    val subs: List<AssrtSubItem> = emptyList()
)

@Serializable
private data class AssrtDetailContainer(
    val subs: List<AssrtSubDetailItem> = emptyList()
)

@Serializable
private data class AssrtSubItem(
    val id: Long = 0L,
    @SerialName("native_name") val nativeName: String? = null,
    @SerialName("videoname") val videoName: String? = null,
    val subtype: String? = null,
    val filename: String? = null,
    @SerialName("down_count") val downCount: Int = 0,
    val lang: AssrtLangInfo? = null
)

@Serializable
private data class AssrtLangInfo(
    val desc: String? = null
)

@Serializable
private data class AssrtSubDetailItem(
    val id: Long = 0L,
    val filename: String? = null,
    val url: String? = null,
    val filelist: List<AssrtArchiveFileEntry> = emptyList()
)

@Serializable
private data class AssrtArchiveFileEntry(
    @SerialName("f") val fileName: String? = null,
    val url: String? = null
)
