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
import com.aleix.tvfornas.data.settings.LibraryOption
import com.aleix.tvfornas.data.settings.Shelf
import com.aleix.tvfornas.player.DolbyCapabilityDetector
import com.aleix.tvfornas.ui.components.FormatBadgePill
import com.aleix.tvfornas.ui.components.TvFocusButton
import com.aleix.tvfornas.ui.components.TvSettingRow
import com.aleix.tvfornas.ui.theme.InfuseColors
import kotlinx.coroutines.launch

private enum class EditingApiKeyField(val title: String, val hint: String) {
    TMDB(
        title = "配置 TMDB API Key / Read Access Token",
        hint = "支持 32 位 v3 API Key 或 eyJ 开头的 v4 Bearer Token，用于海报墙中文刮削"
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
    settingsRepository: AppSettingsRepository,
    entryFocusRequester: FocusRequester,
    topBarFocusRequester: FocusRequester
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    var capabilities by remember { mutableStateOf(DolbyCapabilityDetector.inspect(context)) }
    var editingField by remember { mutableStateOf<EditingApiKeyField?>(null) }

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
                        onClick = { capabilities = DolbyCapabilityDetector.inspect(context) },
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

        Surface(shape = RoundedCornerShape(18.dp), color = InfuseColors.SurfaceDark) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("媒体库与海报墙", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                TvSettingRow("顶部媒体架", "最近观看 / 最近新增 / 关闭", settings.shelf.label, {
                    scope.launch {
                        settingsRepository.setShelf(Shelf.entries[(settings.shelf.ordinal + 1) % Shelf.entries.size])
                    }
                })
                TvSettingRow("清空最近观看", "只清空顶部媒体架，保留续播进度和已看标记", "清空", {
                    scope.launch { settingsRepository.clearRecent() }
                })
                LibraryOption.entries.forEach { option ->
                    val enabled = option in settings.library
                    TvSettingRow(option.label, option.hint, if (enabled) "开启" else "关闭", {
                        scope.launch { settingsRepository.toggle(option) }
                    }, isHighlightedValue = enabled)
                }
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
