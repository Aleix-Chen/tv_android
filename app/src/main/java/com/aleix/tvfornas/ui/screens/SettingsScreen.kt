package com.aleix.tvfornas.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aleix.tvfornas.data.settings.AppSettings
import com.aleix.tvfornas.data.settings.AppSettingsRepository
import com.aleix.tvfornas.data.settings.DecoderPriority
import com.aleix.tvfornas.data.settings.LibraryViewMode
import com.aleix.tvfornas.data.settings.TopShelfMode
import com.aleix.tvfornas.ui.components.FormatBadgePill
import com.aleix.tvfornas.ui.components.TvFocusButton
import com.aleix.tvfornas.ui.components.TvSettingRow
import com.aleix.tvfornas.ui.theme.InfuseColors
import kotlinx.coroutines.launch

private enum class EditingApiKeyField(val title: String, val hint: String) {
    TMDB(
        title = "配置 TMDB API Key / Read Access Token（可选增强）",
        hint = "豆瓣评分与中文海报已支持免密钥自动刮削；配置 TMDB v3 Key 或 eyJ 开头的 v4 Token 可额外获取 4K 原画背景与剧集单集剧照"
    ),
    ASSRT(
        title = "配置射手网 (Assrt.net) API Token",
        hint = "用于在线搜索中文字幕（可在 assrt.net 个人面板免费获取）"
    ),
    OPENSUBTITLES(
        title = "配置 OpenSubtitles REST API Key",
        hint = "用于 OpenSubtitles v1 搜索与 SMB 64 位特征哈希帧级匹配"
    )
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    capabilities: com.aleix.tvfornas.player.DeviceMediaCapabilities,
    onRefreshCapabilities: () -> Unit,
    onClearContinueWatching: () -> Unit = {},
    settingsRepository: AppSettingsRepository,
    entryFocusRequester: FocusRequester,
    topBarFocusRequester: FocusRequester
) {
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    var editingField by remember { mutableStateOf<EditingApiKeyField?>(null) }
    var historyClearedNotice by remember { mutableStateOf(false) }

    val fontSizes = remember { listOf(20f, 24f, 28f, 34f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(top = 8.dp, start = 48.dp, end = 48.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // 1. Live TV Hardware Dolby Vision / Atmos / FFmpeg Capability Inspector
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = InfuseColors.SurfaceDark,
            border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "当前电视音画硬件与 FFmpeg 内核检测",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FormatBadgePill(
                                if (capabilities.ffmpegAvailable) {
                                    "FFmpeg 已就绪 (${capabilities.ffmpegVersion})"
                                } else {
                                    "FFmpeg 未加载"
                                }
                            )
                            if (capabilities.supportsDolbyVisionDisplay || capabilities.hardwareDolbyVisionDecoders.isNotEmpty()) {
                                FormatBadgePill("Dolby Vision 硬解支持")
                            }
                        }
                    }

                    TvFocusButton(
                        text = "重新检测硬件",
                        icon = Icons.Default.Refresh,
                        onClick = onRefreshCapabilities,
                        modifier = Modifier
                            .focusRequester(entryFocusRequester)
                            .focusProperties { up = topBarFocusRequester }
                    )
                }

                Text(
                    text = "显示动态范围支持：${capabilities.hdrSummary}",
                    color = InfuseColors.DolbyGold,
                    fontSize = 14.sp
                )
                Text(
                    text = "HDMI 音频源码直通能力：${capabilities.audioPassthroughSummary}",
                    color = InfuseColors.AtmosCyan,
                    fontSize = 14.sp
                )
                Text(
                    text = "硬件解码器：DV=${capabilities.hardwareDolbyVisionDecoders.ifEmpty { listOf("无 (启用 HEVC HDR10 兼容回退)") }.joinToString()} | HEVC=${capabilities.hardwareHevcDecoders.ifEmpty { listOf("FFmpeg 软解") }.joinToString()} | AV1=${capabilities.hardwareAv1Decoders.ifEmpty { listOf("FFmpeg/系统软解") }.joinToString()}",
                    color = InfuseColors.TextSecondary,
                    fontSize = 12.sp
                )
            }
        }

        // 1.5 Infuse Media Shelf & Browsing Display Details (Top Shelf, List/Grid, Spoilers, Filename, Fanart)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = InfuseColors.SurfaceDark,
            border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Infuse 媒体架与浏览展示细节（按确定键切换）",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )

                TvSettingRow(
                    title = "顶部媒体架 (Top Shelf) 展示模式",
                    subtitle = settings.topShelfMode.description,
                    valueLabel = settings.topShelfMode.label,
                    isHighlightedValue = settings.topShelfMode != TopShelfMode.HIDDEN,
                    onClick = {
                        val entries = TopShelfMode.entries
                        val next = entries[(entries.indexOf(settings.topShelfMode) + 1) % entries.size]
                        scope.launch { settingsRepository.updateTopShelfMode(next) }
                    }
                )

                TvSettingRow(
                    title = "媒体库浏览视图",
                    subtitle = "在默认海报网格 (Grid) 与带实时海报预览的清单视图 (List View) 之间切换",
                    valueLabel = settings.libraryViewMode.label,
                    isHighlightedValue = settings.libraryViewMode == LibraryViewMode.GRID,
                    onClick = {
                        val next = if (settings.libraryViewMode == LibraryViewMode.GRID) {
                            LibraryViewMode.LIST
                        } else {
                            LibraryViewMode.GRID
                        }
                        scope.launch { settingsRepository.updateLibraryViewMode(next) }
                    }
                )

                TvSettingRow(
                    title = "海报下方显示标题与评分",
                    subtitle = "关闭后网格仅展示纯净封面海报，聚焦时可在顶部媒体架查看片名",
                    valueLabel = if (settings.showPosterTitles) "显示" else "隐藏",
                    isHighlightedValue = settings.showPosterTitles,
                    onClick = {
                        scope.launch { settingsRepository.updateShowPosterTitles(!settings.showPosterTitles) }
                    }
                )

                TvSettingRow(
                    title = "使用完整原始文件名",
                    subtitle = "开启后显示 NAS 原始文件名代替豆瓣/TMDB 刮削中文译名",
                    valueLabel = if (settings.useFullFileName) "完整文件名" else "刮削片名",
                    isHighlightedValue = settings.useFullFileName,
                    onClick = {
                        scope.launch { settingsRepository.updateUseFullFileName(!settings.useFullFileName) }
                    }
                )

                TvSettingRow(
                    title = "显示文件扩展名 (.mkv / .mp4)",
                    subtitle = "在片名或文件名末尾附加容器格式扩展名后缀",
                    valueLabel = if (settings.showFileExtension) "显示" else "隐藏",
                    isHighlightedValue = settings.showFileExtension,
                    onClick = {
                        scope.launch { settingsRepository.updateShowFileExtension(!settings.showFileExtension) }
                    }
                )

                TvSettingRow(
                    title = "已观看与未看集数指示器",
                    subtitle = "在海报右上角显示 Infuse 琥珀色未看圆点、剧集未看集数角标与已看勾选",
                    valueLabel = if (settings.showWatchedIndicators) "已开启" else "已关闭",
                    isHighlightedValue = settings.showWatchedIndicators,
                    onClick = {
                        scope.launch { settingsRepository.updateShowWatchedIndicators(!settings.showWatchedIndicators) }
                    }
                )

                TvSettingRow(
                    title = "未观看剧集防剧透模糊（隐藏破坏者）",
                    subtitle = "自动对未观看单集的预览剧照进行毛玻璃模糊并隐藏含剧透的单集剧情简介",
                    valueLabel = if (settings.hideSpoilers) "已开启" else "已关闭",
                    isHighlightedValue = settings.hideSpoilers,
                    onClick = {
                        scope.launch { settingsRepository.updateHideSpoilers(!settings.hideSpoilers) }
                    }
                )

                TvSettingRow(
                    title = "网格浏览背景扇形大图 (Fanart)",
                    subtitle = "移动焦点浏览海报时，在背景渐显影片 16:9 剧照扇形大图（低内存设备可关闭进一步提速）",
                    valueLabel = if (settings.showGridFanart) "已开启" else "已关闭",
                    isHighlightedValue = settings.showGridFanart,
                    onClick = {
                        scope.launch { settingsRepository.updateShowGridFanart(!settings.showGridFanart) }
                    }
                )

                TvSettingRow(
                    title = "清理「最近观看 / 下一个清单」播放记录",
                    subtitle = "清空所有未看完影片的断点续播列表（不会删除 NAS 文件或已刮削海报）",
                    valueLabel = if (historyClearedNotice) "已清理完成" else "点击清理",
                    isHighlightedValue = historyClearedNotice,
                    onClick = {
                        onClearContinueWatching()
                        historyClearedNotice = true
                    }
                )
            }
        }

        // 2. 4K Dolby & Playback Engine Controls (Full-width rows so D-pad UP/DOWN never misses!)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = InfuseColors.SurfaceDark,
            border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "4K 杜比播放内核与字幕偏好（按确定键切换）",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )

                TvSettingRow(
                    title = "解码器调度策略",
                    subtitle = settings.decoderPriority.description,
                    valueLabel = settings.decoderPriority.label,
                    isHighlightedValue = settings.decoderPriority == DecoderPriority.HARDWARE_FIRST,
                    onClick = {
                        val entries = DecoderPriority.entries
                        val next = entries[(entries.indexOf(settings.decoderPriority) + 1) % entries.size]
                        scope.launch { settingsRepository.updateDecoderPriority(next) }
                    }
                )

                TvSettingRow(
                    title = "HDMI 音频源码直通 (Dolby Atmos / TrueHD / DTS)",
                    subtitle = "连接回音壁/功放时开启可点亮杜比全景声；若用电视内置喇叭播放无声可关闭改为 FFmpeg PCM 软解",
                    valueLabel = if (settings.enableAudioPassthrough) "已开启" else "已关闭 (PCM 软解)",
                    isHighlightedValue = settings.enableAudioPassthrough,
                    onClick = {
                        scope.launch {
                            settingsRepository.updateAudioPassthrough(!settings.enableAudioPassthrough)
                        }
                    }
                )

                TvSettingRow(
                    title = "杜比视界 Profile 7/8 自动兼容回退",
                    subtitle = "遇到电视硬解不支持的原盘双层杜比视界 Profile 时，自动平滑回退至硬件 HEVC HDR10 基础层防黑屏",
                    valueLabel = if (settings.enableDolbyVisionFallback) "已开启" else "已关闭",
                    isHighlightedValue = settings.enableDolbyVisionFallback,
                    onClick = {
                        scope.launch {
                            settingsRepository.updateDolbyVisionFallback(!settings.enableDolbyVisionFallback)
                        }
                    }
                )

                TvSettingRow(
                    title = "24p 电影自动帧率匹配",
                    subtitle = "播放时自动将电视 HDMI 刷新率匹配为影片原生帧率 (23.976 / 24 / 50 / 59.94Hz) 消除画面抖动",
                    valueLabel = if (settings.enableAutoFrameRate) "已开启" else "已关闭",
                    isHighlightedValue = settings.enableAutoFrameRate,
                    onClick = {
                        scope.launch {
                            settingsRepository.updateAutoFrameRate(!settings.enableAutoFrameRate)
                        }
                    }
                )

                TvSettingRow(
                    title = "外挂与在线字幕字号",
                    subtitle = "点击循环切换字幕在电视大屏上的显示大小 (20sp / 24sp / 28sp / 34sp)",
                    valueLabel = "${settings.subtitleFontSizeSp.toInt()} sp",
                    onClick = {
                        val idx = fontSizes.indexOfFirst { it == settings.subtitleFontSizeSp }
                        val nextSize = fontSizes[(idx + 1) % fontSizes.size]
                        scope.launch { settingsRepository.updateSubtitleFontSize(nextSize) }
                    }
                )
            }
        }

        // 3. API Keys via dedicated modal dialog (prevents inline TextField from trapping TV D-pad arrows!)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = InfuseColors.SurfaceDark,
            border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "TMDB 海报刮削与在线字幕源 API 配置",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "按确定键打开输入框后，可在电脑终端执行 ~/tv_android/scripts/adb_tv_debug.sh 192.168.31.239 input \"你的密钥\" 一秒隔空输入。",
                    color = InfuseColors.AmberGlow,
                    fontSize = 12.sp
                )

                TvSettingRow(
                    title = "TMDB API Key / Read Access Token",
                    subtitle = "用于自动识别 NAS 视频文件名并刮削高清中文海报、4K 背景图与评分",
                    valueLabel = maskKeyStatus(settings.tmdbApiKey),
                    isHighlightedValue = settings.tmdbApiKey.isNotBlank(),
                    onClick = { editingField = EditingApiKeyField.TMDB }
                )

                TvSettingRow(
                    title = "射手网 (Assrt.net) API Token",
                    subtitle = "用于在线搜索中文字幕包并自动匹配剧集集数",
                    valueLabel = maskKeyStatus(settings.assrtToken),
                    isHighlightedValue = settings.assrtToken.isNotBlank(),
                    onClick = { editingField = EditingApiKeyField.ASSRT }
                )

                TvSettingRow(
                    title = "OpenSubtitles REST API Key",
                    subtitle = "用于全球多语种字幕搜索及 SMB 64 位特征哈希帧级精准匹配",
                    valueLabel = maskKeyStatus(settings.openSubtitlesApiKey),
                    isHighlightedValue = settings.openSubtitlesApiKey.isNotBlank(),
                    onClick = { editingField = EditingApiKeyField.OPENSUBTITLES }
                )
            }
        }
    }

    editingField?.let { field ->
        val initialVal = when (field) {
            EditingApiKeyField.TMDB -> settings.tmdbApiKey
            EditingApiKeyField.ASSRT -> settings.assrtToken
            EditingApiKeyField.OPENSUBTITLES -> settings.openSubtitlesApiKey
        }
        ApiKeyEditDialog(
            title = field.title,
            hint = field.hint,
            initialValue = initialVal,
            onDismiss = { editingField = null },
            onSave = { newVal ->
                scope.launch {
                    when (field) {
                        EditingApiKeyField.TMDB -> settingsRepository.updateTmdbApiKey(newVal)
                        EditingApiKeyField.ASSRT -> settingsRepository.updateAssrtToken(newVal)
                        EditingApiKeyField.OPENSUBTITLES -> settingsRepository.updateOpenSubtitlesApiKey(newVal)
                    }
                    editingField = null
                }
            }
        )
    }
}

@Composable
private fun ApiKeyEditDialog(
    title: String,
    hint: String,
    initialValue: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    val focusManager = LocalFocusManager.current
    val saveBtnRequester = remember { FocusRequester() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.68f),
            shape = RoundedCornerShape(20.dp),
            color = InfuseColors.SurfaceDark,
            border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(hint, color = InfuseColors.TextSecondary, fontSize = 13.sp)

                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text("API Key / Token") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                                runCatching { saveBtnRequester.requestFocus() }
                                    .onFailure { focusManager.moveFocus(FocusDirection.Down) }
                                true
                            } else {
                                false
                            }
                        }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TvFocusButton(
                        text = "清空密钥",
                        onClick = { value = "" }
                    )
                    Row {
                        TvFocusButton(text = "取消", onClick = onDismiss)
                        Spacer(Modifier.width(12.dp))
                        TvFocusButton(
                            text = "保存",
                            icon = Icons.Default.Save,
                            isPrimary = true,
                            onClick = { onSave(value) },
                            modifier = Modifier.focusRequester(saveBtnRequester)
                        )
                    }
                }
            }
        }
    }
}

private fun maskKeyStatus(raw: String): String {
    val clean = raw.trim()
    if (clean.isEmpty()) return "未配置 (点击填写)"
    val tail = clean.takeLast(4)
    return "已配置 (••••$tail)"
}
