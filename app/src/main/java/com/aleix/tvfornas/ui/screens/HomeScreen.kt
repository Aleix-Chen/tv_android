package com.aleix.tvfornas.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ViewList
import com.aleix.tvfornas.ui.components.LibraryArtwork
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.aleix.tvfornas.data.local.*
import com.aleix.tvfornas.data.settings.AppSettings
import com.aleix.tvfornas.data.settings.LibraryOption
import com.aleix.tvfornas.data.settings.Shelf
import com.aleix.tvfornas.ui.components.FormatBadgePill
import com.aleix.tvfornas.ui.components.TvFocusButton
import com.aleix.tvfornas.ui.theme.InfuseColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Section(val label: String) {
    ALL("全部"), MOVIES("电影"), SERIES("电视剧"), COLLECTIONS("合集"), NEXT("接着看")
}

private val compact = PaddingValues(horizontal = 14.dp, vertical = 7.dp)

@Composable
fun HomeScreen(
    library: LibraryIndex?,
    settings: AppSettings,
    entryFocusRequester: FocusRequester,
    topBarFocusRequester: FocusRequester,
    onOpenMediaDetail: (Long) -> Unit,
    onQuickPlayMedia: (Long) -> Unit,
    onNavigateToNasSetup: () -> Unit,
    onSeedDemoLibrary: () -> Unit,
    onSwitchView: () -> Unit
) {
    if (library == null) return
    val empty = library.latest.isEmpty()
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val options = settings.library
    val list = LibraryOption.LIST in options
    var section by rememberSaveable { mutableStateOf(Section.ALL) }
    var collection by rememberSaveable { mutableStateOf<String?>(null) }
    var lastCard by rememberSaveable { mutableStateOf<String?>(null) }
    val returnFocus = remember { FocusRequester() }
    val cards = when (section) {
        Section.ALL -> library.latest
        Section.MOVIES -> library.movies
        Section.SERIES -> library.series
        Section.NEXT -> library.upNext
        Section.COLLECTIONS -> library.groups[collection] ?: library.collections
    }
    fun select(target: Section, group: String? = null) {
        section = target
        collection = group
        lastCard = null
        scope.launch { grid.scrollToItem(0) }
    }
    BackHandler(collection != null) {
        select(Section.COLLECTIONS)
        entryFocusRequester.requestFocus()
    }
    LaunchedEffect(empty) {
        if (lastCard != null && !empty) {
            val position = cards.indexOfFirst { it.key == lastCard }
            if (position >= 0) {
                grid.scrollToItem(position)
                withFrameNanos { }
                if (runCatching { returnFocus.requestFocus() }.isSuccess) return@LaunchedEffect
            }
        }
        entryFocusRequester.requestFocus()
    }
    if (empty) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyLibraryWelcomeCard(entryFocusRequester, topBarFocusRequester, onNavigateToNasSetup, onSeedDemoLibrary)
        }
        return
    }

    val shelf = remember(library, settings.shelf, settings.shelfSince) {
        library.shelf(settings.shelf, settings.shelfSince)
    }
    var page by rememberSaveable { mutableIntStateOf(0) }
    val pageIndex = page.coerceIn(0, shelf.lastIndex.coerceAtLeast(0))
    var preview by remember(section, collection) { mutableStateOf<LibraryCard?>(null) }
    val featured = preview ?: shelf.getOrNull(pageIndex) ?: cards.firstOrNull() ?: library.latest.first()
    val showShelf = settings.shelf != Shelf.OFF
    val heroFocus = remember { FocusRequester() }
    Column(Modifier.fillMaxSize()) {
        if (showShelf) {
            val heading = when {
                preview != null -> collection ?: section.label
                shelf.isEmpty() -> "媒体库精选"
                else -> settings.shelf.label
            }
            Spotlight(featured, heading, options, pageIndex, if (preview == null) shelf.size else 0,
                modifier = Modifier.fillMaxHeight(0.34f).fillMaxWidth()
                    .onFocusChanged { if (it.hasFocus) preview = null }
                    .focusProperties { up = topBarFocusRequester },
                focus = heroFocus,
                onPlay = { onQuickPlayMedia(featured.item.id) },
                onDetail = { onOpenMediaDetail(featured.item.id) },
                onPage = { page = (pageIndex + it + shelf.size) % shelf.size }
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 38.dp, vertical = 8.dp)
                .onFocusChanged { if (it.hasFocus) preview = null }
                .focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Section.entries.forEach { tab ->
                TvFocusButton(
                    text = tab.label,
                    isSelected = tab == section,
                    contentPadding = compact,
                    modifier = Modifier.then(if (tab == Section.ALL) Modifier.focusRequester(entryFocusRequester) else Modifier)
                        .focusProperties { up = if (showShelf) heroFocus else topBarFocusRequester },
                    onClick = { select(tab) }
                )
            }
            Text(listOfNotNull(collection, "${cards.size} 项").joinToString("  /  "),
                modifier = Modifier.weight(1f).padding(start = 6.dp), fontSize = 13.sp,
                color = InfuseColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TvFocusButton(if (list) "海报" else "清单", onClick = onSwitchView, contentPadding = compact,
                icon = if (list) Icons.Default.GridView else Icons.AutoMirrored.Filled.ViewList)
        }
        if (cards.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(when (section) {
                    Section.NEXT -> "还没有播放记录，开始播放后可在这里续看。"
                    Section.COLLECTIONS -> "还没有合集，在设置中配置 TMDB 后可按系列和类型浏览。"
                    else -> "这里还没有${section.label}，请在 NAS 文件中更新媒体库。"
                }, color = InfuseColors.TextSecondary)
            }
        } else {
            LazyVerticalGrid(
                columns = if (list) GridCells.Fixed(1) else GridCells.Adaptive(112.dp),
                modifier = Modifier.fillMaxSize(),
                state = grid,
                contentPadding = PaddingValues(start = 38.dp, end = 38.dp, top = 4.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(cards, key = { it.key }) { card ->
                    LibraryTile(card, options,
                        modifier = if (lastCard == card.key) Modifier.focusRequester(returnFocus) else Modifier,
                        onFocus = { preview = card },
                        onClick = {
                            if (card.collection != null) {
                                select(Section.COLLECTIONS, card.collection)
                                entryFocusRequester.requestFocus()
                            } else {
                                lastCard = card.key
                                onOpenMediaDetail(card.item.id)
                            }
                        })
                }
            }
        }
    }
}

private val LibraryCard.key get() = collection?.let { "group:$it" } ?: "item:${item.id}"

@Composable
private fun Spotlight(
    card: LibraryCard, heading: String, options: Set<LibraryOption>, page: Int, pages: Int,
    modifier: Modifier, focus: FocusRequester, onPlay: () -> Unit, onDetail: () -> Unit, onPage: (Int) -> Unit
) {
    val item = card.item
    val hidden = item.concealed(options)
    // Avoid decoding a full-size image for every key repeat.
    val url = if (LibraryOption.BACKDROPS in options && !hidden) item.backdropUrl ?: item.posterUrl else null
    var art by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(url) {
        art = null
        if (url != null) delay(170)
        art = url
    }
    Box(modifier.focusGroup().background(Brush.horizontalGradient(listOf(Color(0xFF101625), Color(0xFF293548))))) {
        if (LibraryOption.BACKDROPS in options) {
            LibraryArtwork(card.label, Modifier.fillMaxSize(), wide = true, showTitle = false)
        }
        if (!hidden && url != null) {
            AsyncImage(art, null, Modifier.fillMaxHeight().fillMaxWidth(0.66f).align(Alignment.CenterEnd),
                contentScale = ContentScale.Crop, alignment = Alignment.Center)
        }
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
            0f to Color(0xFF101625), 0.35f to Color(0xFF101625), 0.8f to Color(0x22090B10)
        )).background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to InfuseColors.BackgroundObsidian)))
        Column(Modifier.align(Alignment.CenterStart).fillMaxWidth(0.75f).padding(start = 40.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(listOfNotNull(heading, item.episodeTag, item.year?.toString(),
                item.ratingText().ifBlank { null }, item.badges.firstOrNull()).joinToString("    ·    "),
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InfuseColors.DolbyGold, maxLines = 1)
            Text(card.label, fontSize = 29.sp, fontWeight = FontWeight.Bold, color = Color.White,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvFocusButton(if (item.lastPositionMs > 5000) "继续播放" else "播放", onClick = onPlay,
                    icon = Icons.Default.PlayArrow, isPrimary = true, contentPadding = compact,
                    modifier = Modifier.focusRequester(focus))
                TvFocusButton("详情", onClick = onDetail, contentPadding = compact)
            }
        }
        if (pages > 1) {
            Row(Modifier.align(Alignment.BottomEnd).padding(end = 38.dp, bottom = 15.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TvFocusButton("‹", onClick = { onPage(-1) }, contentPadding = compact)
                Text("${page + 1} / $pages", color = Color.White, fontSize = 13.sp)
                TvFocusButton("›", onClick = { onPage(1) }, contentPadding = compact)
            }
        }
    }
}

@Composable
private fun LibraryTile(
    card: LibraryCard, options: Set<LibraryOption>, modifier: Modifier,
    onFocus: () -> Unit, onClick: () -> Unit
) {
    val item = card.item
    val list = LibraryOption.LIST in options
    val hidden = item.concealed(options)
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val caption = if (card.collection == null) item.caption(options) else ""
    val tile = modifier.focusProperties { canFocus = true }.onFocusChanged {
        focused = it.isFocused
        if (it.isFocused) onFocus()
    }.clickable(onClick = onClick)
    val frame = Modifier.clip(shape).background(InfuseColors.SurfaceElevated)
        .border(if (focused) 3.dp else 1.dp, if (focused) InfuseColors.AmberGlow else InfuseColors.BorderSubtle, shape)
    val artwork: @Composable (Modifier) -> Unit = { bounds ->
        Box(bounds.clip(shape).background(Brush.linearGradient(listOf(Color(0xFF36445E), Color(0xFF141B28))))) {
            LibraryArtwork(card.label, Modifier.fillMaxSize(), showTitle = !list)
            val poster = item.posterUrl ?: item.backdropUrl
            if (poster != null && (!hidden || android.os.Build.VERSION.SDK_INT >= 31)) {
                AsyncImage(poster, card.label, if (hidden) Modifier.fillMaxSize().blur(14.dp) else Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop)
            }
            if (LibraryOption.WATCHED in options && card.collection == null) {
                if (card.watched) Icon(Icons.Default.CheckCircle, "已看", Modifier.align(Alignment.TopEnd)
                    .padding(6.dp).background(Color(0xC0090B10), RoundedCornerShape(20.dp)).size(20.dp),
                    tint = InfuseColors.SuccessGreen)
                else if (item.progressFraction > 0f) Box(Modifier.align(Alignment.BottomStart)
                    .fillMaxWidth(item.progressFraction).height(4.dp).background(InfuseColors.AmberPrimary))
            }
            if (!list) {
                val badge = when {
                    card.collection != null -> "${card.count} 部"
                    card.count > 1 -> "${card.count} 集"
                    else -> item.episodeTag ?: item.badges.firstOrNull()
                }
                if (badge != null) Text(badge, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.BottomStart).padding(7.dp)
                        .background(Color(0xD9090B10), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
            }
        }
    }
    val titleColor = if (focused) InfuseColors.AmberGlow else Color.White
    if (list) {
        Row(tile.fillMaxWidth().then(frame).padding(8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            artwork(Modifier.size(44.dp, 62.dp))
            Column(Modifier.weight(1f)) {
                Text(card.label, fontSize = 17.sp, color = titleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(item.year?.toString(), item.episodeTag, if (card.count > 1) "${card.count} 项" else null,
                    caption.ifBlank { null }).joinToString("   ·   "), maxLines = 1, color = InfuseColors.TextSecondary,
                    fontSize = 13.sp, overflow = TextOverflow.Ellipsis)
            }
            if (card.collection == null) Text(item.ratingText(), color = InfuseColors.DolbyGold, fontSize = 14.sp)
        }
    } else {
        Column(tile.fillMaxWidth()) {
            artwork(Modifier.fillMaxWidth().aspectRatio(2f / 3f).then(frame))
            if (LibraryOption.TITLES in options || card.collection != null) {
                Text(card.label, Modifier.padding(top = 5.dp), fontSize = 14.sp, color = titleColor,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (caption.isNotBlank()) Text(caption, color = InfuseColors.TextSecondary,
                fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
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
                text = "添加共享后自动整理电影与电视剧，按片名查询豆瓣。可在设置中关闭自动扫描与豆瓣查询，或配置 TMDB 获取高清剧照和合集。",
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
                    onClick = onNavigateToNasSetup,
                    modifier = Modifier
                        .focusRequester(entryFocusRequester)
                        .focusProperties { up = topBarFocusRequester }
                )
                TvFocusButton(
                    text = "浏览演示片库",
                    icon = Icons.Default.AutoAwesome,
                    onClick = onSeedDemoLibrary,
                    modifier = Modifier.focusProperties { up = topBarFocusRequester }
                )
            }
        }
    }
}
