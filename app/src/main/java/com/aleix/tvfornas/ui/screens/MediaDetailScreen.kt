package com.aleix.tvfornas.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.aleix.tvfornas.data.local.CastMemberInfo
import com.aleix.tvfornas.data.local.MediaItemEntity
import com.aleix.tvfornas.data.local.MediaLibraryRepository
import com.aleix.tvfornas.data.metadata.ManualMetadataCandidate
import com.aleix.tvfornas.data.settings.AppSettings
import com.aleix.tvfornas.data.subtitle.OnlineSubtitleRepository
import com.aleix.tvfornas.ui.components.DoubanScorePill
import com.aleix.tvfornas.ui.components.FormatBadgePill
import com.aleix.tvfornas.ui.components.OnlineSubtitleDialog
import com.aleix.tvfornas.ui.components.TvFocusButton
import com.aleix.tvfornas.ui.components.formatDurationMs
import com.aleix.tvfornas.ui.components.formatFileSize
import com.aleix.tvfornas.ui.theme.InfuseColors
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaDetailScreen(
    mediaItem: MediaItemEntity?,
    settings: AppSettings,
    libraryRepository: MediaLibraryRepository,
    subtitleRepository: OnlineSubtitleRepository,
    onPlayMedia: (mediaId: Long, startFromBeginning: Boolean) -> Unit,
    onSelectEpisode: (mediaId: Long) -> Unit,
    onToggleWatched: (MediaItemEntity) -> Unit,
    onAttachSubtitlePath: (String) -> Unit,
    onBack: () -> Unit
) {
    if (mediaItem == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(InfuseColors.BackgroundObsidian),
            contentAlignment = Alignment.Center
        ) {
            Text("正在加载影片信息...", color = InfuseColors.TextSecondary)
        }
        return
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    var showSubtitleDialog by remember { mutableStateOf(false) }
    var showDoubanMatchDialog by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    val primaryActionRequester = remember { FocusRequester() }

    // Observe all episodes of this TV series (empty for movies)
    val episodesFlow = remember(mediaItem.isTvShow, mediaItem.effectiveSeriesKey, mediaItem.title) {
        if (mediaItem.isTvShow) {
            libraryRepository.observeSeriesEpisodes(mediaItem.effectiveSeriesKey, mediaItem.title)
        } else {
            flowOf(emptyList())
        }
    }
    val seriesEpisodes by episodesFlow.collectAsState(initial = emptyList())

    // Automatically identify the next unwatched episode in the series (Infuse Auto-Highlight Next Episode!)
    val nextUnwatchedEpisode = remember(seriesEpisodes) {
        seriesEpisodes.firstOrNull { !it.isWatched }
    }

    val seasonsMap = remember(seriesEpisodes) {
        seriesEpisodes.groupBy { it.season ?: 1 }.toSortedMap()
    }
    val availableSeasons = remember(seasonsMap) { seasonsMap.keys.toList() }

    var selectedSeason by remember(mediaItem.id, nextUnwatchedEpisode?.id, availableSeasons) {
        val targetSeason = if (mediaItem.isWatched && nextUnwatchedEpisode != null) {
            nextUnwatchedEpisode.season ?: 1
        } else {
            mediaItem.season ?: availableSeasons.firstOrNull() ?: 1
        }
        mutableIntStateOf(targetSeason)
    }

    val currentSeasonEpisodes = remember(seasonsMap, selectedSeason) {
        seasonsMap[selectedSeason].orEmpty()
    }

    LaunchedEffect(mediaItem.id, nextUnwatchedEpisode?.id) {
        runCatching { primaryActionRequester.requestFocus() }
    }

    val backdrop = mediaItem.backdropUrl ?: mediaItem.posterUrl
    val backdropReq = remember(backdrop) {
        backdrop?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(800, 450)
                .crossfade(false)
                .build()
        }
    }
    val posterReq = remember(mediaItem.posterUrl) {
        mediaItem.posterUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(300, 450)
                .crossfade(false)
                .build()
        }
    }

    val hideCurrentEpisodeSpoiler = settings.hideSpoilers &&
        mediaItem.isTvShow &&
        !mediaItem.isWatched &&
        !mediaItem.episodeOverview.isNullOrBlank()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(InfuseColors.BackgroundObsidian)
    ) {
        // Fullscreen dimmed cinema backdrop with single-pass cached gradients for 60fps TV rendering
        if (backdropReq != null) {
            AsyncImage(
                model = backdropReq,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val hGradient = Brush.horizontalGradient(
                            0.0f to InfuseColors.BackgroundObsidian.copy(alpha = 0.96f),
                            0.55f to InfuseColors.BackgroundObsidian.copy(alpha = 0.86f),
                            1.0f to InfuseColors.BackgroundObsidian.copy(alpha = 0.56f)
                        )
                        val vGradient = Brush.verticalGradient(
                            0.0f to InfuseColors.BackgroundObsidian.copy(alpha = 0.46f),
                            0.72f to InfuseColors.BackgroundObsidian.copy(alpha = 0.88f),
                            1.0f to InfuseColors.BackgroundObsidian
                        )
                        onDrawWithContent {
                            drawContent()
                            drawRect(hGradient)
                            drawRect(vGradient)
                        }
                    }
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 52.dp, vertical = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvFocusButton(
                    text = "返回媒体库",
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    onClick = onBack
                )

                if (!mediaItem.collectionName.isNullOrBlank()) {
                    FormatBadgePill("所属合集：${mediaItem.collectionName}")
                }
            }

            Spacer(Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(34.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Left 2:3 Poster Cover
                Box(
                    modifier = Modifier
                        .width(210.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(InfuseColors.SurfaceElevated)
                        .border(1.dp, InfuseColors.BorderSubtle, RoundedCornerShape(16.dp))
                ) {
                    if (posterReq != null) {
                        AsyncImage(
                            model = posterReq,
                            contentDescription = mediaItem.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(Modifier.fillMaxSize().padding(18.dp), contentAlignment = Alignment.BottomStart) {
                            Text(
                                text = mediaItem.title,
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Right Infuse Metadata, Ratings & Controls
                Column(modifier = Modifier.weight(1f)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (mediaItem.doubanRating > 0.0) {
                            DoubanScorePill(
                                doubanRating = mediaItem.doubanRating,
                                doubanVotes = mediaItem.doubanVotes,
                                showVotes = true
                            )
                        }
                        mediaItem.badges.forEach { badge ->
                            FormatBadgePill(badge = badge)
                        }
                        if (!mediaItem.externalSubtitlePath.isNullOrBlank()) {
                            FormatBadgePill(badge = "已挂载外挂字幕")
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Text(
                        text = mediaItem.displayTitle(settings),
                        color = Color.White,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (!mediaItem.originalTitle.isNullOrBlank() && mediaItem.originalTitle != mediaItem.title) {
                        Text(
                            text = mediaItem.originalTitle,
                            color = InfuseColors.TextMuted,
                            fontSize = 14.sp
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    val infoRow = buildList {
                        mediaItem.episodeTag?.let { tag ->
                            val epTitle = if (!hideCurrentEpisodeSpoiler && !mediaItem.episodeTitle.isNullOrBlank()) {
                                " · ${mediaItem.episodeTitle}"
                            } else {
                                ""
                            }
                            add("$tag$epTitle")
                        }
                        mediaItem.year?.let { add("${it}年") }
                        mediaItem.runtimeMinutes?.let { add("${it} 分钟") }
                        if (mediaItem.rating > 0.0) add("TMDB ★ %.1f".format(mediaItem.rating))
                        if (mediaItem.genres.isNotEmpty()) add(mediaItem.genres.joinToString(" / "))
                    }.joinToString("   ·   ")

                    if (infoRow.isNotEmpty()) {
                        Text(
                            text = infoRow,
                            color = InfuseColors.AmberGlow,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(10.dp))
                    }

                    val displayedOverview = when {
                        hideCurrentEpisodeSpoiler -> buildString {
                            append("【防剧透保护已开启】当前单集尚未观看，已自动隐藏单集剧情梗概。")
                            if (mediaItem.overview.isNotBlank()) {
                                append("\n剧集总简介：")
                                append(mediaItem.overview)
                            }
                        }
                        !mediaItem.episodeOverview.isNullOrBlank() ->
                            "${mediaItem.episodeOverview}\n\n剧集总简介：${mediaItem.overview}"
                        mediaItem.overview.isNotBlank() -> mediaItem.overview
                        else -> "暂无剧情简介，可点击下方「匹配豆瓣封面」自动拉取中文简介与演职员。"
                    }

                    Text(
                        text = displayedOverview,
                        color = InfuseColors.TextSecondary,
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(Modifier.height(10.dp))

                    Text(
                        text = "文件源：${mediaItem.fileName}  (${formatFileSize(mediaItem.fileSizeBytes)})",
                        color = InfuseColors.TextMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    toastMessage?.let { msg ->
                        Spacer(Modifier.height(6.dp))
                        Text(text = msg, color = InfuseColors.SuccessGreen, fontSize = 13.sp)
                    }

                    Spacer(Modifier.height(18.dp))

                    val hasResume = mediaItem.lastPositionMs > 5_000L
                    val promoteNextEp = mediaItem.isTvShow &&
                        mediaItem.isWatched &&
                        nextUnwatchedEpisode != null &&
                        nextUnwatchedEpisode.id != mediaItem.id

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (promoteNextEp && nextUnwatchedEpisode != null) {
                            // Auto-highlighted "Play Next Episode" button right after finishing previous episode!
                            TvFocusButton(
                                text = "播放下一集 (${nextUnwatchedEpisode.episodeTag ?: nextUnwatchedEpisode.title})",
                                icon = Icons.Default.SkipNext,
                                isPrimary = true,
                                onClick = { onPlayMedia(nextUnwatchedEpisode.id, false) },
                                modifier = Modifier.focusRequester(primaryActionRequester)
                            )
                            TvFocusButton(
                                text = "重播本集 (${mediaItem.episodeTag ?: "当前集"})",
                                icon = Icons.Default.Replay,
                                onClick = { onPlayMedia(mediaItem.id, true) }
                            )
                        } else {
                            TvFocusButton(
                                text = when {
                                    hasResume -> "继续播放 (${formatDurationMs(mediaItem.lastPositionMs)})"
                                    mediaItem.episodeTag != null -> "立即播放 ${mediaItem.episodeTag}"
                                    else -> "立即播放"
                                },
                                icon = Icons.Default.PlayArrow,
                                isPrimary = true,
                                onClick = { onPlayMedia(mediaItem.id, false) },
                                modifier = Modifier.focusRequester(primaryActionRequester)
                            )

                            if (hasResume) {
                                TvFocusButton(
                                    text = "从头播放",
                                    icon = Icons.Default.Replay,
                                    onClick = { onPlayMedia(mediaItem.id, true) }
                                )
                            }
                        }

                        TvFocusButton(
                            text = "在线搜字幕",
                            icon = Icons.Default.Subtitles,
                            onClick = { showSubtitleDialog = true }
                        )

                        TvFocusButton(
                            text = if (mediaItem.isWatched) "标记未看" else "标记已看",
                            icon = Icons.Default.CheckCircle,
                            onClick = { onToggleWatched(mediaItem) }
                        )

                        TvFocusButton(
                            text = "匹配豆瓣封面",
                            icon = Icons.Default.ImageSearch,
                            onClick = { showDoubanMatchDialog = true }
                        )
                    }
                }
            }

            // Infuse TV Season & Episode Strip (季/集结构 + 防剧透模糊 + 自动高亮下一集)
            if (mediaItem.isTvShow && seriesEpisodes.isNotEmpty()) {
                Spacer(Modifier.height(26.dp))
                SeasonEpisodeSection(
                    availableSeasons = availableSeasons,
                    selectedSeason = selectedSeason,
                    episodes = currentSeasonEpisodes,
                    currentMediaId = mediaItem.id,
                    nextUnwatchedId = nextUnwatchedEpisode?.id,
                    settings = settings,
                    onSelectSeason = { selectedSeason = it },
                    onEpisodeClicked = { clickedEp ->
                        if (clickedEp.id == mediaItem.id) {
                            onPlayMedia(clickedEp.id, false)
                        } else {
                            onSelectEpisode(clickedEp.id)
                        }
                    }
                )
            }

            // Infuse Cast & Crew Portraits Row (演职员头像与角色)
            val castList = remember(mediaItem.castJson) { mediaItem.castMembers }
            if (castList.isNotEmpty()) {
                Spacer(Modifier.height(24.dp))
                Text(
                    text = "演职员 (${castList.size})",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(12.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    contentPadding = PaddingValues(end = 16.dp)
                ) {
                    items(castList, key = { "${it.name}_${it.role}" }) { member ->
                        CastMemberCard(member = member)
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
        }
    }

    if (showSubtitleDialog) {
        OnlineSubtitleDialog(
            mediaItem = mediaItem,
            settings = settings,
            subtitleRepository = subtitleRepository,
            onSubtitleDownloaded = { downloaded ->
                onAttachSubtitlePath(downloaded.localFilePath)
                toastMessage = "已挂载 UTF-8 字幕：${downloaded.displayTitle}（进入播放后自动生效）"
                showSubtitleDialog = false
            },
            onDismiss = { showSubtitleDialog = false }
        )
    }

    if (showDoubanMatchDialog) {
        ManualDoubanMatchDialog(
            initialQuery = mediaItem.title,
            libraryRepository = libraryRepository,
            onSelectCandidate = { candidate ->
                scope.launch {
                    val ok = libraryRepository.applyManualDoubanMatch(mediaItem.id, candidate.externalId)
                    toastMessage = if (ok) {
                        "已更新为豆瓣条目《${candidate.title}》的评分、海报与演职员"
                    } else {
                        "拉取豆瓣条目详情失败，请稍后重试"
                    }
                    showDoubanMatchDialog = false
                }
            },
            onDismiss = { showDoubanMatchDialog = false }
        )
    }
}

@Composable
private fun SeasonEpisodeSection(
    availableSeasons: List<Int>,
    selectedSeason: Int,
    episodes: List<MediaItemEntity>,
    currentMediaId: Long,
    nextUnwatchedId: Long?,
    settings: AppSettings,
    onSelectSeason: (Int) -> Unit,
    onEpisodeClicked: (MediaItemEntity) -> Unit
) {
    val listState = rememberLazyListState()

    // Scroll episode strip automatically so the highlighted Next Episode or Current Episode is visible!
    LaunchedEffect(selectedSeason, nextUnwatchedId, currentMediaId, episodes.size) {
        val targetId = nextUnwatchedId ?: currentMediaId
        val targetIdx = episodes.indexOfFirst { it.id == targetId }
        if (targetIdx > 0) {
            runCatching { listState.scrollToItem((targetIdx - 1).coerceAtLeast(0)) }
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "季与剧集",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                if (availableSeasons.size > 1) {
                    availableSeasons.forEach { seasonNum ->
                        TvFocusButton(
                            text = "第 $seasonNum 季",
                            isSelected = seasonNum == selectedSeason,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            onClick = { onSelectSeason(seasonNum) }
                        )
                    }
                } else {
                    FormatBadgePill("第 $selectedSeason 季 · 共 ${episodes.size} 集")
                }
            }

            val unwatchedCount = episodes.count { !it.isWatched }
            Text(
                text = if (unwatchedCount > 0) "待看 $unwatchedCount 集 · 已自动高亮下一集" else "本季已全部看完",
                color = InfuseColors.AmberGlow,
                fontSize = 13.sp
            )
        }

        Spacer(Modifier.height(12.dp))

        LazyRow(
            state = listState,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = 4.dp, end = 16.dp)
        ) {
            items(episodes, key = { "ep_card_${it.id}" }) { ep ->
                EpisodeSelectorCard(
                    episode = ep,
                    isCurrent = ep.id == currentMediaId,
                    isNextHighlight = ep.id == nextUnwatchedId,
                    settings = settings,
                    onClick = { onEpisodeClicked(ep) }
                )
            }
        }
    }
}

@Composable
private fun EpisodeSelectorCard(
    episode: MediaItemEntity,
    isCurrent: Boolean,
    isNextHighlight: Boolean,
    settings: AppSettings,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }

    val blurSpoiler = settings.hideSpoilers && !episode.isWatched
    val rawStill = episode.episodeStillUrl ?: episode.backdropUrl ?: episode.posterUrl

    val stillReq = remember(rawStill, blurSpoiler) {
        rawStill?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(
                    if (blurSpoiler) 24 else 320,
                    if (blurSpoiler) 14 else 180
                )
                .crossfade(false)
                .build()
        }
    }

    val borderColor = when {
        isFocused -> InfuseColors.AmberGlow
        isNextHighlight -> InfuseColors.AmberPrimary
        isCurrent -> InfuseColors.AtmosCyan
        else -> InfuseColors.BorderSubtle
    }

    Surface(
        modifier = Modifier
            .width(248.dp)
            .graphicsLayer {
                val s = if (isFocused) 1.04f else 1f
                scaleX = s
                scaleY = s
            }
            .onFocusChanged { isFocused = it.hasFocus }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        shape = RoundedCornerShape(14.dp),
        color = if (isFocused) Color(0xFF232C40) else InfuseColors.SurfaceDark,
        border = BorderStroke(
            width = if (isFocused || isNextHighlight) 2.5.dp else 1.dp,
            color = borderColor
        )
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(InfuseColors.SurfaceElevated)
            ) {
                if (stillReq != null) {
                    AsyncImage(
                        model = stillReq,
                        contentDescription = episode.episodeTag,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    if (blurSpoiler) Color(0x80090B10) else Color.Transparent,
                                    Color(0xD9090B10)
                                )
                            )
                        )
                )

                // Top-left status badge ("下一集" / "防剧透")
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isNextHighlight) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(InfuseColors.AmberPrimary)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "▶ 下一集",
                                color = Color(0xFF0E1117),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    } else if (isCurrent) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xCC1B263B))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "当前集",
                                color = InfuseColors.AtmosCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (blurSpoiler) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xB3090B10))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.VisibilityOff,
                                contentDescription = null,
                                tint = InfuseColors.TextSecondary,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text("防剧透", color = InfuseColors.TextSecondary, fontSize = 10.sp)
                        }
                    }
                }

                // Top-right watched indicator
                if (settings.showWatchedIndicators) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                    ) {
                        if (episode.isWatched) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "已观看",
                                tint = InfuseColors.AmberPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        } else if (episode.lastPositionMs == 0L) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(InfuseColors.AmberPrimary)
                            )
                        }
                    }
                }

                Text(
                    text = "${episode.episodeTag ?: "单集"}${if (isCurrent) " · 按确定播放" else ""}",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                )

                if (episode.progressFraction > 0.01f) {
                    LinearProgressIndicator(
                        progress = { episode.progressFraction },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(3.dp),
                        color = InfuseColors.AmberPrimary,
                        trackColor = Color(0x55FFFFFF)
                    )
                }
            }

            Column(modifier = Modifier.padding(10.dp)) {
                val epName = when {
                    blurSpoiler -> "第 ${episode.episode ?: 1} 集"
                    !episode.episodeTitle.isNullOrBlank() -> episode.episodeTitle
                    else -> episode.displayTitle(settings)
                }
                Text(
                    text = epName,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                val epDesc = when {
                    blurSpoiler && !episode.episodeOverview.isNullOrBlank() -> "未看剧集已隐藏剧透简介"
                    !episode.episodeOverview.isNullOrBlank() -> episode.episodeOverview
                    else -> episode.fileName
                }
                Text(
                    text = epDesc,
                    color = InfuseColors.TextMuted,
                    fontSize = 11.sp,
                    maxLines = 2,
                    lineHeight = 15.sp,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CastMemberCard(member: CastMemberInfo) {
    val context = LocalContext.current
    val avatarReq = remember(member.avatarUrl) {
        member.avatarUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(96, 96)
                .crossfade(false)
                .build()
        }
    }

    Column(
        modifier = Modifier.width(86.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(InfuseColors.SurfaceElevated)
                .border(1.dp, InfuseColors.BorderSubtle, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (avatarReq != null) {
                AsyncImage(
                    model = avatarReq,
                    contentDescription = member.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                val initial = member.name.trim().firstOrNull()?.toString()
                if (!initial.isNullOrBlank()) {
                    Text(
                        text = initial,
                        color = InfuseColors.AmberGlow,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = InfuseColors.TextMuted,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = member.name,
            color = InfuseColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        if (member.role.isNotBlank()) {
            Text(
                text = member.role,
                color = InfuseColors.TextMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ManualDoubanMatchDialog(
    initialQuery: String,
    libraryRepository: MediaLibraryRepository,
    onSelectCandidate: (ManualMetadataCandidate) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val searchBtnRequester = remember { FocusRequester() }

    var query by remember { mutableStateOf(initialQuery) }
    var isSearching by remember { mutableStateOf(false) }
    var candidates by remember { mutableStateOf<List<ManualMetadataCandidate>>(emptyList()) }
    var statusText by remember { mutableStateOf<String?>("输入片名搜索豆瓣条目，一键校准评分、高清海报与演职员") }

    fun executeSearch() {
        if (query.isBlank() || isSearching) return
        scope.launch {
            isSearching = true
            statusText = "正在从豆瓣检索《${query.trim()}》..."
            val results = libraryRepository.searchManualDoubanCandidates(query.trim())
            candidates = results
            statusText = if (results.isEmpty()) {
                "未找到匹配的豆瓣条目，请尝试精简关键词（如去掉年份或季数）"
            } else {
                "找到 ${results.size} 个豆瓣候选条目，按确定键立即应用："
            }
            isSearching = false
        }
    }

    LaunchedEffect(Unit) {
        executeSearch()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.72f),
            shape = RoundedCornerShape(20.dp),
            color = InfuseColors.SurfaceDark,
            border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
        ) {
            Column(
                modifier = Modifier.padding(26.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("手动匹配豆瓣评分与封面海报", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("电影或剧集名称") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                                    focusManager.moveFocus(FocusDirection.Down)
                                    true
                                } else {
                                    false
                                }
                            }
                    )
                    TvFocusButton(
                        text = if (isSearching) "检索中..." else "搜索豆瓣",
                        icon = Icons.Default.Search,
                        isPrimary = true,
                        onClick = { executeSearch() },
                        modifier = Modifier.focusRequester(searchBtnRequester)
                    )
                }

                statusText?.let {
                    Text(text = it, color = InfuseColors.AmberGlow, fontSize = 13.sp)
                }

                if (isSearching) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = InfuseColors.AmberPrimary)
                    }
                } else if (candidates.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(candidates, key = { it.externalId }) { cand ->
                            val label = buildString {
                                append(cand.title)
                                cand.year?.let { append(" ($it)") }
                                if (cand.isTvShow) append(" [剧集]") else append(" [电影]")
                                if (cand.subtitle.isNotBlank()) append("  ·  ${cand.subtitle}")
                            }
                            TvFocusButton(
                                text = label,
                                onClick = { onSelectCandidate(cand) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TvFocusButton(text = "关闭", onClick = onDismiss)
                }
            }
        }
    }
}
