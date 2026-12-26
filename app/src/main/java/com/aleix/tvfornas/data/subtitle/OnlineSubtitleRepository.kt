package com.aleix.tvfornas.data.subtitle

import android.content.Context
import com.aleix.tvfornas.data.local.MediaItemEntity
import com.aleix.tvfornas.data.metadata.MediaFilenameParser
import com.aleix.tvfornas.data.nas.NasServerConfig
import com.aleix.tvfornas.data.nas.SmbNasClient
import com.aleix.tvfornas.data.nas.SmbUriCodec
import com.aleix.tvfornas.data.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Coordinates concurrent subtitle discovery across:
 * 1. NAS same-folder sidecar subtitles (.ass / .srt / .vtt over SMB)
 * 2. Assrt (射手网) Chinese subtitle search
 * 3. OpenSubtitles REST API v1 (with remote SMB 64-bit moviehash + IMDb/TMDB ID + query)
 */
class OnlineSubtitleRepository(
    private val context: Context,
    private val assrtClient: AssrtSubtitleClient,
    private val openSubtitlesClient: OpenSubtitlesClient,
    private val smbNasClient: SmbNasClient,
    private val serverResolver: suspend (Long) -> NasServerConfig?
) {

    private val cacheDir: File by lazy {
        File(context.filesDir, "subtitles_cache").apply { mkdirs() }
    }

    suspend fun searchAllSources(
        mediaItem: MediaItemEntity,
        customQuery: String,
        settings: AppSettings
    ): SubtitleSearchReport = coroutineScope {
        val effectiveQuery = customQuery.trim().ifBlank {
            MediaFilenameParser.parse(mediaItem.fileName).cleanTitle.ifBlank { mediaItem.title }
        }
        val warnings = mutableListOf<String>()

        // 1. Discover NAS sidecar subtitles in same SMB folder (requires zero API keys!)
        val sidecarDeferred = async {
            discoverSidecarCandidates(mediaItem)
        }

        // 2. Compute remote 64-bit OpenSubtitles hash if playing over SMB and OpenSubtitles key exists
        val movieHashDeferred = async {
            if (settings.openSubtitlesApiKey.isNotBlank()) {
                computeSmbHashIfApplicable(mediaItem)
            } else {
                null
            }
        }

        // 3. Query Assrt
        val assrtDeferred = async {
            if (settings.assrtToken.isBlank()) {
                warnings += "提示：尚未在「设置」中填写射手网 (Assrt) Token，已跳过射手网源"
                emptyList()
            } else {
                val queryWithEp = buildEpisodeAwareQuery(effectiveQuery, mediaItem.season, mediaItem.episode)
                assrtClient.search(queryWithEp, settings.assrtToken)
                    .onFailure { warnings += "射手网搜索异常：${it.message}" }
                    .getOrDefault(emptyList())
            }
        }

        // 4. Query OpenSubtitles
        val openSubDeferred = async {
            if (settings.openSubtitlesApiKey.isBlank()) {
                warnings += "提示：尚未在「设置」中填写 OpenSubtitles API Key，已跳过 OpenSubtitles 源"
                emptyList()
            } else {
                val hash = movieHashDeferred.await()
                openSubtitlesClient.search(
                    apiKey = settings.openSubtitlesApiKey,
                    query = effectiveQuery,
                    imdbId = mediaItem.imdbId,
                    tmdbId = mediaItem.tmdbId,
                    movieHash = hash,
                    season = mediaItem.season,
                    episode = mediaItem.episode
                )
                    .onFailure { warnings += "OpenSubtitles 搜索异常：${it.message}" }
                    .getOrDefault(emptyList())
            }
        }

        val combined = buildList {
            addAll(sidecarDeferred.await())
            addAll(assrtDeferred.await())
            addAll(openSubDeferred.await())
        }

        SubtitleSearchReport(
            results = combined,
            warnings = warnings
        )
    }

    suspend fun downloadAndPrepareSubtitle(
        candidate: OnlineSubtitleCandidate,
        mediaItem: MediaItemEntity,
        settings: AppSettings
    ): Result<DownloadedSubtitle> = withContext(Dispatchers.IO) {
        runCatching {
            val (rawBytes, nameHint) = when (candidate.provider) {
                SubtitleSourceProvider.ASSRT -> {
                    assrtClient.fetchSubtitleBytes(
                        subId = candidate.downloadTokenOrUrl,
                        token = settings.assrtToken,
                        season = mediaItem.season,
                        episode = mediaItem.episode
                    ).getOrThrow()
                }

                SubtitleSourceProvider.OPENSUBTITLES -> {
                    openSubtitlesClient.downloadSubtitleBytes(
                        apiKey = settings.openSubtitlesApiKey,
                        fileId = candidate.downloadTokenOrUrl
                    ).getOrThrow()
                }

                SubtitleSourceProvider.NAS_SIDECAR -> {
                    val parsedSmb = SmbUriCodec.parse(candidate.downloadTokenOrUrl)
                        ?: throw IllegalStateException("无效的 NAS 外挂字幕地址")
                    val config = serverResolver(parsedSmb.serverId)
                        ?: throw IllegalStateException("找不到对应的 NAS 服务器连接")
                    val bytes = smbNasClient.readFileBytes(config, parsedSmb.relativePath).getOrThrow()
                    bytes to candidate.fileNameHint
                }
            }

            val extracted = SubtitleCharsetConverter.extractAndConvertToUtf8(
                rawBytes = rawBytes,
                fileNameHint = nameHint,
                targetSeason = mediaItem.season,
                targetEpisode = mediaItem.episode
            )
            require(extracted.utf8Content.isNotBlank()) { "解析后的字幕内容为空" }

            val safeFileName = "media_${mediaItem.id}_${candidate.id}.${extracted.extension}"
                .replace(Regex("""[^a-zA-Z0-9._\-]"""), "_")
            val targetFile = File(cacheDir, safeFileName)
            targetFile.writeText(extracted.utf8Content, Charsets.UTF_8)

            DownloadedSubtitle(
                localFilePath = targetFile.absolutePath,
                displayTitle = "${candidate.provider.displayName} · ${candidate.title}",
                extension = extracted.extension,
                utf8Content = extracted.utf8Content
            )
        }
    }

    suspend fun loadCachedSubtitleFromPath(path: String): DownloadedSubtitle? = withContext(Dispatchers.IO) {
        val file = File(path)
        if (!file.exists() || !file.isFile) return@withContext null
        val content = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return@withContext null
        if (content.isBlank()) return@withContext null
        val ext = file.extension.ifBlank { "srt" }
        DownloadedSubtitle(
            localFilePath = file.absolutePath,
            displayTitle = file.name,
            extension = ext,
            utf8Content = content
        )
    }

    private suspend fun discoverSidecarCandidates(mediaItem: MediaItemEntity): List<OnlineSubtitleCandidate> {
        val parsed = SmbUriCodec.parse(mediaItem.uri) ?: return emptyList()
        val server = serverResolver(parsed.serverId) ?: return emptyList()
        return smbNasClient.findSidecarSubtitles(server, parsed.relativePath).map { entry ->
            OnlineSubtitleCandidate(
                id = "sidecar_${entry.relativePath.hashCode()}",
                provider = SubtitleSourceProvider.NAS_SIDECAR,
                title = entry.name,
                languageLabel = "NAS 同目录字幕",
                format = entry.extension.uppercase(),
                downloadCount = 0,
                isHashMatched = true,
                downloadTokenOrUrl = entry.uri,
                fileNameHint = entry.name
            )
        }
    }

    private suspend fun computeSmbHashIfApplicable(mediaItem: MediaItemEntity): String? {
        val parsed = SmbUriCodec.parse(mediaItem.uri) ?: return null
        val server = serverResolver(parsed.serverId) ?: return null
        return smbNasClient.computeOpenSubtitlesHash(server, parsed.relativePath).getOrNull()?.first
    }

    private fun buildEpisodeAwareQuery(baseQuery: String, season: Int?, episode: Int?): String {
        return if (season != null && episode != null) {
            "$baseQuery S%02dE%02d".format(season, episode)
        } else if (episode != null) {
            "$baseQuery E%02d".format(episode)
        } else {
            baseQuery
        }
    }
}
