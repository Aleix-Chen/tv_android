package com.aleix.tvfornas.data.local

import com.aleix.tvfornas.data.metadata.AutoMetadataScraper
import com.aleix.tvfornas.data.metadata.DoubanScraperClient
import com.aleix.tvfornas.data.metadata.ManualMetadataCandidate
import com.aleix.tvfornas.data.metadata.MediaFilenameParser
import com.aleix.tvfornas.data.metadata.ScrapedMetadata
import com.aleix.tvfornas.data.nas.NasFileEntry
import com.aleix.tvfornas.data.nas.NasServerConfig
import com.aleix.tvfornas.data.nas.SmbNasClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

data class LibraryScanSummary(
    val totalDiscovered: Int,
    val metadataMatchedCount: Int
)

class MediaLibraryRepository(
    private val nasServerDao: NasServerDao,
    private val mediaItemDao: MediaItemDao,
    private val smbNasClient: SmbNasClient,
    private val metadataScraper: AutoMetadataScraper,
    private val doubanScraperClient: DoubanScraperClient
) {
    private val serverCache = ConcurrentHashMap<Long, NasServerConfig>()

    val serversFlow: Flow<List<NasServerEntity>> = nasServerDao.observeAll()
    val allMediaFlow: Flow<List<MediaItemEntity>> = mediaItemDao.observeAll()
    val continueWatchingFlow: Flow<List<MediaItemEntity>> = mediaItemDao.observeContinueWatching()

    fun observeMediaById(id: Long): Flow<MediaItemEntity?> = mediaItemDao.observeById(id)

    fun observeSeriesEpisodes(seriesKey: String, fallbackTitle: String): Flow<List<MediaItemEntity>> {
        return mediaItemDao.observeSeriesEpisodes(seriesKey, fallbackTitle)
    }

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

    /**
     * Automatically scans an SMB share and pulls zero-config Douban ratings, Chinese posters,
     * 16:9 fanart backdrops, cast portraits, collections, and optional TMDB metadata.
     */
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
                val scraped = metadataScraper.scrape(parsed, tmdbApiKey)
                if (scraped != null) scrapedCount++

                val entity = mergeIntoEntity(
                    existing = existing,
                    uri = file.uri,
                    serverId = config.id,
                    fileName = file.name,
                    relativePath = file.relativePath,
                    fileSizeBytes = file.sizeBytes,
                    parsedBadges = parsed.allBadges,
                    parsedTitle = parsed.cleanTitle,
                    parsedYear = parsed.year,
                    parsedIsTv = parsed.isTvShow,
                    parsedSeason = parsed.season,
                    parsedEpisode = parsed.episode,
                    scraped = scraped
                )
                mediaItemDao.upsert(entity)
            }
            LibraryScanSummary(totalDiscovered = files.size, metadataMatchedCount = scrapedCount)
        }
    }

    /**
     * Re-scrapes existing library items (e.g. items added earlier before Douban auto-scraper)
     * directly from the Media Library toolbar with 1 click!
     */
    suspend fun refreshAllLibraryMetadata(
        tmdbApiKey: String,
        onlyMissingMetadata: Boolean = false,
        onProgress: (current: Int, total: Int, currentTitle: String) -> Unit = { _, _, _ -> }
    ): LibraryScanSummary = withContext(Dispatchers.IO) {
        val all = mediaItemDao.getAll()
        val targets = if (onlyMissingMetadata) {
            all.filter { it.posterUrl.isNullOrBlank() || it.doubanRating <= 0.0 }
        } else {
            all
        }
        var matched = 0
        targets.forEachIndexed { idx, existing ->
            val parsed = MediaFilenameParser.parse(existing.fileName)
            onProgress(idx + 1, targets.size, existing.title)
            val scraped = metadataScraper.scrape(parsed, tmdbApiKey)
            if (scraped != null) {
                matched++
                val updated = mergeIntoEntity(
                    existing = existing,
                    uri = existing.uri,
                    serverId = existing.serverId,
                    fileName = existing.fileName,
                    relativePath = existing.relativePath,
                    fileSizeBytes = existing.fileSizeBytes,
                    parsedBadges = parsed.allBadges.ifEmpty { existing.badges },
                    parsedTitle = parsed.cleanTitle,
                    parsedYear = parsed.year,
                    parsedIsTv = parsed.isTvShow || existing.isTvShow,
                    parsedSeason = parsed.season ?: existing.season,
                    parsedEpisode = parsed.episode ?: existing.episode,
                    scraped = scraped
                )
                mediaItemDao.upsert(updated)
            }
        }
        LibraryScanSummary(totalDiscovered = targets.size, metadataMatchedCount = matched)
    }

    suspend fun searchManualDoubanCandidates(query: String): List<ManualMetadataCandidate> {
        return doubanScraperClient.searchCandidates(query)
    }

    suspend fun applyManualDoubanMatch(itemId: Long, doubanId: String): Boolean =
        withContext(Dispatchers.IO) {
            val existing = mediaItemDao.getById(itemId) ?: return@withContext false
            val scraped = metadataScraper.scrapeByDoubanId(doubanId) ?: return@withContext false
            val parsed = MediaFilenameParser.parse(existing.fileName)
            val updated = mergeIntoEntity(
                existing = existing,
                uri = existing.uri,
                serverId = existing.serverId,
                fileName = existing.fileName,
                relativePath = existing.relativePath,
                fileSizeBytes = existing.fileSizeBytes,
                parsedBadges = existing.badges.ifEmpty { parsed.allBadges },
                parsedTitle = parsed.cleanTitle,
                parsedYear = parsed.year,
                parsedIsTv = existing.isTvShow || scraped.isTvShow,
                parsedSeason = existing.season ?: parsed.season,
                parsedEpisode = existing.episode ?: parsed.episode,
                scraped = scraped
            )
            mediaItemDao.upsert(updated)
            true
        }

    suspend fun ensureMediaItemForFile(
        entry: NasFileEntry,
        tmdbApiKey: String
    ): MediaItemEntity = withContext(Dispatchers.IO) {
        val existing = mediaItemDao.getByUri(entry.uri)
        if (existing != null && (!existing.posterUrl.isNullOrBlank() || existing.doubanRating > 0.0)) {
            return@withContext existing
        }

        val parsed = MediaFilenameParser.parse(entry.name)
        val scraped = metadataScraper.scrape(parsed, tmdbApiKey)
        val merged = mergeIntoEntity(
            existing = existing,
            uri = entry.uri,
            serverId = entry.serverId,
            fileName = entry.name,
            relativePath = entry.relativePath,
            fileSizeBytes = entry.sizeBytes,
            parsedBadges = parsed.allBadges,
            parsedTitle = parsed.cleanTitle,
            parsedYear = parsed.year,
            parsedIsTv = parsed.isTvShow,
            parsedSeason = parsed.season,
            parsedEpisode = parsed.episode,
            scraped = scraped
        )
        val id = mediaItemDao.upsert(merged)
        if (merged.id != 0L) merged else merged.copy(id = id)
    }

    private fun mergeIntoEntity(
        existing: MediaItemEntity?,
        uri: String,
        serverId: Long,
        fileName: String,
        relativePath: String,
        fileSizeBytes: Long,
        parsedBadges: List<String>,
        parsedTitle: String,
        parsedYear: Int?,
        parsedIsTv: Boolean,
        parsedSeason: Int?,
        parsedEpisode: Int?,
        scraped: ScrapedMetadata?
    ): MediaItemEntity {
        val resolvedTitle = scraped?.title?.takeIf { it.isNotBlank() }
            ?: existing?.title?.takeIf { it.isNotBlank() }
            ?: parsedTitle
        val isTv = scraped?.isTvShow ?: existing?.isTvShow ?: parsedIsTv
        val doubanId = scraped?.doubanId ?: existing?.doubanId
        val tmdbId = scraped?.tmdbId ?: existing?.tmdbId

        val seriesKey = if (!isTv) {
            ""
        } else {
            when {
                !doubanId.isNullOrBlank() -> "db_$doubanId"
                tmdbId != null && tmdbId > 0 -> "tmdb_$tmdbId"
                else -> "title_${resolvedTitle.trim().lowercase()}"
            }
        }

        return MediaItemEntity(
            id = existing?.id ?: 0L,
            uri = uri,
            serverId = serverId,
            fileName = fileName,
            relativePath = relativePath,
            fileSizeBytes = fileSizeBytes,
            title = resolvedTitle,
            originalTitle = scraped?.originalTitle ?: existing?.originalTitle,
            overview = scraped?.overview?.takeIf { it.isNotBlank() }
                ?: existing?.overview?.takeIf { it.isNotBlank() }
                ?: "来自 NAS 媒体库 ($relativePath)",
            posterUrl = scraped?.posterUrl ?: existing?.posterUrl,
            backdropUrl = scraped?.backdropUrl ?: existing?.backdropUrl,
            year = scraped?.year ?: parsedYear ?: existing?.year,
            rating = scraped?.rating?.takeIf { it > 0.0 } ?: existing?.rating ?: 0.0,
            runtimeMinutes = scraped?.runtimeMinutes ?: existing?.runtimeMinutes,
            genresCsv = scraped?.genres?.takeIf { it.isNotEmpty() }?.joinToString("|")
                ?: existing?.genresCsv.orEmpty(),
            badgesCsv = parsedBadges.joinToString("|"),
            isTvShow = isTv,
            season = parsedSeason ?: existing?.season,
            episode = parsedEpisode ?: existing?.episode,
            tmdbId = tmdbId,
            imdbId = scraped?.imdbId ?: existing?.imdbId,
            lastPositionMs = existing?.lastPositionMs ?: 0L,
            durationMs = existing?.durationMs ?: 0L,
            lastPlayedAtMs = existing?.lastPlayedAtMs ?: 0L,
            isWatched = existing?.isWatched ?: false,
            externalSubtitlePath = existing?.externalSubtitlePath,
            addedAtMs = existing?.addedAtMs ?: System.currentTimeMillis(),
            doubanId = doubanId,
            doubanRating = scraped?.doubanRating?.takeIf { it > 0.0 } ?: existing?.doubanRating ?: 0.0,
            doubanVotes = scraped?.doubanVotes?.takeIf { it > 0 } ?: existing?.doubanVotes ?: 0,
            castJson = scraped?.cast?.takeIf { it.isNotEmpty() }?.let { MediaItemEntity.encodeCast(it) }
                ?: existing?.castJson.orEmpty(),
            collectionName = scraped?.collectionName ?: existing?.collectionName,
            seriesKey = seriesKey,
            episodeTitle = scraped?.episodeTitle ?: existing?.episodeTitle,
            episodeOverview = scraped?.episodeOverview ?: existing?.episodeOverview,
            episodeStillUrl = scraped?.episodeStillUrl ?: existing?.episodeStillUrl
        )
    }

    suspend fun updateProgress(itemId: Long, positionMs: Long, durationMs: Long) {
        val watched = durationMs > 0 && positionMs.toDouble() / durationMs.toDouble() >= 0.92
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

    suspend fun clearContinueWatchingHistory() {
        mediaItemDao.clearContinueWatchingHistory()
    }

    suspend fun attachExternalSubtitle(itemId: Long, localSubtitlePath: String?) {
        mediaItemDao.updateExternalSubtitle(itemId, localSubtitlePath)
    }

    suspend fun seedShowcaseDemoLibrary() = withContext(Dispatchers.IO) {
        val sampleCastTos = MediaItemEntity.encodeCast(
            listOf(
                CastMemberInfo("Ian Hubert", "导演"),
                CastMemberInfo("Derek de Lint", "饰演 Old Thom"),
                CastMemberInfo("Sergio Hasselbaink", "饰演 Celia")
            )
        )
        val sampleCastSeries = MediaItemEntity.encodeCast(
            listOf(
                CastMemberInfo("Colin Levy", "导演"),
                CastMemberInfo("Halina Reijn", "配音 Sintel"),
                CastMemberInfo("Thom Hoffman", "配音 Shaman")
            )
        )

        val demoItems = listOf(
            MediaItemEntity(
                uri = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
                serverId = 0L,
                fileName = "Tears.of.Steel.2012.2160p.UHD.DV.Atmos.HEVC-OPENMOVIE.mp4",
                relativePath = "Demo/TearsOfSteel.mp4",
                fileSizeBytes = 185_000_000L,
                title = "钢铁之泪",
                originalTitle = "Tears of Steel",
                overview = "在未来的阿姆斯特丹，一群战士与科学家聚集在老教堂中，试图重现过往的关键记忆，挽救被失控机械力量笼罩的世界。",
                posterUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/7/70/Tos-poster.png/500px-Tos-poster.png",
                backdropUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/a/a7/Tears_of_Steel_bridge_concept.jpg/1280px-Tears_of_Steel_bridge_concept.jpg",
                year = 2012,
                rating = 7.8,
                doubanRating = 7.6,
                doubanVotes = 12840,
                runtimeMinutes = 12,
                genresCsv = "科幻|动作|短片",
                badgesCsv = "4K|Dolby Vision|Dolby Atmos|HEVC",
                imdbId = "tt2285752",
                doubanId = "19965214",
                castJson = sampleCastTos,
                collectionName = "Blender 4K 开源电影合集"
            ),
            MediaItemEntity(
                uri = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
                serverId = 0L,
                fileName = "Big.Buck.Bunny.2008.1080p.DDP5.1.H264-OPENMOVIE.mp4",
                relativePath = "Demo/BigBuckBunny.mp4",
                fileSizeBytes = 158_000_000L,
                title = "大雄兔",
                originalTitle = "Big Buck Bunny",
                overview = "温顺憨厚的大兔子在森林里迎战三只调皮松鼠的欢乐喜剧动画短片。",
                posterUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c5/Big_buck_bunny_poster_big.jpg/500px-Big_buck_bunny_poster_big.jpg",
                backdropUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/7/70/Big.Buck.Bunny.-.Opening.Screen.png/1280px-Big.Buck.Bunny.-.Opening.Screen.png",
                year = 2008,
                rating = 7.5,
                doubanRating = 7.9,
                doubanVotes = 19420,
                runtimeMinutes = 10,
                genresCsv = "喜剧|动画|家庭",
                badgesCsv = "1080p|DD+|H.264",
                imdbId = "tt1254207",
                doubanId = "3072086",
                collectionName = "Blender 4K 开源电影合集"
            ),
            // Multi-episode TV series demo to showcase Infuse Episode Selector, Anti-Spoiler Blur & Auto-Next!
            MediaItemEntity(
                uri = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
                serverId = 0L,
                fileName = "Sintel.Chronicles.S01E01.2160p.HDR10.DTS-HD.HEVC.mp4",
                relativePath = "Demo/Sintel/S01E01.mp4",
                fileSizeBytes = 190_000_000L,
                title = "辛特尔：寻龙编年史",
                originalTitle = "Sintel Chronicles",
                overview = "少女辛特尔在雪原救下幼龙 Scales，踏上跨越荒漠与雪山追寻真相的奇幻冒险剧集（演示剧集季/集结构、已看完第1集自动高亮第2集与未看剧集防剧透模糊）。",
                posterUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/8/8f/Sintel_poster.jpg/500px-Sintel_poster.jpg",
                backdropUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/6/66/Sintel-wallpaper-dragon.jpg/1280px-Sintel-wallpaper-dragon.jpg",
                year = 2010,
                rating = 8.1,
                doubanRating = 8.4,
                doubanVotes = 36500,
                runtimeMinutes = 15,
                genresCsv = "奇幻|冒险|剧集演示",
                badgesCsv = "4K|HDR10|DTS-HD|HEVC",
                isTvShow = true,
                season = 1,
                episode = 1,
                isWatched = true,
                lastPlayedAtMs = System.currentTimeMillis() - 60_000L,
                seriesKey = "demo_sintel_series",
                episodeTitle = "初遇幼龙 Scales",
                episodeOverview = "辛特尔在暴风雪中的城巷里发现受伤的小龙，悉心照料并结下深厚羁绊。",
                episodeStillUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/6/66/Sintel-wallpaper-dragon.jpg/640px-Sintel-wallpaper-dragon.jpg",
                castJson = sampleCastSeries
            ),
            MediaItemEntity(
                uri = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
                serverId = 0L,
                fileName = "Sintel.Chronicles.S01E02.2160p.DV.Atmos.HEVC.mp4",
                relativePath = "Demo/Sintel/S01E02.mp4",
                fileSizeBytes = 165_000_000L,
                title = "辛特尔：寻龙编年史",
                originalTitle = "Sintel Chronicles",
                overview = "少女辛特尔在雪原救下幼龙 Scales，踏上跨越荒漠与雪山追寻真相的奇幻冒险剧集。",
                posterUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/8/8f/Sintel_poster.jpg/500px-Sintel_poster.jpg",
                backdropUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/6/66/Sintel-wallpaper-dragon.jpg/1280px-Sintel-wallpaper-dragon.jpg",
                year = 2010,
                rating = 8.1,
                doubanRating = 8.4,
                doubanVotes = 36500,
                runtimeMinutes = 11,
                genresCsv = "奇幻|冒险|剧集演示",
                badgesCsv = "4K|Dolby Vision|Dolby Atmos|HEVC",
                isTvShow = true,
                season = 1,
                episode = 2,
                isWatched = false,
                seriesKey = "demo_sintel_series",
                episodeTitle = "萨满迷城与宿命重逢",
                episodeOverview = "【剧透预警】辛特尔深入巨龙巢穴刺向成年巨龙后，发现巨龙翅膀上的旧伤正是当年失散的幼龙 Scales！",
                episodeStillUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/8/8f/Sintel_poster.jpg/500px-Sintel_poster.jpg",
                castJson = sampleCastSeries
            )
        )
        for (item in demoItems) {
            if (mediaItemDao.getByUri(item.uri) == null) {
                mediaItemDao.upsert(item)
            }
        }
    }
}
