package com.aleix.tvfornas.data.local

import com.aleix.tvfornas.data.metadata.MediaFilenameParser
import com.aleix.tvfornas.data.metadata.TmdbApiClient
import com.aleix.tvfornas.data.nas.NasFileEntry
import com.aleix.tvfornas.data.nas.NasServerConfig
import com.aleix.tvfornas.data.nas.SmbNasClient
import com.aleix.tvfornas.data.metadata.DoubanClient
import com.aleix.tvfornas.data.settings.AppSettings
import com.aleix.tvfornas.data.settings.AppSettingsRepository
import com.aleix.tvfornas.data.settings.LibraryOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.util.concurrent.ConcurrentHashMap

data class ScanStatus(
    val serverId: Long = 0,
    val running: Boolean = false,
    val message: String = "",
    val fraction: Float = 0f
)

class MediaLibraryRepository(
    private val nasServerDao: NasServerDao,
    private val mediaItemDao: MediaItemDao,
    private val smbNasClient: SmbNasClient,
    private val settingsRepository: AppSettingsRepository,
    private val scope: CoroutineScope,
    private val doubanClient: DoubanClient,
    private val tmdbApiClient: TmdbApiClient
) {
    private val serverCache = ConcurrentHashMap<Long, NasServerConfig>()

    val serversFlow: Flow<List<NasServerEntity>> = nasServerDao.observeAll()
    val library = mediaItemDao.observeAll().conflate().map(::LibraryIndex).flowOn(Dispatchers.Default)

    fun episodes(item: MediaItemEntity) = mediaItemDao.observeSeries(item.tmdbId, item.title, item.year)
        .map { it.episodesOf(item) }.flowOn(Dispatchers.Default)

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
        refresh(saved)
        return saved
    }

    suspend fun deleteServer(entity: NasServerEntity) = serverLock.withLock {
        mediaItemDao.deleteByServerId(entity.id)
        nasServerDao.delete(entity)
        serverCache.remove(entity.id)
    }

    private val sources = setOf(LibraryOption.DOUBAN, LibraryOption.AUTO_SCAN)
    private val scanLock = Mutex()
    private val serverLock = Mutex()
    private val progress = MutableStateFlow(ScanStatus())
    val scanStatus = progress.asStateFlow()

    fun refresh(config: NasServerConfig, force: Boolean = false) {
        scope.launch {
            scanLock.withLock {
                val settings = settingsRepository.settingsFlow.first()
                if (!force && LibraryOption.AUTO_SCAN !in settings.library) return@withLock
                if (nasServerDao.getById(config.id) == null) return@withLock
                progress.value = ScanStatus(config.id, true, "正在读取 ${config.name}…")
                try {
                    val files = smbNasClient.scanMediaFiles(config).getOrThrow()
                    val existing = mediaItemDao.getByServer(config.id).associateBy { it.uri }
                    // Reclassify files indexed by older parsers without requiring an online match.
                    val reclassified = existing.values.filter { it.scrapedAtMs == null && (!it.isTvShow || "季" in it.fileName) }
                        .mapNotNull { item ->
                            val info = MediaFilenameParser.parse(item.fileName)
                            if (!info.isTvShow || (item.isTvShow && info.season == item.season && info.episode == item.episode)) null else item.copy(
                                title = info.cleanTitle, isTvShow = true, season = info.season, episode = info.episode,
                                tmdbId = null, imdbId = null, collectionName = null
                            )
                        }
                    if (reclassified.isNotEmpty()) mediaItemDao.saveMetadata(reclassified)
                    val newItems = files.filterNot { it.uri in existing }.map { it.localItem() }
                    serverLock.withLock {
                        if (nasServerDao.getById(config.id) == null) {
                            progress.value = ScanStatus()
                            return@launch
                        }
                        if (newItems.isNotEmpty()) mediaItemDao.addNew(newItems)
                    }
                    val byUri = if (newItems.isEmpty() && reclassified.isEmpty()) existing else {
                        mediaItemDao.getByServer(config.id).associateBy { it.uri }
                    }
                    val items = files.mapNotNull { byUri[it.uri] }
                    val report = enrich(items, settings, force) { done, total, title ->
                        progress.value = ScanStatus(config.id, true, "匹配资料  $done / $total  ·  $title",
                            done.toFloat() / total)
                    }
                    progress.value = ScanStatus(config.id, false,
                        "共 ${items.size} 个视频 · 新增 ${newItems.size} · 更新资料 ${report.updated}${report.warning}")
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    progress.value = ScanStatus(config.id, false, "扫描失败：${error.message}")
                }
            }
        }
    }

    private fun NasFileEntry.localItem(): MediaItemEntity {
        val parsed = MediaFilenameParser.parse(name)
        return MediaItemEntity(
            uri = uri, serverId = serverId, fileName = name, relativePath = relativePath,
            fileSizeBytes = sizeBytes, title = parsed.cleanTitle, year = parsed.year,
            badgesCsv = parsed.allBadges.joinToString("|"), isTvShow = parsed.isTvShow,
            season = parsed.season, episode = parsed.episode
        )
    }

    // Index the local file first. Opening a detail page never waits on a web request.
    suspend fun ensureMediaItemForFile(entry: NasFileEntry): MediaItemEntity = withContext(Dispatchers.IO) {
        val item = mediaItemDao.getByUri(entry.uri) ?: run {
            mediaItemDao.addNew(listOf(entry.localItem()))
            checkNotNull(mediaItemDao.getByUri(entry.uri))
        }
        if (item.scrapedAtMs == null && !item.fileName.contains("://")) {
            scope.launch {
                scanLock.withLock {
                    val current = mediaItemDao.getById(item.id) ?: return@withLock
                    enrich(listOf(current), settingsRepository.settingsFlow.first(), false)
                }
            }
        }
        item
    }

    private data class MetadataReport(val updated: Int, val warning: String = "")

    // A failed source should not impose one timeout per file or block the other source.
    private inline fun <T> lookup(onFailure: () -> Unit, request: () -> T?): T? {
        return try {
            request()
        } catch (_: IOException) {
            onFailure()
            null
        } catch (_: IllegalArgumentException) {
            onFailure()
            null
        }
    }

    private suspend fun enrich(
        items: List<MediaItemEntity>,
        settings: AppSettings,
        force: Boolean,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }
    ): MetadataReport {
        var useTmdb = settings.tmdbApiKey.isNotBlank()
        var useDouban = LibraryOption.DOUBAN in settings.library
        if (!useTmdb && !useDouban) return MetadataReport(0)
        val failed = mutableListOf<String>()
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(7)
        val pending = items.filter { force || (it.scrapedAtMs ?: 0L) < cutoff }
            .map { it to MediaFilenameParser.parse(it.fileName) }
            .groupBy { (_, p) -> Triple(p.cleanTitle.lowercase(), p.year, p.isTvShow) }
        var updated = 0
        for ((index, group) in pending.values.withIndex()) {
            val serverId = group.first().first.serverId
            if (serverId > 0 && !serverCache.containsKey(serverId)) break
            val current = settingsRepository.settingsFlow.first()
            if (current.tmdbApiKey != settings.tmdbApiKey || current.library.intersect(sources) != settings.library.intersect(sources)) break
            val parsed = group.first().second
            onProgress(index + 1, pending.size, parsed.cleanTitle)
            val tmdb = if (useTmdb) lookup({
                useTmdb = false
                failed += "TMDB"
            }) {
                tmdbApiClient.scrapeForParsedFile(parsed, settings.tmdbApiKey)
            } else null
            val douban = if (useDouban) {
                delay(550)
                lookup({
                    useDouban = false
                    failed += "豆瓣"
                }) {
                    doubanClient.lookup(tmdb?.title ?: parsed.cleanTitle, parsed.year ?: tmdb?.year, parsed.isTvShow)
                }
            } else null
            if (tmdb == null && douban == null) {
                if (!useDouban && !useTmdb) break
                continue
            }
            val now = System.currentTimeMillis()
            mediaItemDao.saveMetadata(group.map { (item, _) ->
                item.copy(
                    title = tmdb?.title ?: item.title,
                    originalTitle = tmdb?.originalTitle ?: item.originalTitle,
                    overview = tmdb?.overview?.takeUnless { it.startsWith("暂无") }
                        ?: douban?.overview ?: item.overview,
                    posterUrl = tmdb?.posterUrl ?: item.posterUrl ?: douban?.poster,
                    backdropUrl = tmdb?.backdropUrl ?: item.backdropUrl,
                    year = tmdb?.year ?: item.year ?: douban?.year,
                    rating = tmdb?.rating?.takeIf { it > 0 } ?: item.rating,
                    doubanRating = douban?.rating ?: item.doubanRating,
                    credits = tmdb?.credits ?: douban?.credits ?: item.credits,
                    collectionName = tmdb?.collectionName ?: item.collectionName,
                    runtimeMinutes = tmdb?.runtimeMinutes ?: item.runtimeMinutes,
                    genresCsv = tmdb?.genres?.takeIf { it.isNotEmpty() }?.joinToString("|") ?: item.genresCsv,
                    tmdbId = tmdb?.tmdbId ?: item.tmdbId,
                    imdbId = tmdb?.imdbId ?: item.imdbId,
                    scrapedAtMs = now
                )
            })
            updated += group.size
        }
        val warning = if (failed.isEmpty()) "" else " · ${failed.joinToString("、")}暂不可用"
        return MetadataReport(updated, warning)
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
        mediaItemDao.addNew(demoItems)
    }
}
