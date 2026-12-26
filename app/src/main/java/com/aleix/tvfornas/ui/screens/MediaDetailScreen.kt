package com.aleix.tvfornas.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.blur
import com.aleix.tvfornas.data.settings.LibraryOption
import com.aleix.tvfornas.data.local.concealed
import com.aleix.tvfornas.data.local.ratingText
import com.aleix.tvfornas.data.local.caption
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.aleix.tvfornas.data.local.MediaItemEntity
import com.aleix.tvfornas.data.settings.AppSettings
import com.aleix.tvfornas.data.subtitle.OnlineSubtitleRepository
import com.aleix.tvfornas.ui.components.LibraryArtwork
import com.aleix.tvfornas.ui.components.FormatBadgePill
import com.aleix.tvfornas.ui.components.OnlineSubtitleDialog
import com.aleix.tvfornas.ui.components.TvFocusButton
import com.aleix.tvfornas.ui.components.formatDurationMs
import com.aleix.tvfornas.ui.components.formatFileSize
import com.aleix.tvfornas.ui.theme.InfuseColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaDetailScreen(
    mediaItem: MediaItemEntity?,
    episodes: List<MediaItemEntity>,
    onSelectEpisode: (Long) -> Unit,
    settings: AppSettings,
    subtitleRepository: OnlineSubtitleRepository,
    onPlay: (startFromBeginning: Boolean) -> Unit,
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

    val hidden = mediaItem.concealed(settings.library)
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var subtitleToast by remember { mutableStateOf<String?>(null) }
    val playFocusRequester = remember { FocusRequester() }

    LaunchedEffect(mediaItem.id) {
        runCatching { playFocusRequester.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(InfuseColors.BackgroundObsidian)
    ) {
        // Fullscreen dimmed cinema backdrop
        val backdrop = mediaItem.backdropUrl ?: mediaItem.posterUrl
        if (!hidden && LibraryOption.BACKDROPS in settings.library && !backdrop.isNullOrBlank()) {
            AsyncImage(
                model = backdrop,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to InfuseColors.BackgroundObsidian.copy(alpha = 0.95f),
                        0.55f to InfuseColors.BackgroundObsidian.copy(alpha = 0.84f),
                        1.0f to InfuseColors.BackgroundObsidian.copy(alpha = 0.52f)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to InfuseColors.BackgroundObsidian.copy(alpha = 0.50f),
                        1.0f to InfuseColors.BackgroundObsidian.copy(alpha = 0.96f)
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 40.dp, vertical = 22.dp)
        ) {
            TvFocusButton(
                text = "返回媒体库",
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                onClick = onBack
            )

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(26.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Left 2:3 Poster
                Box(
                    modifier = Modifier
                        .width(194.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(InfuseColors.SurfaceElevated)
                        .border(1.dp, InfuseColors.BorderSubtle, RoundedCornerShape(18.dp))
                ) {
                    LibraryArtwork(mediaItem.title, Modifier.fillMaxSize())
                    if (!mediaItem.posterUrl.isNullOrBlank() && (!hidden || android.os.Build.VERSION.SDK_INT >= 31)) {
                        AsyncImage(
                            model = mediaItem.posterUrl,
                            contentDescription = mediaItem.title,
                            contentScale = ContentScale.Crop,
                            modifier = if (hidden) Modifier.fillMaxSize().blur(16.dp) else Modifier.fillMaxSize()
                        )
                    }
                }

                // Right Infuse Metadata & Controls
                Column(modifier = Modifier.weight(1f)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        mediaItem.badges.forEach { badge ->
                            FormatBadgePill(badge = badge)
                        }
                        if (!mediaItem.externalSubtitlePath.isNullOrBlank()) {
                            FormatBadgePill(badge = "已挂载在线/外挂字幕")
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Text(
                        text = mediaItem.title,
                        color = Color.White,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (!mediaItem.originalTitle.isNullOrBlank() && mediaItem.originalTitle != mediaItem.title) {
                        Text(
                            text = mediaItem.originalTitle,
                            color = InfuseColors.TextMuted,
                            fontSize = 15.sp
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    val infoRow = buildList {
                        mediaItem.episodeTag?.let { add(it) }
                        mediaItem.year?.let { add("${it}年") }
                        mediaItem.runtimeMinutes?.let { add("${it} 分钟") }
                        mediaItem.ratingText().takeIf { it.isNotBlank() }?.let { add(it) }
                        if (mediaItem.genres.isNotEmpty()) add(mediaItem.genres.joinToString(" / "))
                    }.joinToString("   ·   ")

                    if (infoRow.isNotEmpty()) {
                        Text(
                            text = infoRow,
                            color = InfuseColors.AmberGlow,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(14.dp))
                    }

                    Text(
                        text = if (hidden) "未观看 · 已隐藏剧情简介" else mediaItem.overview.ifBlank { "暂无剧情简介" },
                        color = InfuseColors.TextSecondary,
                        fontSize = 15.sp,
                        lineHeight = 23.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )

                    mediaItem.credits?.let {
                        Text(it, Modifier.padding(top = 8.dp), color = InfuseColors.TextPrimary,
                            fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    val caption = mediaItem.caption(settings.library)
                    if (caption.isNotBlank()) {
                        Text("$caption  ·  ${formatFileSize(mediaItem.fileSizeBytes)}", Modifier.padding(top = 8.dp),
                            color = InfuseColors.TextSecondary, fontSize = 13.sp)
                    }

                    subtitleToast?.let { msg ->
                        Spacer(Modifier.height(8.dp))
                        Text(text = msg, color = InfuseColors.SuccessGreen, fontSize = 13.sp)
                    }

                    Spacer(Modifier.height(14.dp))

                    val hasResume = mediaItem.lastPositionMs > 5_000L
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvFocusButton(
                            text = if (hasResume) {
                                "继续播放 (${formatDurationMs(mediaItem.lastPositionMs)})"
                            } else {
                                "立即播放"
                            },
                            icon = Icons.Default.PlayArrow,
                            isPrimary = true,
                            onClick = { onPlay(false) },
                            modifier = Modifier.focusRequester(playFocusRequester)
                        )

                        if (hasResume) {
                            TvFocusButton(
                                text = "从头播放",
                                icon = Icons.Default.Replay,
                                onClick = { onPlay(true) }
                            )
                        }

                        TvFocusButton(
                            text = "找字幕",
                            icon = Icons.Default.Subtitles,
                            onClick = { showSubtitleDialog = true }
                        )

                        TvFocusButton(
                            text = if (mediaItem.isWatched) "标为未看" else "标为已看",
                            icon = Icons.Default.CheckCircle,
                            onClick = { onToggleWatched(mediaItem) }
                        )
                    }
                }
            }
            if (episodes.isNotEmpty()) {
                EpisodeRows(mediaItem, episodes, LibraryOption.WATCHED in settings.library, onSelectEpisode)
            }
        }
    }

    if (showSubtitleDialog) {
        OnlineSubtitleDialog(
            mediaItem = mediaItem,
            settings = settings,
            subtitleRepository = subtitleRepository,
            onSubtitleDownloaded = { downloaded ->
                onAttachSubtitlePath(downloaded.localFilePath)
                subtitleToast = "已挂载 UTF-8 字幕：${downloaded.displayTitle}（进入播放后自动生效）"
                showSubtitleDialog = false
            },
            onDismiss = { showSubtitleDialog = false }
        )
    }
}

@Composable
private fun EpisodeRows(
    current: MediaItemEntity,
    episodes: List<MediaItemEntity>,
    showWatched: Boolean,
    onSelect: (Long) -> Unit
) {
    val seasons = remember(episodes) { episodes.groupBy { it.season ?: 1 } }
    var selected by remember(current.id) { mutableIntStateOf(current.season ?: 1) }
    val group = seasons[selected].orEmpty()
    val padding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
    Spacer(Modifier.height(14.dp))
    if (seasons.size > 1) {
        LazyRow(
            state = rememberLazyListState(initialFirstVisibleItemIndex = seasons.keys.indexOf(selected).coerceAtLeast(0)),
            horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(5.dp)
        ) {
            items(seasons.keys.toList()) { season ->
                TvFocusButton(if (season == 0) "特别篇" else "第 $season 季",
                    isSelected = season == selected, onClick = { selected = season }, contentPadding = padding)
            }
        }
    }
    key(selected) {
        LazyRow(
            state = rememberLazyListState(initialFirstVisibleItemIndex = group.indexOfFirst { it.id == current.id }.coerceAtLeast(0)),
            horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(5.dp)
        ) {
            items(group, key = { it.id }) { episode ->
                val label = "第 ${episode.episode ?: "?"} 集" + if (episode.isWatched && showWatched) " ✓" else ""
                TvFocusButton(label, isPrimary = episode.id == current.id,
                    onClick = { onSelect(episode.id) }, contentPadding = padding)
            }
        }
    }
}
