package com.aleix.tvfornas.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.aleix.tvfornas.data.local.MediaItemEntity
import com.aleix.tvfornas.ui.components.FormatBadgePill
import com.aleix.tvfornas.ui.components.InfuseContinueWatchingCard
import com.aleix.tvfornas.ui.components.InfusePosterCard
import com.aleix.tvfornas.ui.components.TvFocusButton
import com.aleix.tvfornas.ui.theme.InfuseColors

@Composable
fun HomeScreen(
    allMedia: List<MediaItemEntity>,
    continueWatching: List<MediaItemEntity>,
    onOpenMediaDetail: (Long) -> Unit,
    onQuickPlayMedia: (Long) -> Unit,
    onNavigateToNasSetup: () -> Unit,
    onSeedDemoLibrary: () -> Unit
) {
    var spotlightItem by remember(allMedia) {
        mutableStateOf(continueWatching.firstOrNull() ?: allMedia.firstOrNull())
    }

    LaunchedEffect(allMedia, continueWatching) {
        if (spotlightItem == null || allMedia.none { it.id == spotlightItem?.id }) {
            spotlightItem = continueWatching.firstOrNull() ?: allMedia.firstOrNull()
        }
    }

    val dolbyAnd4kItems = remember(allMedia) {
        allMedia.filter { item ->
            item.badges.any {
                it == "4K" || it == "8K" || it.contains("Dolby", ignoreCase = true) ||
                    it.contains("HDR", ignoreCase = true) || it == "TrueHD"
            }
        }
    }
    val movies = remember(allMedia) { allMedia.filter { !it.isTvShow } }
    val tvShows = remember(allMedia) { allMedia.filter { it.isTvShow } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(InfuseColors.BackgroundObsidian)
    ) {
        // Dynamic Full-Bleed Infuse Backdrop crossfading as TV remote focus moves across posters
        Crossfade(
            targetState = spotlightItem?.backdropUrl ?: spotlightItem?.posterUrl,
            animationSpec = tween(420),
            label = "heroBackdrop"
        ) { imageUrl ->
            if (!imageUrl.isNullOrBlank()) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AsyncImage(
                        model = imageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(470.dp)
                    )
                    // Left-to-right & top-to-bottom cinema vignette
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(475.dp)
                            .background(
                                Brush.horizontalGradient(
                                    0.0f to InfuseColors.BackgroundObsidian.copy(alpha = 0.94f),
                                    0.48f to InfuseColors.BackgroundObsidian.copy(alpha = 0.68f),
                                    1.0f to InfuseColors.BackgroundObsidian.copy(alpha = 0.20f)
                                )
                            )
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(475.dp)
                            .background(
                                Brush.verticalGradient(
                                    0.0f to InfuseColors.BackgroundObsidian.copy(alpha = 0.45f),
                                    0.65f to InfuseColors.BackgroundObsidian.copy(alpha = 0.55f),
                                    1.0f to InfuseColors.BackgroundObsidian
                                )
                            )
                    )
                }
            }
        }

        if (allMedia.isEmpty()) {
            EmptyLibraryWelcomeCard(
                onNavigateToNasSetup = onNavigateToNasSetup,
                onSeedDemoLibrary = onSeedDemoLibrary,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 56.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 86.dp, bottom = 52.dp)
            ) {
                // Hero Spotlight Header
                spotlightItem?.let { hero ->
                    item(key = "hero_banner") {
                        HeroSpotlightSection(
                            item = hero,
                            onPlay = { onQuickPlayMedia(hero.id) },
                            onDetails = { onOpenMediaDetail(hero.id) }
                        )
                    }
                }

                if (continueWatching.isNotEmpty()) {
                    item(key = "row_continue") {
                        SectionTitle("继续观看")
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 48.dp),
                            horizontalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            items(continueWatching, key = { "cw_${it.id}" }) { item ->
                                InfuseContinueWatchingCard(
                                    item = item,
                                    onFocused = { spotlightItem = it },
                                    onClick = { onQuickPlayMedia(item.id) }
                                )
                            }
                        }
                        Spacer(Modifier.height(28.dp))
                    }
                }

                if (dolbyAnd4kItems.isNotEmpty()) {
                    item(key = "row_4k_dolby") {
                        SectionTitle("4K 杜比视界与高动态典藏")
                        PosterRow(
                            items = dolbyAnd4kItems,
                            onFocused = { spotlightItem = it },
                            onOpenDetail = onOpenMediaDetail
                        )
                        Spacer(Modifier.height(28.dp))
                    }
                }

                if (movies.isNotEmpty()) {
                    item(key = "row_movies") {
                        SectionTitle("电影 (${movies.size})")
                        PosterRow(
                            items = movies,
                            onFocused = { spotlightItem = it },
                            onOpenDetail = onOpenMediaDetail
                        )
                        Spacer(Modifier.height(28.dp))
                    }
                }

                if (tvShows.isNotEmpty()) {
                    item(key = "row_tv") {
                        SectionTitle("剧集 (${tvShows.size})")
                        PosterRow(
                            items = tvShows,
                            onFocused = { spotlightItem = it },
                            onOpenDetail = onOpenMediaDetail
                        )
                        Spacer(Modifier.height(28.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroSpotlightSection(
    item: MediaItemEntity,
    onPlay: () -> Unit,
    onDetails: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 48.dp, end = 48.dp, top = 10.dp, bottom = 28.dp)
            .widthIn(max = 680.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item.badges.take(5).forEach { badge ->
                FormatBadgePill(badge = badge)
            }
            if (item.externalSubtitlePath != null) {
                FormatBadgePill(badge = "外挂字幕已就绪")
            }
        }

        Spacer(Modifier.height(12.dp))

        Text(
            text = item.title,
            color = Color.White,
            fontSize = 36.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        val metaLine = buildList {
            item.episodeTag?.let { add(it) }
            item.year?.let { add("${it}年") }
            item.runtimeMinutes?.let { add("${it} 分钟") }
            if (item.rating > 0.0) add("TMDB ★ %.1f".format(item.rating))
            if (item.genres.isNotEmpty()) add(item.genres.take(3).joinToString(" / "))
        }.joinToString("  ·  ")

        if (metaLine.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = metaLine,
                color = InfuseColors.AmberGlow,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
        }

        if (item.overview.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = item.overview,
                color = InfuseColors.TextSecondary,
                fontSize = 14.sp,
                lineHeight = 21.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 650.dp)
            )
        }

        Spacer(Modifier.height(18.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            TvFocusButton(
                text = if (item.lastPositionMs > 5_000L) "继续播放" else "立即播放",
                icon = Icons.Default.PlayArrow,
                isPrimary = true,
                onClick = onPlay
            )
            TvFocusButton(
                text = "详情与在线字幕",
                onClick = onDetails
            )
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        color = InfuseColors.TextPrimary,
        fontSize = 19.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 48.dp, bottom = 14.dp)
    )
}

@Composable
private fun PosterRow(
    items: List<MediaItemEntity>,
    onFocused: (MediaItemEntity) -> Unit,
    onOpenDetail: (Long) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        items(items, key = { it.id }) { media ->
            InfusePosterCard(
                item = media,
                onFocused = onFocused,
                onClick = { onOpenDetail(media.id) }
            )
        }
    }
}

@Composable
private fun EmptyLibraryWelcomeCard(
    onNavigateToNasSetup: () -> Unit,
    onSeedDemoLibrary: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(0.76f),
        shape = RoundedCornerShape(24.dp),
        color = InfuseColors.SurfaceDark,
        border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(36.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FormatBadgePill("4K UHD")
                FormatBadgePill("Dolby Vision")
                FormatBadgePill("Dolby Atmos")
                FormatBadgePill("SMB v2/v3")
                FormatBadgePill("射手网 + OpenSubtitles")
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
                text = "专为 Android TV 打造的家庭影院级 NAS 媒体中心。支持局域网 SMB 无缓冲随机读取、TMDB 自动海报墙刮削、4K 杜比视界/全景声硬件直通 + 内置 FFmpeg 多格式软解兜底，以及双源在线字幕搜索。",
                color = InfuseColors.TextSecondary,
                fontSize = 15.sp,
                lineHeight = 23.sp
            )
            Spacer(Modifier.height(26.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TvFocusButton(
                    text = "连接局域网 SMB NAS",
                    icon = Icons.Default.AddLink,
                    isPrimary = true,
                    onClick = onNavigateToNasSetup
                )
                TvFocusButton(
                    text = "加载 4K 开源演示片源（免 NAS 立即调试）",
                    icon = Icons.Default.AutoAwesome,
                    onClick = onSeedDemoLibrary
                )
            }
        }
    }
}
