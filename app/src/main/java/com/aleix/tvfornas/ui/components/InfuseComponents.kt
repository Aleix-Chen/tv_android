package com.aleix.tvfornas.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.aleix.tvfornas.data.local.MediaItemEntity
import com.aleix.tvfornas.data.settings.AppSettings
import com.aleix.tvfornas.ui.theme.InfuseColors

val DoubanGreen = Color(0xFF28C76F)

@Composable
fun TvFocusButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    isPrimary: Boolean = false,
    isSelected: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 11.dp)
) {
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }

    val bgColor = when {
        isFocused && isPrimary -> InfuseColors.AmberGlow
        isPrimary -> InfuseColors.AmberPrimary
        isFocused -> Color(0xFF2B354D)
        isSelected -> Color(0x33F5A623)
        else -> InfuseColors.SurfaceElevated
    }
    val contentColor = when {
        isPrimary -> Color(0xFF0E1117)
        isFocused -> Color.White
        isSelected -> InfuseColors.AmberGlow
        else -> InfuseColors.TextPrimary
    }
    val borderColor = when {
        isFocused -> InfuseColors.AmberGlow
        isSelected -> InfuseColors.AmberPrimary
        else -> InfuseColors.BorderSubtle
    }

    Surface(
        modifier = modifier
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
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(if (isFocused) 2.5.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(7.dp))
            }
            Text(
                text = text,
                color = contentColor,
                fontSize = 14.sp,
                fontWeight = if (isPrimary || isFocused || isSelected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun TvSettingRow(
    title: String,
    subtitle: String,
    valueLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isHighlightedValue: Boolean = false
) {
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.hasFocus }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        shape = RoundedCornerShape(14.dp),
        color = if (isFocused) Color(0xFF263047) else InfuseColors.SurfaceElevated,
        border = BorderStroke(
            width = if (isFocused) 2.5.dp else 1.dp,
            color = if (isFocused) InfuseColors.AmberGlow else InfuseColors.BorderSubtle
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = if (isFocused) FontWeight.Bold else FontWeight.SemiBold
                )
                if (subtitle.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        color = InfuseColors.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.width(16.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            when {
                                isFocused -> InfuseColors.AmberPrimary
                                isHighlightedValue -> Color(0x3338D399)
                                else -> Color(0x22FFFFFF)
                            }
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = valueLabel,
                        color = when {
                            isFocused -> Color(0xFF0E1117)
                            isHighlightedValue -> InfuseColors.SuccessGreen
                            else -> InfuseColors.TextPrimary
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = if (isFocused) InfuseColors.AmberGlow else InfuseColors.TextMuted
                )
            }
        }
    }
}

@Composable
fun DoubanScorePill(
    doubanRating: Double,
    doubanVotes: Int = 0,
    showVotes: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (doubanRating <= 0.0) return
    val votesSuffix = if (showVotes && doubanVotes > 0) {
        if (doubanVotes >= 10_000) {
            " · %.1f万人评".format(doubanVotes / 10_000.0)
        } else {
            " · ${doubanVotes}人评"
        }
    } else {
        ""
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0x3328C76F))
            .border(0.8.dp, DoubanGreen.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = "豆瓣 %.1f%s".format(doubanRating, votesSuffix),
            color = DoubanGreen,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun FormatBadgePill(badge: String, modifier: Modifier = Modifier) {
    val isDolby = badge.contains("Dolby", ignoreCase = true) || badge.equals("TrueHD", ignoreCase = true)
    val is4K = badge == "4K" || badge == "8K" || badge.contains("HDR", ignoreCase = true)

    val bg = when {
        isDolby -> Color(0x33FFD166)
        is4K -> Color(0x334CC9F0)
        else -> Color(0x26FFFFFF)
    }
    val fg = when {
        isDolby -> InfuseColors.DolbyGold
        is4K -> InfuseColors.AtmosCyan
        else -> InfuseColors.TextPrimary
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(0.8.dp, fg.copy(alpha = 0.38f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = badge,
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.4.sp
        )
    }
}

/**
 * Infuse 2:3 Poster Card supporting:
 * - Toggleable below-poster title, full filename, and file extension
 * - Toggleable Infuse amber unwatched indicator dot / watched checkmark / series unwatched count
 * - Douban score overlay badge
 */
@Composable
fun InfusePosterCard(
    item: MediaItemEntity,
    onFocused: (MediaItemEntity) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    settings: AppSettings = AppSettings(),
    titleOverride: String? = null,
    subtitleOverride: String? = null,
    unwatchedCount: Int? = null,
    width: Dp = 152.dp
) {
    val context = LocalContext.current
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }

    val imageRequest = remember(item.posterUrl) {
        item.posterUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(240, 360)
                .crossfade(false)
                .build()
        }
    }

    val topBadge = remember(item.badgesCsv) {
        item.badges.firstOrNull {
            it == "Dolby Vision" || it == "4K" || it == "HDR10+" || it == "HDR10"
        }
    }

    val resolvedTitle = titleOverride ?: item.displayTitle(settings)

    Column(
        modifier = modifier
            .width(width)
            .graphicsLayer {
                val s = if (isFocused) 1.05f else 1f
                scaleX = s
                scaleY = s
            }
            .onFocusChanged { state ->
                val nowFocused = state.hasFocus
                if (isFocused != nowFocused) {
                    isFocused = nowFocused
                    if (nowFocused) onFocused(item)
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(14.dp))
                .background(InfuseColors.SurfaceElevated)
                .border(
                    width = if (isFocused) 2.5.dp else 1.dp,
                    color = if (isFocused) InfuseColors.AmberGlow else InfuseColors.BorderSubtle,
                    shape = RoundedCornerShape(14.dp)
                )
        ) {
            if (imageRequest != null) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = resolvedTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Icon(
                        imageVector = Icons.Default.Movie,
                        contentDescription = null,
                        tint = InfuseColors.AmberPrimary.copy(alpha = 0.75f),
                        modifier = Modifier.size(26.dp)
                    )
                    Column {
                        Text(
                            text = resolvedTitle,
                            color = InfuseColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        item.year?.let { yr ->
                            Text(text = yr.toString(), color = InfuseColors.TextSecondary, fontSize = 11.sp)
                        }
                    }
                }
            }

            // Bottom-left Douban green score micro-pill
            if (item.doubanRating > 0.0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xD9090B10))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "豆 %.1f".format(item.doubanRating),
                        color = DoubanGreen,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Top-right technical badge + Infuse Watched / Unwatched Indicator
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (topBadge != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color(0xCC090B10))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (topBadge == "Dolby Vision") "DV" else topBadge,
                            color = InfuseColors.DolbyGold,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                if (settings.showWatchedIndicators) {
                    when {
                        unwatchedCount != null && unwatchedCount > 0 -> {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(InfuseColors.AmberPrimary)
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = unwatchedCount.toString(),
                                    color = Color(0xFF0E1117),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }

                        item.isWatched -> {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "已观看",
                                tint = InfuseColors.AmberPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                        }

                        item.lastPositionMs == 0L -> {
                            // Classic Infuse amber unwatched dot indicator
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(InfuseColors.AmberPrimary)
                            )
                        }
                    }
                }
            }

            if (item.progressFraction > 0.01f) {
                LinearProgressIndicator(
                    progress = { item.progressFraction },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(4.dp),
                    color = InfuseColors.AmberPrimary,
                    trackColor = Color(0x66000000)
                )
            }
        }

        if (settings.showPosterTitles) {
            Spacer(Modifier.height(7.dp))
            Text(
                text = resolvedTitle,
                color = if (isFocused) Color.White else InfuseColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val subCaption = subtitleOverride ?: buildString {
                item.episodeTag?.let { append("$it · ") }
                item.year?.let { append(it) }
                val score = item.effectiveRating
                if (score > 0.0) {
                    if (isNotEmpty()) append(" · ")
                    append(if (item.doubanRating > 0.0) "豆瓣 %.1f".format(score) else "★ %.1f".format(score))
                }
            }
            if (subCaption.isNotEmpty()) {
                Text(
                    text = subCaption,
                    color = InfuseColors.TextMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Infuse 16:9 "Up Next / Top Shelf" landscape card with optional Anti-Spoiler frosted blur
 * for unwatched TV episodes (`settings.hideSpoilers`).
 */
@Composable
fun InfuseContinueWatchingCard(
    item: MediaItemEntity,
    onFocused: (MediaItemEntity) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    settings: AppSettings = AppSettings(),
    captionOverride: String? = null,
    width: Dp = 262.dp
) {
    val context = LocalContext.current
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }

    val shouldBlurSpoiler = settings.hideSpoilers && item.isTvShow && !item.isWatched
    val rawUrl = item.episodeStillUrl ?: item.backdropUrl ?: item.posterUrl

    // Zero-GPU-shader frosted blur: decode tiny 24x14 thumbnail stretched by bilinear texture sampler!
    val imageRequest = remember(rawUrl, shouldBlurSpoiler) {
        rawUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(
                    if (shouldBlurSpoiler) 24 else 360,
                    if (shouldBlurSpoiler) 14 else 202
                )
                .crossfade(false)
                .build()
        }
    }

    Column(
        modifier = modifier
            .width(width)
            .graphicsLayer {
                val s = if (isFocused) 1.04f else 1f
                scaleX = s
                scaleY = s
            }
            .onFocusChanged { state ->
                val nowFocused = state.hasFocus
                if (isFocused != nowFocused) {
                    isFocused = nowFocused
                    if (nowFocused) onFocused(item)
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                .background(InfuseColors.SurfaceElevated)
                .border(
                    width = if (isFocused) 2.5.dp else 1.dp,
                    color = if (isFocused) InfuseColors.AmberGlow else InfuseColors.BorderSubtle,
                    shape = RoundedCornerShape(14.dp)
                )
        ) {
            if (imageRequest != null) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = item.title,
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
                                if (shouldBlurSpoiler) Color(0x88090B10) else Color.Transparent,
                                Color(0xE6090B10)
                            )
                        )
                    )
            )
            if (shouldBlurSpoiler) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xB3090B10))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.VisibilityOff,
                        contentDescription = null,
                        tint = InfuseColors.TextSecondary,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("防剧透保护", color = InfuseColors.TextSecondary, fontSize = 10.sp)
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
            ) {
                Text(
                    text = buildString {
                        append(item.displayTitle(settings))
                        item.episodeTag?.let { append(" · $it") }
                    },
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subLine = captionOverride ?: if (item.lastPositionMs > 0L) {
                    "已看 ${formatDurationMs(item.lastPositionMs)} / ${formatDurationMs(item.durationMs)}"
                } else if (!item.episodeTitle.isNullOrBlank() && !shouldBlurSpoiler) {
                    item.episodeTitle
                } else {
                    "下一个待看"
                }
                Text(
                    text = subLine,
                    color = InfuseColors.AmberGlow,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (item.progressFraction > 0.01f) {
                LinearProgressIndicator(
                    progress = { item.progressFraction },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(4.dp),
                    color = InfuseColors.AmberPrimary,
                    trackColor = Color(0x55FFFFFF)
                )
            }
        }
    }
}

/**
 * Infuse List View (清单视图) single focusable row.
 */
@Composable
fun InfuseListViewRow(
    item: MediaItemEntity,
    settings: AppSettings,
    subtitleNote: String?,
    onFocused: (MediaItemEntity) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { state ->
                val now = state.hasFocus
                if (isFocused != now) {
                    isFocused = now
                    if (now) onFocused(item)
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        shape = RoundedCornerShape(12.dp),
        color = if (isFocused) Color(0xFF263047) else InfuseColors.SurfaceElevated,
        border = BorderStroke(
            width = if (isFocused) 2.dp else 1.dp,
            color = if (isFocused) InfuseColors.AmberGlow else InfuseColors.BorderSubtle
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (settings.showWatchedIndicators) {
                    when {
                        item.isWatched -> Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = InfuseColors.AmberPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        else -> Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(
                                    if (item.lastPositionMs > 0L) InfuseColors.AtmosCyan
                                    else InfuseColors.AmberPrimary
                                )
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.displayTitle(settings),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitleNote.isNullOrBlank()) {
                        Text(
                            text = subtitleNote,
                            color = InfuseColors.TextMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.width(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (item.doubanRating > 0.0) {
                    DoubanScorePill(doubanRating = item.doubanRating)
                }
                item.badges.take(2).forEach { FormatBadgePill(it) }
                item.year?.let {
                    Text(text = it.toString(), color = InfuseColors.TextSecondary, fontSize = 12.sp)
                }
            }
        }
    }
}

fun isConfirmKey(key: Key): Boolean {
    return key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter
}

fun formatDurationMs(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSec = ms / 1000L
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) {
        "%d:%02d:%02d".format(h, m, s)
    } else {
        "%02d:%02d".format(m, s)
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "-"
    val gb = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
    return if (gb >= 1.0) {
        "%.2f GB".format(gb)
    } else {
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        "%.1f MB".format(mb)
    }
}
