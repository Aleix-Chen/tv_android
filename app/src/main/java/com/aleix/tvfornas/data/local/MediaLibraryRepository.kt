package com.aleix.tvfornas.data.local

import com.aleix.tvfornas.data.metadata.MediaFilenameParser
import com.aleix.tvfornas.data.metadata.TmdbApiClient
import com.aleix.tvfornas.data.nas.NasFileEntry
import com.aleix.tvfornas.data.nas.NasServerConfig
import com.aleix.tvfornas.data.nas.SmbNasClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

data class LibraryScanSummary(
    val totalDiscovered: Int,
    val tmdbScrapedCount: Int
)

class MediaLibraryRepository(
    private val nasServerDao: NasServerDao,
    private val mediaItemDao: MediaItemDao,
    private val smbNasClient: SmbNasClient,
    private val tmdbApiClient: TmdbApiClient
) {
    private val serverCache = ConcurrentHashMap<Long, NasServerConfig>()

    val serversFlow: Flow<List<NasServerEntity>> = nasServerDao.observeAll()
    val allMediaFlow: Flow<List<MediaItemEntity>> = mediaItemDao.observeAll()
    val continueWatchingFlow: Flow<List<MediaItemEntity>> = mediaItemDao.observeContinueWatching()

    fun observeMediaById(id: Long): Flow<MediaItemEntity?> = mediaItemDao.observeById(id)

    suspend fun getMediaById(id: Long): MediaItemEntity? = mediaItemDao.getById(id)

    suspend fun warmServerCache() {
        nasServerDao.getAll().forEach { entity ->
            serverCache[entity.id] = entity.toConfig()
        }
    }

    fun resolveCachedServer(serverId: Long): NasServerConfig? = serverCache[serverId]

    suspend fun getServerConfig(serverId: Long): NasServerConfig? {
        return serverCache[serverId] ?: nasServerDao.getById(serverId)?.toConfig()?.also {
            serverCache[serverId] = it
        }
    }

    suspend fun saveServer(config: NasServerConfig): NasServerConfig {
        val id = nasServerDao.insert(NasServerEntity.fromConfig(config))
        val saved = config.copy(id = id)
        serverCache[id] = saved
        return saved
    }

    suspend fun deleteServer(entity: NasServerEntity) {
        mediaItemDao.deleteByServerId(entity.id)
        nasServerDao.delete(entity)
        serverCache.remove(entity.id)
    }

    suspend fun scanAndScrapeServer(
        config: NasServerConfig,
        tmdbApiKey: String,
        onProgress: (current: Int, total: Int, currentTitle: String) -> Unit = { _, _, _ -> }
    ): Result<LibraryScanSummary> = withContext(Dispatchers.IO) {
        smbNasClient.scanMediaFiles(config).map { files ->
            var scrapedCount = 0
            files.forEachIndexed { index, file ->
                val parsed = MediaFilenameParser.parse(file.name)
                onProgress(index + 1, files.size, parsed.cleanTitle)

                val existing = mediaItemDao.getByUri(file.uri)
                val scraped = if (tmdbApiKey.isNotBlank()) {
                    tmdbApiClient.scrapeForParsedFile(parsed, tmdbApiKey)
                } else {
                    null
                }
                if (scraped != null) scrapedCount++

                val entity = MediaItemEntity(
                    id = existing?.id ?: 0L,
                    uri = file.uri,
                    serverId = config.id,
                    fileName = file.name,
                    relativePath = file.relativePath,
                    fileSizeBytes = file.sizeBytes,
                    title = scraped?.title ?: parsed.cleanTitle,
                    originalTitle = scraped?.originalTitle,
                    overview = scraped?.overview
                        ?: "来自 NAS 共享 ${config.name} (${file.relativePath})，支持 4K 硬解与在线字幕匹配。",
                    posterUrl = scraped?.posterUrl ?: existing?.posterUrl,
                    backdropUrl = scraped?.backdropUrl ?: existing?.backdropUrl,
                    year = scraped?.year ?: parsed.year,
                    rating = scraped?.rating ?: existing?.rating ?: 0.0,
                    runtimeMinutes = scraped?.runtimeMinutes ?: existing?.runtimeMinutes,
                    genresCsv = scraped?.genres?.joinToString("|") ?: existing?.genresCsv.orEmpty(),
                    badgesCsv = parsed.allBadges.joinToString("|"),
                    isTvShow = scraped?.isTvShow ?: parsed.isTvShow,
                    season = parsed.season,
                    episode = parsed.episode,
                    tmdbId = scraped?.tmdbId ?: existing?.tmdbId,
                    imdbId = scraped?.imdbId ?: existing?.imdbId,
                    lastPositionMs = existing?.lastPositionMs ?: 0L,
                    durationMs = existing?.durationMs ?: 0L,
                    lastPlayedAtMs = existing?.lastPlayedAtMs ?: 0L,
                    isWatched = existing?.isWatched ?: false,
                    externalSubtitlePath = existing?.externalSubtitlePath,
                    addedAtMs = existing?.addedAtMs ?: System.currentTimeMillis()
                )
                mediaItemDao.upsert(entity)
            }
            LibraryScanSummary(totalDiscovered = files.size, tmdbScrapedCount = scrapedCount)
        }
    }

    /**
     * Ensures an ad-hoc file selected directly from the NAS folder browser exists in Room
     * so watch progress, resume position, and downloaded online subtitles are tracked seamlessly.
     */
    suspend fun ensureMediaItemForFile(
        entry: NasFileEntry,
        tmdbApiKey: String
    ): MediaItemEntity = withContext(Dispatchers.IO) {
        val existing = mediaItemDao.getByUri(entry.uri)
        if (existing != null) return@withContext existing

        val parsed = MediaFilenameParser.parse(entry.name)
        val scraped = if (tmdbApiKey.isNotBlank()) {
            tmdbApiClient.scrapeForParsedFile(parsed, tmdbApiKey)
        } else {
            null
        }
        val created = MediaItemEntity(
            uri = entry.uri,
            serverId = entry.serverId,
            fileName = entry.name,
            relativePath = entry.relativePath,
            fileSizeBytes = entry.sizeBytes,
            title = scraped?.title ?: parsed.cleanTitle,
            originalTitle = scraped?.originalTitle,
            overview = scraped?.overview ?: "直连播放文件：${entry.relativePath}",
            posterUrl = scraped?.posterUrl,
            backdropUrl = scraped?.backdropUrl,
            year = scraped?.year ?: parsed.year,
            rating = scraped?.rating ?: 0.0,
            runtimeMinutes = scraped?.runtimeMinutes,
            genresCsv = scraped?.genres?.joinToString("|").orEmpty(),
            badgesCsv = parsed.allBadges.joinToString("|"),
            isTvShow = scraped?.isTvShow ?: parsed.isTvShow,
            season = parsed.season,
            episode = parsed.episode,
            tmdbId = scraped?.tmdbId,
            imdbId = scraped?.imdbId
        )
        val id = mediaItemDao.upsert(created)
        created.copy(id = id)
    }

    suspend fun updateProgress(itemId: Long, positionMs: Long, durationMs: Long) {
        val watched = durationMs > 0 && positionMs.toDouble() / durationMs.toDouble() >= 0.93
        mediaItemDao.updatePlaybackProgress(
            id = itemId,
            positionMs = if (watched) 0L else positionMs,
            durationMs = durationMs,
            isWatched = watched
        )
    }

    suspend fun setWatched(itemId: Long, watched: Boolean) {
        mediaItemDao.setWatched(itemId, watched)
    }

    suspend fun attachExternalSubtitle(itemId: Long, localSubtitlePath: String?) {
        mediaItemDao.updateExternalSubtitle(itemId, localSubtitlePath)
    }

    /**
     * Seeds open-licensed Blender Foundation 4K / HD cinema streams so ADB debugging on Android TV
     * works immediately out of the box even before connecting a LAN SMB server.
     */
    suspend fun seedShowcaseDemoLibrary() = withContext(Dispatchers.IO) {
        val demoItems = listOf(
            MediaItemEntity(
                uri = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
                serverId = 0L,
                fileName = "Tears.of.Steel.2012.2160p.UHD.DV.Atmos.HEVC-OPENMOVIE.mp4",
                relativePath = "Demo/TearsOfSteel.mp4",
                fileSizeBytes = 185_000_000L,
                title = "钢铁之泪 (Tears of Steel)",
                originalTitle = "Tears of Steel",
                overview = "Blender 基金会科幻实拍与 CG 开源电影。在未来的阿姆斯特丹，一群战士与科学家试图重现过往的关键时刻，挽救被机械力量笼罩的世界。适合直接测试电视播控 OSD、音轨与在线字幕搜索。",
                posterUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/7/70/Tos-poster.png/500px-Tos-poster.png",
                backdropUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/a/a7/Tears_of_Steel_bridge_concept.jpg/1280px-Tears_of_Steel_bridge_concept.jpg",
                year = 2012,
                rating = 7.8,
                runtimeMinutes = 12,
                genresCsv = "科幻|动作|开源测试片源",
                badgesCsv = "4K|Dolby Vision|Dolby Atmos|HEVC",
                imdbId = "tt2285752"
            ),
            MediaItemEntity(
                uri = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
                serverId = 0L,
                fileName = "Sintel.2010.2160p.HDR10.DTS-HD.HEVC-OPENMOVIE.mp4",
                relativePath = "Demo/Sintel.mp4",
                fileSizeBytes = 190_000_000L,
                title = "辛特尔：寻龙记 (Sintel)",
                originalTitle = "Sintel",
                overview = "独自踏上旅途的少女辛特尔救下了一只受伤的小龙 Scales，当小龙被巨龙掳走后，她穿越荒漠与雪山展开宿命般的追寻。可用于测试在线中文字幕搜索（IMDb: tt1727587）与时间轴偏移调节。",
                posterUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/8/8f/Sintel_poster.jpg/500px-Sintel_poster.jpg",
                backdropUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/6/66/Sintel-wallpaper-dragon.jpg/1280px-Sintel-wallpaper-dragon.jpg",
                year = 2010,
                rating = 8.1,
                runtimeMinutes = 15,
                genresCsv = "奇幻|冒险|动画",
                badgesCsv = "4K|HDR10|DTS-HD|HEVC",
                imdbId = "tt1727587"
            ),
            MediaItemEntity(
                uri = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
                serverId = 0L,
                fileName = "Big.Buck.Bunny.2008.1080p.DDP5.1.H264-OPENMOVIE.mp4",
                relativePath = "Demo/BigBuckBunny.mp4",
                fileSizeBytes = 158_000_000L,
                title = "大雄兔 (Big Buck Bunny)",
                originalTitle = "Big Buck Bunny",
                overview = "温顺憨厚的大兔子在森林里迎战三只调皮松鼠的欢乐短片。适合快速测试 Android TV 遥控器方向键快进/快退、断点续播与解码器诊断面板。",
                posterUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c5/Big_buck_bunny_poster_big.jpg/500px-Big_buck_bunny_poster_big.jpg",
                backdropUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/7/70/Big.Buck.Bunny.-.Opening.Screen.png/1280px-Big.Buck.Bunny.-.Opening.Screen.png",
                year = 2008,
                rating = 7.5,
                runtimeMinutes = 10,
                genresCsv = "喜剧|动画|家庭",
                badgesCsv = "1080p|DD+|H.264",
                imdbId = "tt1254207"
            )
        )
        for (item in demoItems) {
            if (mediaItemDao.getByUri(item.uri) == null) {
                mediaItemDao.upsert(item)
            }
        }
    }
}
