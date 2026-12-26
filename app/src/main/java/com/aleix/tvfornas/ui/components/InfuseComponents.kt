package com.aleix.tvfornas.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Movie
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.aleix.tvfornas.data.local.MediaItemEntity
import com.aleix.tvfornas.ui.theme.InfuseColors

/**
 * TV D-pad & touch friendly button with Infuse amber focus glow and scale feedback.
 */
@Composable
fun TvFocusButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    isPrimary: Boolean = false,
    isSelected: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.05f else 1f,
        animationSpec = tween(140),
        label = "btnScale"
    )

    val bgColor = when {
        isFocused && isPrimary -> InfuseColors.AmberGlow
        isPrimary -> InfuseColors.AmberPrimary
        isFocused -> Color(0xFF283146)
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
            .scale(scale)
            .onFocusChanged { isFocused = it.isFocused }
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp && isConfirmKey(event.key)) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .focusable()
            .clickable { onClick() },
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(if (isFocused) 2.dp else 1.dp, borderColor)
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
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                color = contentColor,
                fontSize = 15.sp,
                fontWeight = if (isPrimary || isFocused || isSelected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
        }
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
 * Infuse 2:3 vertical poster card with focus zoom,amber rim light, format badge overlay, and title caption.
 */
@Composable
fun InfusePosterCard(
    item: MediaItemEntity,
    onFocused: (MediaItemEntity) -> Unit,
    onClick: () -> Unit,
    width: Dp = 158.dp
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.07f else 1f,
        animationSpec = tween(160),
        label = "posterScale"
    )

    Column(
        modifier = Modifier
            .width(width)
            .scale(scale)
            .onFocusChanged { state ->
                isFocused = state.isFocused
                if (state.isFocused) onFocused(item)
            }
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp && isConfirmKey(event.key)) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .focusable()
            .clickable { onClick() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF1D2436), Color(0xFF0F131D))
                    )
                )
                .border(
                    width = if (isFocused) 2.5.dp else 1.dp,
                    color = if (isFocused) InfuseColors.AmberGlow else InfuseColors.BorderSubtle,
                    shape = RoundedCornerShape(14.dp)
                )
        ) {
            if (!item.posterUrl.isNullOrBlank()) {
                AsyncImage(
                    model = item.posterUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Sleek typographic fallback poster when unscraped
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
                        modifier = Modifier.size(28.dp)
                    )
                    Column {
                        Text(
                            text = item.title,
                            color = InfuseColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        item.year?.let { yr ->
                            Text(
                                text = yr.toString(),
                                color = InfuseColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            // Top badge corner (4K / DV / Watched indicator)
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val topBadge = item.badges.firstOrNull {
                    it == "Dolby Vision" || it == "4K" || it == "HDR10+" || it == "HDR10"
                }
                if (topBadge != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color(0xCC090B10))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (topBadge == "Dolby Vision") "DV" else topBadge,
                            color = InfuseColors.DolbyGold,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
                if (item.isWatched) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "已观看",
                        tint = InfuseColors.AmberPrimary,
                        modifier = Modifier.size(16.dp)
                    )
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

        Spacer(Modifier.height(8.dp))
        Text(
            text = item.title,
            color = if (isFocused) Color.White else InfuseColors.TextPrimary,
            fontSize = 14.sp,
            fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val subCaption = buildString {
            item.episodeTag?.let { append("$it · ") }
            item.year?.let { append(it) }
            if (item.rating > 0.0) {
                if (isNotEmpty()) append(" · ")
                append("★ %.1f".format(item.rating))
            }
        }
        if (subCaption.isNotEmpty()) {
            Text(
                text = subCaption,
                color = InfuseColors.TextMuted,
                fontSize = 12.sp,
                maxLines = 1
            )
        }
    }
}

/**
 * Infuse 16:9 "Continue Watching" landscape backdrop card with resume progress bar.
 */
@Composable
fun InfuseContinueWatchingCard(
    item: MediaItemEntity,
    onFocused: (MediaItemEntity) -> Unit,
    onClick: () -> Unit,
    width: Dp = 270.dp
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.05f else 1f,
        animationSpec = tween(150),
        label = "cwScale"
    )

    Column(
        modifier = Modifier
            .width(width)
            .scale(scale)
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused(item)
            }
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp && isConfirmKey(event.key)) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .focusable()
            .clickable { onClick() }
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
            val img = item.backdropUrl ?: item.posterUrl
            if (!img.isNullOrBlank()) {
                AsyncImage(
                    model = img,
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
                            listOf(Color.Transparent, Color(0xDD090B10))
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
            ) {
                Text(
                    text = item.title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "已看 ${formatDurationMs(item.lastPositionMs)} / ${formatDurationMs(item.durationMs)}",
                    color = InfuseColors.AmberGlow,
                    fontSize = 12.sp
                )
            }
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
