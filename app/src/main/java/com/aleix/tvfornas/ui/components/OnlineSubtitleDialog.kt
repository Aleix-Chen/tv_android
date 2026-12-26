package com.aleix.tvfornas.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aleix.tvfornas.data.local.MediaItemEntity
import com.aleix.tvfornas.data.metadata.MediaFilenameParser
import com.aleix.tvfornas.data.settings.AppSettings
import com.aleix.tvfornas.data.subtitle.DownloadedSubtitle
import com.aleix.tvfornas.data.subtitle.OnlineSubtitleCandidate
import com.aleix.tvfornas.data.subtitle.OnlineSubtitleRepository
import com.aleix.tvfornas.ui.theme.InfuseColors
import kotlinx.coroutines.launch

/**
 * Reusable TV remote-friendly modal for searching & downloading online subtitles
 * from Assrt (射手网), OpenSubtitles (with 64-bit SMB moviehash), and NAS same-folder sidecars.
 */
@Composable
fun OnlineSubtitleDialog(
    mediaItem: MediaItemEntity,
    settings: AppSettings,
    subtitleRepository: OnlineSubtitleRepository,
    onSubtitleDownloaded: (DownloadedSubtitle) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val defaultQuery = remember(mediaItem.id) {
        MediaFilenameParser.parse(mediaItem.fileName).cleanTitle.ifBlank { mediaItem.title }
    }
    var query by remember { mutableStateOf(defaultQuery) }
    var isSearching by remember { mutableStateOf(false) }
    var downloadingId by remember { mutableStateOf<String?>(null) }
    var candidates by remember { mutableStateOf<List<OnlineSubtitleCandidate>>(emptyList()) }
    var warnings by remember { mutableStateOf<List<String>>(emptyList()) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val searchFocus = remember { FocusRequester() }
    val firstResult = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    fun triggerSearch() {
        if (isSearching || downloadingId != null) return
        keyboard?.hide()
        searchFocus.requestFocus()
        isSearching = true
        candidates = emptyList()
        warnings = emptyList()
        scope.launch {
            statusMessage = null
            val report = subtitleRepository.searchAllSources(
                mediaItem = mediaItem,
                customQuery = query,
                settings = settings
            )
            candidates = report.results.distinctBy { it.provider to it.id }
            warnings = report.warnings
            if (report.results.isEmpty()) {
                statusMessage = "没有匹配的字幕，请精简关键词或检查字幕源设置。"
            }
            isSearching = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        LaunchedEffect(mediaItem.id) {
            triggerSearch()
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.68f)
                .fillMaxHeight(0.76f),
            shape = RoundedCornerShape(20.dp),
            color = InfuseColors.SurfaceDark,
            border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isSearching) "正在搜索字幕…" else "字幕  ·  ${candidates.size} 条结果",
                        color = InfuseColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold
                    )
                    TvFocusButton("关闭", onClick = onDismiss, contentPadding = PaddingValues(12.dp, 6.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("片名或关键词") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { triggerSearch() }),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = InfuseColors.AmberPrimary,
                            unfocusedBorderColor = InfuseColors.BorderSubtle,
                            focusedTextColor = InfuseColors.TextPrimary,
                            unfocusedTextColor = InfuseColors.TextPrimary
                        )
                    )
                    TvFocusButton(
                        text = "搜索",
                        modifier = Modifier.focusRequester(searchFocus).focusProperties { canFocus = true },
                        icon = Icons.Default.Search,
                        isPrimary = true,
                        onClick = { if (!isSearching) triggerSearch() }
                    )
                }

                val note = statusMessage ?: warnings.joinToString("  ·  ")
                if (note.isNotEmpty()) {
                    Text(note, Modifier.padding(top = 5.dp), color = InfuseColors.AmberGlow,
                        fontSize = 12.sp, maxLines = if (candidates.isEmpty()) 2 else 1,
                        overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(8.dp))

                if (isSearching) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(color = InfuseColors.AmberPrimary)
                            Text("正在查询本地和在线字幕…", color = InfuseColors.TextSecondary)
                        }
                    }
                } else if (candidates.isNotEmpty()) {
                    val results = candidates
                    var needsFocus by remember(results) { mutableStateOf(true) }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(results, key = { _, it -> "${it.provider}:${it.id}" }) { index, candidate ->
                            if (index == 0 && needsFocus) {
                                LaunchedEffect(Unit) {
                                    firstResult.requestFocus()
                                    needsFocus = false
                                }
                            }
                            SubtitleCandidateRow(
                                modifier = if (index == 0) Modifier.focusRequester(firstResult) else Modifier,
                                candidate = candidate,
                                isDownloading = downloadingId == candidate.id,
                                onSelect = {
                                    if (downloadingId != null) return@SubtitleCandidateRow
                                    scope.launch {
                                        downloadingId = candidate.id
                                        statusMessage = "正在下载并自动转码为 UTF-8：${candidate.title} ..."
                                        subtitleRepository.downloadAndPrepareSubtitle(
                                            candidate = candidate,
                                            mediaItem = mediaItem,
                                            settings = settings
                                        ).onSuccess { downloaded ->
                                            downloadingId = null
                                            onSubtitleDownloaded(downloaded)
                                        }.onFailure { err ->
                                            downloadingId = null
                                            statusMessage = "下载失败：${err.message}"
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubtitleCandidateRow(
    modifier: Modifier,
    candidate: OnlineSubtitleCandidate,
    isDownloading: Boolean,
    onSelect: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .focusProperties { canFocus = true }
            .onFocusChanged { focused = it.hasFocus }
            .clickable { onSelect() },
        shape = RoundedCornerShape(12.dp),
        color = if (focused) Color(0xFF252E42) else InfuseColors.SurfaceElevated,
        border = BorderStroke(
            width = if (focused) 2.dp else 1.dp,
            color = if (focused) InfuseColors.AmberGlow else InfuseColors.BorderSubtle
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = candidate.title,
                    color = InfuseColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = if (focused) 2 else 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append("${candidate.provider.displayName}   ·   ${candidate.format}   ·   ")
                        append(candidate.languageLabel)
                        if (candidate.isHashMatched) append("   ·   精确匹配")
                        if (candidate.downloadCount > 0) {
                            append(" · 下载热度 ${candidate.downloadCount}")
                        }
                    },
                    color = InfuseColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontSize = 12.sp
                )
            }

            Spacer(Modifier.width(16.dp))

            Box(
                modifier = Modifier
                    .background(
                        color = if (focused) InfuseColors.AmberPrimary else Color(0x26FFFFFF),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .padding(horizontal = 9.dp, vertical = 5.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Icon(
                        imageVector = if (isDownloading) Icons.Default.Subtitles else Icons.Default.CloudDownload,
                        contentDescription = null,
                        tint = if (focused) Color.Black else InfuseColors.TextPrimary
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isDownloading) "加载中..." else "加载字幕",
                        color = if (focused) Color.Black else InfuseColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
