package com.aleix.tvfornas.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.aleix.tvfornas.data.local.MediaItemEntity
import com.aleix.tvfornas.data.local.MediaLibraryRepository
import com.aleix.tvfornas.data.settings.AppSettings
import com.aleix.tvfornas.data.settings.AppSettingsRepository
import com.aleix.tvfornas.data.settings.LibraryViewMode
import com.aleix.tvfornas.data.settings.TopShelfMode
import com.aleix.tvfornas.ui.components.DoubanScorePill
import com.aleix.tvfornas.ui.components.FormatBadgePill
import com.aleix.tvfornas.ui.components.InfuseContinueWatchingCard
import com.aleix.tvfornas.ui.components.InfuseListViewRow
import com.aleix.tvfornas.ui.components.InfusePosterCard
import com.aleix.tvfornas.ui.components.TvFocusButton
import com.aleix.tvfornas.ui.theme.InfuseColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class LibraryCategory(val label: String) {
    OVERVIEW("媒体架"),
    MOVIES("电影"),
    TV_SHOWS("剧集"),
    COLLECTIONS("合集"),
    UP_NEXT("下一个清单")
}

@Immutable
private data class TvSeriesGroup(
    val seriesKey: String,
    val title: String,
    val representative: MediaItemEntity,
    val nextTargetEpisode: MediaItemEntity,
    val totalSeasons: Int,
    val totalEpisodes: Int,
    val unwatchedCount: Int
)

@Immutable
private data class MovieCollectionGroup(
    val name: String,
    val representative: MediaItemEntity,
    val movies: List<MediaItemEntity>
)

@Composable
fun HomeScreen(
    allMedia: List<MediaItemEntity>,
    continueWatching: List<MediaItemEntity>,
    settings: AppSettings,
    settingsRepository: AppSettingsRepository,
    libraryRepository: MediaLibraryRepository,
    entryFocusRequester: FocusRequester,
    topBarFocusRequester: FocusRequester,
    onOpenMediaDetail: (Long) -> Unit,
    onQuickPlayMedia: (Long) -> Unit,
    onNavigateToNasSetup: () -> Unit,
    onSeedDemoLibrary: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedCategory by remember { mutableStateOf(LibraryCategory.OVERVIEW) }
    var activeCollectionFilter by remember { mutableStateOf<MovieCollectionGroup?>(null) }

    var isAutoScraping by remember { mutableStateOf(false) }
    var scrapeStatusText by remember { mutableStateOf<String?>(null) }
    var scrapeProgress by remember { mutableFloatStateOf(0f) }

    // 1. Movies list
    val movies = remember(allMedia) { allMedia.filter { !it.isTvShow } }

    // 2. TV Shows aggregated by Series (with next unwatched episode computed automatically!)
    val tvSeriesGroups = remember(allMedia) {
        allMedia.filter { it.isTvShow }
            .groupBy { it.effectiveSeriesKey }
            .map { (key, eps) ->
                val sorted = eps.sortedWith(
                    compareBy<MediaItemEntity> { it.season ?: 1 }
                        .thenBy { it.episode ?: 1 }
                        .thenBy { it.fileName }
                )
                val nextEp = sorted.firstOrNull { !it.isWatched } ?: sorted.last()
                val seasons = sorted.map { it.season ?: 1 }.distinct().size
                val unwatched = sorted.count { !it.isWatched }
                val posterDonor = sorted.firstOrNull { !it.posterUrl.isNullOrBlank() } ?: nextEp
                TvSeriesGroup(
                    seriesKey = key,
                    title = posterDonor.title,
                    representative = nextEp.copy(
                        posterUrl = nextEp.posterUrl ?: posterDonor.posterUrl,
                        backdropUrl = nextEp.backdropUrl ?: posterDonor.backdropUrl,
                        doubanRating = if (nextEp.doubanRating > 0.0) nextEp.doubanRating else posterDonor.doubanRating
                    ),
                    nextTargetEpisode = nextEp,
                    totalSeasons = seasons,
                    totalEpisodes = sorted.size,
                    unwatchedCount = unwatched
                )
            }
            .sortedByDescending { it.representative.addedAtMs }
    }

    // 3. Infuse "Up Next" (下一个清单): in-progress items + next unwatched episode of started TV series!
    val upNextItems = remember(allMedia, continueWatching, tvSeriesGroups) {
        val list = mutableListOf<MediaItemEntity>()
        val seenIds = HashSet<Long>()
        continueWatching.forEach { item ->
            if (seenIds.add(item.id)) list += item
        }
        // For any TV series where at least 1 episode was watched/started, promote its next unwatched episode!
        tvSeriesGroups.forEach { group ->
            val startedSeries = group.unwatchedCount in 1 until group.totalEpisodes
            if (startedSeries && seenIds.add(group.nextTargetEpisode.id)) {
                list += group.nextTargetEpisode
            }
        }
        list
    }

    // 4. Movie Collections (合集): grouped by scraped collectionName + 4K Dolby Collection
    val collections = remember(movies) {
        val groups = mutableListOf<MovieCollectionGroup>()
        movies.filter { !it.collectionName.isNullOrBlank() }
            .groupBy { it.collectionName!! }
            .forEach { (colName, items) ->
                val sorted = items.sortedBy { it.year ?: 9999 }
                groups += MovieCollectionGroup(
                    name = colName,
                    representative = sorted.first(),
                    movies = sorted
                )
            }
        val dolby4k = movies.filter { m ->
            m.badges.any { it == "4K" || it.contains("Dolby", ignoreCase = true) || it.contains("HDR", ignoreCase = true) }
        }
        if (dolby4k.size >= 2) {
            groups += MovieCollectionGroup(
                name = "4K 杜比视界与高动态合集",
                representative = dolby4k.first(),
                movies = dolby4k
            )
        }
        groups
    }

    // Automatically trigger background Douban/poster enrichment once if library has unscraped items!
    LaunchedEffect(allMedia.size) {
        if (!isAutoScraping && allMedia.isNotEmpty() &&
            allMedia.any { it.posterUrl.isNullOrBlank() && it.doubanRating <= 0.0 && it.serverId > 0L }
        ) {
            isAutoScraping = true
            libraryRepository.refreshAllLibraryMetadata(
                tmdbApiKey = settings.tmdbApiKey,
                onlyMissingMetadata = true,
                onProgress = { cur, total, title ->
                    androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                        scrapeProgress = if (total > 0) cur.toFloat() / total else 0f
                        scrapeStatusText = "正在自动拉取豆瓣评分与封面 ($cur/$total): $title"
                    }
                }
            )
            scrapeStatusText = null
            isAutoScraping = false
        }
    }

    val topShelfCandidates = remember(settings.topShelfMode, upNextItems, allMedia) {
        when (settings.topShelfMode) {
            TopShelfMode.UP_NEXT -> upNextItems.ifEmpty { allMedia.take(12) }
            TopShelfMode.RECENTLY_ADDED -> allMedia.take(15)
            TopShelfMode.HIDDEN -> emptyList()
        }
    }

    var spotlightItem by remember {
        mutableStateOf(topShelfCandidates.firstOrNull() ?: allMedia.firstOrNull())
    }
    var pendingFocusedItem by remember { mutableStateOf<MediaItemEntity?>(null) }

    LaunchedEffect(allMedia, topShelfCandidates) {
        if (spotlightItem == null || allMedia.none { it.id == spotlightItem?.id }) {
            spotlightItem = topShelfCandidates.firstOrNull() ?: allMedia.firstOrNull()
        }
    }

    LaunchedEffect(pendingFocusedItem?.id) {
        val candidate = pendingFocusedItem ?: return@LaunchedEffect
        if (candidate.id == spotlightItem?.id) return@LaunchedEffect
        delay(240L)
        spotlightItem = candidate
    }

    LaunchedEffect(allMedia.isEmpty()) {
        runCatching { entryFocusRequester.requestFocus() }
    }

    val onFocusItem: (MediaItemEntity) -> Unit = remember {
        { item -> pendingFocusedItem = item }
    }

    val backdropUrl = if (settings.showGridFanart) {
        spotlightItem?.backdropUrl ?: spotlightItem?.posterUrl
    } else {
        null
    }
    val backdropRequest = remember(backdropUrl) {
        backdropUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(640, 360)
                .crossfade(false)
                .build()
        }
    }

    val firstContentRequester = remember { FocusRequester() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(InfuseColors.BackgroundObsidian)
    ) {
        // Optional Infuse Fanart Backdrop (背景扇形图)
        if (backdropRequest != null) {
            AsyncImage(
                model = backdropRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(430.dp)
                    .drawWithCache {
                        val hBrush = Brush.horizontalGradient(
                            0.0f to InfuseColors.BackgroundObsidian.copy(alpha = 0.94f),
                            0.52f to InfuseColors.BackgroundObsidian.copy(alpha = 0.72f),
                            1.0f to InfuseColors.BackgroundObsidian.copy(alpha = 0.25f)
                        )
                        val vBrush = Brush.verticalGradient(
                            0.0f to InfuseColors.BackgroundObsidian.copy(alpha = 0.40f),
                            0.68f to InfuseColors.BackgroundObsidian.copy(alpha = 0.68f),
                            1.0f to InfuseColors.BackgroundObsidian
                        )
                        onDrawWithContent {
                            drawContent()
                            drawRect(hBrush)
                            drawRect(vBrush)
                        }
                    }
            )
        }

        if (allMedia.isEmpty()) {
            EmptyLibraryWelcomeCard(
                entryFocusRequester = entryFocusRequester,
                topBarFocusRequester = topBarFocusRequester,
                onNavigateToNasSetup = onNavigateToNasSetup,
                onSeedDemoLibrary = onSeedDemoLibrary,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 56.dp)
            )
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                // Infuse Category Filter Bar + Grid/List Toggle + One-Click Auto-Scrape
                InfuseLibraryFilterBar(
                    selectedCategory = selectedCategory,
                    moviesCount = movies.size,
                    tvSeriesCount = tvSeriesGroups.size,
                    collectionsCount = collections.size,
                    upNextCount = upNextItems.size,
                    viewMode = settings.libraryViewMode,
                    isScraping = isAutoScraping,
                    entryFocusRequester = entryFocusRequester,
                    topBarFocusRequester = topBarFocusRequester,
                    downContentRequester = firstContentRequester,
                    onSelectCategory = { cat ->
                        selectedCategory = cat
                        activeCollectionFilter = null
                    },
                    onToggleViewMode = {
                        val next = if (settings.libraryViewMode == LibraryViewMode.GRID) {
                            LibraryViewMode.LIST
                        } else {
                            LibraryViewMode.GRID
                        }
                        scope.launch { settingsRepository.updateLibraryViewMode(next) }
                    },
                    onTriggerAutoScrape = {
                        if (isAutoScraping) return@InfuseLibraryFilterBar
                        scope.launch {
                            isAutoScraping = true
                            val summary = libraryRepository.refreshAllLibraryMetadata(
                                tmdbApiKey = settings.tmdbApiKey,
                                onlyMissingMetadata = false,
                                onProgress = { cur, total, title ->
                                    androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                                        scrapeProgress = if (total > 0) cur.toFloat() / total else 0f
                                        scrapeStatusText = "联网拉取豆瓣评分与海报 ($cur/$total): $title"
                                    }
                                }
                            )
                            scrapeStatusText = "已完成豆瓣与海报刷新：成功更新 ${summary.metadataMatchedCount}/${summary.totalDiscovered} 项"
                            isAutoScraping = false
                        }
                    }
                )

                if (isAutoScraping || scrapeStatusText != null) {
                    Column(modifier = Modifier.padding(horizontal = 48.dp, vertical = 4.dp)) {
                        if (isAutoScraping) {
                            LinearProgressIndicator(
                                progress = { scrapeProgress },
                                modifier = Modifier.fillMaxWidth().height(3.dp),
                                color = InfuseColors.AmberPrimary
                            )
                        }
                        scrapeStatusText?.let {
                            Text(text = it, color = InfuseColors.AtmosCyan, fontSize = 12.sp)
                        }
                    }
                }

                // Active Category View
                val activeCol = activeCollectionFilter
                if (activeCol != null) {
                    CollectionDetailSubView(
                        collection = activeCol,
                        settings = settings,
                        firstContentRequester = firstContentRequester,
                        upFilterBarRequester = entryFocusRequester,
                        onBackToCollections = { activeCollectionFilter = null },
                        onFocusItem = onFocusItem,
                        onOpenDetail = onOpenMediaDetail
                    )
                } else {
                    when (selectedCategory) {
                        LibraryCategory.OVERVIEW -> InfuseOverviewShelfView(
                            spotlightItem = spotlightItem,
                            topShelfMode = settings.topShelfMode,
                            topShelfItems = topShelfCandidates,
                            movies = movies,
                            tvSeries = tvSeriesGroups,
                            collections = collections,
                            settings = settings,
                            firstContentRequester = firstContentRequester,
                            upFilterBarRequester = entryFocusRequester,
                            onFocusItem = onFocusItem,
                            onOpenDetail = onOpenMediaDetail,
                            onQuickPlay = onQuickPlayMedia,
                            onOpenCollection = { col ->
                                selectedCategory = LibraryCategory.COLLECTIONS
                                activeCollectionFilter = col
                            }
                        )

                        LibraryCategory.MOVIES -> InfuseGridOrListSection(
                            entries = movies.map { m ->
                                DisplayCardEntry(
                                    key = "mov_${m.id}",
                                    item = m,
                                    titleOverride = null,
                                    subtitleOverride = null,
                                    unwatchedCount = null,
                                    onClick = { onOpenMediaDetail(m.id) }
                                )
                            },
                            emptyText = "当前媒体库暂无电影，可在「NAS 文件」扫描共享目录",
                            settings = settings,
                            spotlightItem = spotlightItem,
                            firstContentRequester = firstContentRequester,
                            upFilterBarRequester = entryFocusRequester,
                            onFocusItem = onFocusItem
                        )

                        LibraryCategory.TV_SHOWS -> InfuseGridOrListSection(
                            entries = tvSeriesGroups.map { grp ->
                                DisplayCardEntry(
                                    key = "tv_${grp.seriesKey}",
                                    item = grp.representative,
                                    titleOverride = if (settings.useFullFileName) null else grp.title,
                                    subtitleOverride = "${grp.totalSeasons} 季 · 共 ${grp.totalEpisodes} 集" +
                                        (if (grp.representative.doubanRating > 0.0) " · 豆瓣 %.1f".format(grp.representative.doubanRating) else ""),
                                    unwatchedCount = grp.unwatchedCount,
                                    onClick = { onOpenMediaDetail(grp.nextTargetEpisode.id) }
                                )
                            },
                            emptyText = "当前媒体库暂无电视剧集",
                            settings = settings,
                            spotlightItem = spotlightItem,
                            firstContentRequester = firstContentRequester,
                            upFilterBarRequester = entryFocusRequester,
                            onFocusItem = onFocusItem
                        )

                        LibraryCategory.COLLECTIONS -> InfuseGridOrListSection(
                            entries = collections.map { col ->
                                DisplayCardEntry(
                                    key = "col_${col.name}",
                                    item = col.representative,
                                    titleOverride = col.name,
                                    subtitleOverride = "合集 · 共 ${col.movies.size} 部影片",
                                    unwatchedCount = col.movies.count { !it.isWatched },
                                    onClick = { activeCollectionFilter = col }
                                )
                            },
                            emptyText = "暂未发现多部系列电影合集（联网刮削后会自动按系列归类合集）",
                            settings = settings,
                            spotlightItem = spotlightItem,
                            firstContentRequester = firstContentRequester,
                            upFilterBarRequester = entryFocusRequester,
                            onFocusItem = onFocusItem
                        )

                        LibraryCategory.UP_NEXT -> InfuseGridOrListSection(
                            entries = upNextItems.map { item ->
                                DisplayCardEntry(
                                    key = "up_${item.id}",
                                    item = item,
                                    titleOverride = null,
                                    subtitleOverride = item.episodeTag?.let { "待看下一集 · $it" } ?: "继续观看",
                                    unwatchedCount = null,
                                    onClick = { onQuickPlayMedia(item.id) }
                                )
                            },
                            emptyText = "「下一个清单」为空，播放任意电影或剧集后会自动在此续接下一集",
                            settings = settings,
                            spotlightItem = spotlightItem,
                            firstContentRequester = firstContentRequester,
                            upFilterBarRequester = entryFocusRequester,
                            onFocusItem = onFocusItem
                        )
                    }
                }
            }
        }
    }
}

private data class DisplayCardEntry(
    val key: String,
    val item: MediaItemEntity,
    val titleOverride: String?,
    val subtitleOverride: String?,
    val unwatchedCount: Int?,
    val onClick: () -> Unit
)

@Composable
private fun InfuseLibraryFilterBar(
    selectedCategory: LibraryCategory,
    moviesCount: Int,
    tvSeriesCount: Int,
    collectionsCount: Int,
    upNextCount: Int,
    viewMode: LibraryViewMode,
    isScraping: Boolean,
    entryFocusRequester: FocusRequester,
    topBarFocusRequester: FocusRequester,
    downContentRequester: FocusRequester,
    onSelectCategory: (LibraryCategory) -> Unit,
    onToggleViewMode: () -> Unit,
    onTriggerAutoScrape: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 48.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LibraryCategory.entries.forEachIndexed { idx, category ->
                val countSuffix = when (category) {
                    LibraryCategory.OVERVIEW -> ""
                    LibraryCategory.MOVIES -> " ($moviesCount)"
                    LibraryCategory.TV_SHOWS -> " ($tvSeriesCount)"
                    LibraryCategory.COLLECTIONS -> " ($collectionsCount)"
                    LibraryCategory.UP_NEXT -> if (upNextCount > 0) " ($upNextCount)" else ""
                }
                TvFocusButton(
                    text = "${category.label}$countSuffix",
                    isSelected = selectedCategory == category,
                    contentPadding = PaddingValues(horizontal = 15.dp, vertical = 8.dp),
                    onClick = { onSelectCategory(category) },
                    modifier = (if (idx == 0) Modifier.focusRequester(entryFocusRequester) else Modifier)
                        .focusProperties {
                            up = topBarFocusRequester
                            down = downContentRequester
                        }
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TvFocusButton(
                text = if (viewMode == LibraryViewMode.GRID) "切换清单视图" else "切换海报网格",
                icon = if (viewMode == LibraryViewMode.GRID) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                onClick = onToggleViewMode,
                modifier = Modifier.focusProperties {
                    up = topBarFocusRequester
                    down = downContentRequester
                }
            )
            TvFocusButton(
                text = if (isScraping) "豆瓣刮削中..." else "自动刮削豆瓣海报",
                icon = Icons.Default.CloudSync,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                onClick = onTriggerAutoScrape,
                modifier = Modifier.focusProperties {
                    up = topBarFocusRequester
                    down = downContentRequester
                }
            )
        }
    }
}

@Composable
private fun InfuseOverviewShelfView(
    spotlightItem: MediaItemEntity?,
    topShelfMode: TopShelfMode,
    topShelfItems: List<MediaItemEntity>,
    movies: List<MediaItemEntity>,
    tvSeries: List<TvSeriesGroup>,
    collections: List<MovieCollectionGroup>,
    settings: AppSettings,
    firstContentRequester: FocusRequester,
    upFilterBarRequester: FocusRequester,
    onFocusItem: (MediaItemEntity) -> Unit,
    onOpenDetail: (Long) -> Unit,
    onQuickPlay: (Long) -> Unit,
    onOpenCollection: (MovieCollectionGroup) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        // 1. Infuse Top Shelf (顶部媒体架: 最近观看/下一个清单 或 最近新增)
        if (topShelfMode != TopShelfMode.HIDDEN && spotlightItem != null) {
            item(key = "top_shelf_hero") {
                TopShelfHeroBanner(
                    item = spotlightItem,
                    shelfLabel = topShelfMode.label,
                    settings = settings,
                    firstContentRequester = firstContentRequester,
                    upFilterBarRequester = upFilterBarRequester,
                    onPlay = { onQuickPlay(spotlightItem.id) },
                    onDetails = { onOpenDetail(spotlightItem.id) }
                )
            }

            if (topShelfItems.isNotEmpty()) {
                item(key = "top_shelf_row") {
                    SectionTitle(topShelfMode.label)
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 48.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        items(topShelfItems, key = { "shelf_${it.id}" }) { media ->
                            InfuseContinueWatchingCard(
                                item = media,
                                settings = settings,
                                onFocused = onFocusItem,
                                onClick = {
                                    if (topShelfMode == TopShelfMode.UP_NEXT) onQuickPlay(media.id)
                                    else onOpenDetail(media.id)
                                }
                            )
                        }
                    }
                }
            }
        }

        // 2. Movies Row
        if (movies.isNotEmpty()) {
            item(key = "overview_movies") {
                val isFirstSection = topShelfMode == TopShelfMode.HIDDEN
                SectionTitle("电影 (${movies.size})")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    itemsIndexed(movies.take(20), key = { _, it -> "ov_mov_${it.id}" }) { idx, media ->
                        InfusePosterCard(
                            item = media,
                            settings = settings,
                            onFocused = onFocusItem,
                            onClick = { onOpenDetail(media.id) },
                            modifier = if (isFirstSection && idx == 0) {
                                Modifier
                                    .focusRequester(firstContentRequester)
                                    .focusProperties { up = upFilterBarRequester }
                            } else if (isFirstSection) {
                                Modifier.focusProperties { up = upFilterBarRequester }
                            } else {
                                Modifier
                            }
                        )
                    }
                }
            }
        }

        // 3. Aggregated TV Series Row
        if (tvSeries.isNotEmpty()) {
            item(key = "overview_tv") {
                val isFirstSection = topShelfMode == TopShelfMode.HIDDEN && movies.isEmpty()
                SectionTitle("剧集 (${tvSeries.size})")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    itemsIndexed(tvSeries, key = { _, it -> "ov_tv_${it.seriesKey}" }) { idx, grp ->
                        InfusePosterCard(
                            item = grp.representative,
                            settings = settings,
                            titleOverride = if (settings.useFullFileName) null else grp.title,
                            subtitleOverride = "${grp.totalSeasons} 季 · ${grp.totalEpisodes} 集",
                            unwatchedCount = grp.unwatchedCount,
                            onFocused = onFocusItem,
                            onClick = { onOpenDetail(grp.nextTargetEpisode.id) },
                            modifier = if (isFirstSection && idx == 0) {
                                Modifier
                                    .focusRequester(firstContentRequester)
                                    .focusProperties { up = upFilterBarRequester }
                            } else {
                                Modifier
                            }
                        )
                    }
                }
            }
        }

        // 4. Collections Row
        if (collections.isNotEmpty()) {
            item(key = "overview_collections") {
                SectionTitle("合集 (${collections.size})")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(collections, key = { "ov_col_${it.name}" }) { col ->
                        InfusePosterCard(
                            item = col.representative,
                            settings = settings,
                            titleOverride = col.name,
                            subtitleOverride = "共 ${col.movies.size} 部影片",
                            unwatchedCount = col.movies.count { !it.isWatched },
                            onFocused = onFocusItem,
                            onClick = { onOpenCollection(col) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopShelfHeroBanner(
    item: MediaItemEntity,
    shelfLabel: String,
    settings: AppSettings,
    firstContentRequester: FocusRequester,
    upFilterBarRequester: FocusRequester,
    onPlay: () -> Unit,
    onDetails: () -> Unit
) {
    val hideEpisodeSpoiler = settings.hideSpoilers && item.isTvShow && !item.isWatched && !item.episodeOverview.isNullOrBlank()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 48.dp, end = 48.dp, top = 4.dp, bottom = 6.dp)
            .widthIn(max = 680.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FormatBadgePill(shelfLabel)
            if (item.doubanRating > 0.0) {
                DoubanScorePill(doubanRating = item.doubanRating, doubanVotes = item.doubanVotes, showVotes = true)
            }
            item.badges.take(4).forEach { FormatBadgePill(it) }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = item.displayTitle(settings),
            color = Color.White,
            fontSize = 32.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        val metaLine = buildList {
            item.episodeTag?.let { tag ->
                val epName = if (!hideEpisodeSpoiler && !item.episodeTitle.isNullOrBlank()) " ${item.episodeTitle}" else ""
                add("$tag$epName")
            }
            item.year?.let { add("${it}年") }
            item.runtimeMinutes?.let { add("${it} 分钟") }
            if (item.rating > 0.0) add("TMDB ★ %.1f".format(item.rating))
            if (item.genres.isNotEmpty()) add(item.genres.take(3).joinToString(" / "))
        }.joinToString("  ·  ")

        if (metaLine.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = metaLine,
                color = InfuseColors.AmberGlow,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        }

        val summary = if (hideEpisodeSpoiler) {
            item.overview.ifBlank { "已启用未看剧集防剧透保护，单集详细剧情已隐藏。" }
        } else {
            item.episodeOverview?.takeIf { it.isNotBlank() } ?: item.overview
        }
        if (summary.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = summary,
                color = InfuseColors.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 650.dp)
            )
        }

        Spacer(Modifier.height(14.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvFocusButton(
                text = when {
                    item.lastPositionMs > 5_000L -> "继续播放"
                    item.isTvShow && item.episodeTag != null -> "播放 ${item.episodeTag}"
                    else -> "立即播放"
                },
                icon = Icons.Default.PlayArrow,
                isPrimary = true,
                onClick = onPlay,
                modifier = Modifier
                    .focusRequester(firstContentRequester)
                    .focusProperties { up = upFilterBarRequester }
            )
            TvFocusButton(
                text = if (item.isTvShow) "选集与演职员详情" else "详情与演职员",
                onClick = onDetails,
                modifier = Modifier.focusProperties { up = upFilterBarRequester }
            )
        }
    }
}

/**
 * Renders either the 5-column Infuse Poster Grid or the Split-Pane Infuse List View!
 */
@Composable
private fun InfuseGridOrListSection(
    entries: List<DisplayCardEntry>,
    emptyText: String,
    settings: AppSettings,
    spotlightItem: MediaItemEntity?,
    firstContentRequester: FocusRequester,
    upFilterBarRequester: FocusRequester,
    onFocusItem: (MediaItemEntity) -> Unit
) {
    if (entries.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(emptyText, color = InfuseColors.TextSecondary, fontSize = 15.sp)
        }
        return
    }

    if (settings.libraryViewMode == LibraryViewMode.GRID) {
        val rows = remember(entries) { entries.chunked(5) }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            itemsIndexed(rows, key = { idx, row -> "grid_row_${idx}_${row.first().key}" }) { rowIdx, rowEntries ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    rowEntries.forEachIndexed { colIdx, entry ->
                        InfusePosterCard(
                            item = entry.item,
                            settings = settings,
                            titleOverride = entry.titleOverride,
                            subtitleOverride = entry.subtitleOverride,
                            unwatchedCount = entry.unwatchedCount,
                            onFocused = onFocusItem,
                            onClick = entry.onClick,
                            modifier = when {
                                rowIdx == 0 && colIdx == 0 -> Modifier
                                    .focusRequester(firstContentRequester)
                                    .focusProperties { up = upFilterBarRequester }
                                rowIdx == 0 -> Modifier.focusProperties { up = upFilterBarRequester }
                                else -> Modifier
                            }
                        )
                    }
                }
            }
        }
    } else {
        // Infuse Split-Pane List View (左侧清单 + 右侧实时海报详情预览)
        val previewItem = spotlightItem?.takeIf { sp -> entries.any { it.item.id == sp.id } }
            ?: entries.first().item
        val context = LocalContext.current

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 48.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(26.dp)
        ) {
            LazyColumn(
                modifier = Modifier
                    .weight(1.25f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(entries, key = { _, e -> "list_${e.key}" }) { index, entry ->
                    val displayCopy = if (entry.titleOverride != null) {
                        entry.item.copy(title = entry.titleOverride)
                    } else {
                        entry.item
                    }
                    InfuseListViewRow(
                        item = displayCopy,
                        settings = settings,
                        subtitleNote = entry.subtitleOverride ?: entry.item.genres.joinToString(" / "),
                        onFocused = onFocusItem,
                        onClick = entry.onClick,
                        modifier = if (index == 0) {
                            Modifier
                                .focusRequester(firstContentRequester)
                                .focusProperties { up = upFilterBarRequester }
                        } else {
                            Modifier
                        }
                    )
                }
            }

            // Right Live Preview Card
            Surface(
                modifier = Modifier
                    .weight(0.85f)
                    .fillMaxHeight(),
                shape = RoundedCornerShape(18.dp),
                color = InfuseColors.SurfaceDark.copy(alpha = 0.90f),
                border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
            ) {
                Column(modifier = Modifier.padding(22.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Box(
                            modifier = Modifier
                                .width(116.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(InfuseColors.SurfaceElevated)
                                .border(1.dp, InfuseColors.BorderSubtle, RoundedCornerShape(12.dp))
                        ) {
                            val posterReq = remember(previewItem.posterUrl) {
                                previewItem.posterUrl?.takeIf { it.isNotBlank() }?.let { url ->
                                    ImageRequest.Builder(context).data(url).size(240, 360).crossfade(false).build()
                                }
                            }
                            if (posterReq != null) {
                                AsyncImage(
                                    model = posterReq,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = previewItem.displayTitle(settings),
                                color = Color.White,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (previewItem.doubanRating > 0.0) {
                                    DoubanScorePill(previewItem.doubanRating)
                                }
                                previewItem.year?.let { FormatBadgePill("${it}年") }
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                previewItem.badges.take(3).forEach { FormatBadgePill(it) }
                            }
                            if (previewItem.genres.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = previewItem.genres.joinToString(" · "),
                                    color = InfuseColors.AmberGlow,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    val hideSpoiler = settings.hideSpoilers && previewItem.isTvShow && !previewItem.isWatched
                    Text(
                        text = if (hideSpoiler && !previewItem.episodeOverview.isNullOrBlank()) {
                            "未观看单集已开启防剧透隐藏简介。\n\n剧集总览：${previewItem.overview}"
                        } else {
                            previewItem.overview
                        },
                        color = InfuseColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        maxLines = 7,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CollectionDetailSubView(
    collection: MovieCollectionGroup,
    settings: AppSettings,
    firstContentRequester: FocusRequester,
    upFilterBarRequester: FocusRequester,
    onBackToCollections: () -> Unit,
    onFocusItem: (MediaItemEntity) -> Unit,
    onOpenDetail: (Long) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 48.dp, vertical = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            TvFocusButton(
                text = "返回全部合集",
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                onClick = onBackToCollections,
                modifier = Modifier
                    .focusRequester(firstContentRequester)
                    .focusProperties { up = upFilterBarRequester }
            )
            Text(
                text = "${collection.name} (${collection.movies.size} 部影片)",
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(18.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            items(collection.movies, key = { "col_item_${it.id}" }) { movie ->
                InfusePosterCard(
                    item = movie,
                    settings = settings,
                    onFocused = onFocusItem,
                    onClick = { onOpenDetail(movie.id) }
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        color = InfuseColors.TextPrimary,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 48.dp, bottom = 10.dp)
    )
}

@Composable
private fun EmptyLibraryWelcomeCard(
    entryFocusRequester: FocusRequester,
    topBarFocusRequester: FocusRequester,
    onNavigateToNasSetup: () -> Unit,
    onSeedDemoLibrary: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(0.82f),
        shape = RoundedCornerShape(24.dp),
        color = InfuseColors.SurfaceDark,
        border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(36.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FormatBadgePill("局域网 NAS 自动发现")
                FormatBadgePill("豆瓣自动评分 & 海报")
                FormatBadgePill("4K Dolby Vision & Atmos")
                FormatBadgePill("电影 / 剧集 / 合集")
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = "欢迎使用 tv_for_nas",
                color = Color.White,
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Infuse 风格 Android TV 家庭影院中心。支持一键自动搜索局域网内的 NAS 共享网盘（无需手动输入 IP 与目录名），自动联网拉取豆瓣评分、中文海报与演职员，支持电影/剧集季集聚合、防剧透模糊与 4K 杜比源码直通。",
                color = InfuseColors.TextSecondary,
                fontSize = 15.sp,
                lineHeight = 23.sp
            )
            Spacer(Modifier.height(26.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TvFocusButton(
                    text = "自动搜索局域网共享网盘 (NAS)",
                    icon = Icons.Default.AddLink,
                    isPrimary = true,
                    onClick = onNavigateToNasSetup,
                    modifier = Modifier
                        .focusRequester(entryFocusRequester)
                        .focusProperties { up = topBarFocusRequester }
                )
                TvFocusButton(
                    text = "加载 4K 电影与剧集演示库（含豆瓣评分与防剧透演示）",
                    icon = Icons.Default.AutoAwesome,
                    onClick = onSeedDemoLibrary,
                    modifier = Modifier.focusProperties { up = topBarFocusRequester }
                )
            }
        }
    }
}
