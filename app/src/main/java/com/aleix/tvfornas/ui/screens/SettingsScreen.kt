package com.aleix.tvfornas.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aleix.tvfornas.data.settings.AppSettings
import com.aleix.tvfornas.data.settings.AppSettingsRepository
import com.aleix.tvfornas.data.settings.DecoderPriority
import com.aleix.tvfornas.player.DolbyCapabilityDetector
import com.aleix.tvfornas.ui.components.FormatBadgePill
import com.aleix.tvfornas.ui.components.TvFocusButton
import com.aleix.tvfornas.ui.theme.InfuseColors
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settings: AppSettings,
    settingsRepository: AppSettingsRepository
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val capabilities = remember { DolbyCapabilityDetector.inspect(context) }

    var tmdbKey by remember(settings.tmdbApiKey) { mutableStateOf(settings.tmdbApiKey) }
    var assrtToken by remember(settings.assrtToken) { mutableStateOf(settings.assrtToken) }
    var openSubKey by remember(settings.openSubtitlesApiKey) { mutableStateOf(settings.openSubtitlesApiKey) }
    var savedToast by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 88.dp, start = 48.dp, end = 48.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // 1. Live TV Hardware Dolby Vision / Atmos / FFmpeg Capability Inspector
        item {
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
                        Text("当前电视音画硬件与 FFmpeg 内核检测", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FormatBadgePill(if (capabilities.ffmpegAvailable) "FFmpeg 已就绪 (${capabilities.ffmpegVersion})" else "FFmpeg 未加载")
                            if (capabilities.supportsDolbyVisionDisplay || capabilities.hardwareDolbyVisionDecoders.isNotEmpty()) {
                                FormatBadgePill("Dolby Vision 硬解支持")
                            }
                        }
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
                        text = "硬件解码器列表：DV=${capabilities.hardwareDolbyVisionDecoders.ifEmpty { listOf("无 (将启用 HEVC HDR10 兼容回退)") }.joinToString()} | HEVC=${capabilities.hardwareHevcDecoders.ifEmpty { listOf("FFmpeg 软解") }.joinToString()} | AV1=${capabilities.hardwareAv1Decoders.ifEmpty { listOf("FFmpeg/系统软解") }.joinToString()}",
                        color = InfuseColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // 2. 4K Dolby & Playback Engine Controls
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = InfuseColors.SurfaceDark,
                border = BorderStroke(1.dp, InfuseColors.BorderSubtle)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("4K 杜比播放内核与字幕偏好", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)

                    Text("解码器调度策略：", color = InfuseColors.TextSecondary, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DecoderPriority.entries.forEach { priority ->
                            TvFocusButton(
                                text = priority.label,
                                isSelected = settings.decoderPriority == priority,
                                onClick = {
                                    scope.launch { settingsRepository.updateDecoderPriority(priority) }
                                }
                            )
                        }
                    }
                    Text(settings.decoderPriority.description, color = InfuseColors.TextMuted, fontSize = 12.sp)

                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        TvFocusButton(
                            text = if (settings.enableAudioPassthrough) "HDMI 音频源码直通：已开启" else "HDMI 音频源码直通：已关闭 (PCM 软解)",
                            isSelected = settings.enableAudioPassthrough,
                            onClick = {
                                scope.launch {
                                    settingsRepository.updateAudioPassthrough(!settings.enableAudioPassthrough)
                                }
                            }
                        )
                        TvFocusButton(
                            text = if (settings.enableDolbyVisionFallback) "杜比视界 Profile 7/8 硬件兼容回退：已开启" else "杜比视界兼容回退：已关闭",
                            isSelected = settings.enableDolbyVisionFallback,
                            onClick = {
                                scope.launch {
                                    settingsRepository.updateDolbyVisionFallback(!settings.enableDolbyVisionFallback)
                                }
                            }
                        )
                        TvFocusButton(
                            text = if (settings.enableAutoFrameRate) "24p 自动帧率匹配：已开启" else "24p 自动帧率匹配：已关闭",
                            isSelected = settings.enableAutoFrameRate,
                            onClick = {
                                scope.launch {
                                    settingsRepository.updateAutoFrameRate(!settings.enableAutoFrameRate)
                                }
                            }
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("外挂字幕字号：", color = InfuseColors.TextSecondary, fontSize = 14.sp)
                        listOf(20f to "标准 (20)", 24f to "影院推荐 (24)", 28f to "大字号 (28)", 34f to "超大 (34)").forEach { (spVal, label) ->
                            TvFocusButton(
                                text = label,
                                isSelected = settings.subtitleFontSizeSp == spVal,
                                onClick = {
                                    scope.launch { settingsRepository.updateSubtitleFontSize(spVal) }
                                }
                            )
                        }
                    }
                }
            }
        }

        // 3. API Keys for TMDB Poster Scraping & Online Subtitles (Assrt + OpenSubtitles)
        item {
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
                    Text("TMDB 海报刮削与在线字幕源 API 配置", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "ADB 调试快捷技巧：在电视上聚焦输入框后，可在电脑终端执行 adb shell input text \"你的密钥\" 一秒输入长密钥，或在编译前写入 local.properties。",
                        color = InfuseColors.AmberGlow,
                        fontSize = 12.sp
                    )

                    OutlinedTextField(
                        value = tmdbKey,
                        onValueChange = { tmdbKey = it },
                        label = { Text("TMDB API Key (v3) 或 Read Access Token (v4 Bearer)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = assrtToken,
                        onValueChange = { assrtToken = it },
                        label = { Text("射手网 (Assrt.net) API Token（用于中文字幕搜索）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = openSubKey,
                        onValueChange = { openSubKey = it },
                        label = { Text("OpenSubtitles REST API Key（支持 SMB 64 位哈希帧级精确匹配）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    savedToast?.let { msg ->
                        Text(msg, color = InfuseColors.SuccessGreen, fontSize = 13.sp)
                    }

                    Spacer(Modifier.height(4.dp))
                    TvFocusButton(
                        text = "保存 API 密钥配置",
                        icon = Icons.Default.Save,
                        isPrimary = true,
                        onClick = {
                            scope.launch {
                                settingsRepository.updateTmdbApiKey(tmdbKey)
                                settingsRepository.updateAssrtToken(assrtToken)
                                settingsRepository.updateOpenSubtitlesApiKey(openSubKey)
                                savedToast = "密钥已保存至电视本地安全存储！"
                            }
                        }
                    )
                }
            }
        }
    }
}
