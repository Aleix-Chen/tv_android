package com.aleix.tvfornas.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aleix.tvfornas.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "tv_for_nas_settings")

enum class DecoderPriority(val label: String, val description: String) {
    HARDWARE_FIRST(
        label = "硬解优先 (推荐 4K 杜比)",
        description = "优先调用电视硬件 MediaCodec 点亮杜比视界/HDR10，冷门编码自动回退 FFmpeg 软解"
    ),
    FFMPEG_FIRST(
        label = "FFmpeg 扩展优先",
        description = "优先使用内置 FFmpeg 解码音视频，适合老旧封装或硬解异常片源"
    ),
    FFMPEG_AUDIO_ONLY(
        label = "视频硬解 + 音频软解 PCM",
        description = "视频保持硬件 4K HDR 解码，多声道音频由 FFmpeg 解码为 PCM 输出至电视扬声器"
    )
}

data class AppSettings(
    val tmdbApiKey: String = BuildConfig.DEFAULT_TMDB_API_KEY,
    val assrtToken: String = BuildConfig.DEFAULT_ASSRT_TOKEN,
    val openSubtitlesApiKey: String = BuildConfig.DEFAULT_OPENSUBTITLES_API_KEY,
    val decoderPriority: DecoderPriority = DecoderPriority.HARDWARE_FIRST,
    val enableAudioPassthrough: Boolean = true,
    val enableDolbyVisionFallback: Boolean = true,
    val enableAutoFrameRate: Boolean = true,
    val preferredSubtitleLanguage: String = "zh-CN",
    val subtitleFontSizeSp: Float = 24f
)

class AppSettingsRepository(private val context: Context) {

    private object Keys {
        val TMDB_API_KEY = stringPreferencesKey("tmdb_api_key")
        val ASSRT_TOKEN = stringPreferencesKey("assrt_token")
        val OPENSUBTITLES_API_KEY = stringPreferencesKey("opensubtitles_api_key")
        val DECODER_PRIORITY = stringPreferencesKey("decoder_priority")
        val ENABLE_AUDIO_PASSTHROUGH = booleanPreferencesKey("enable_audio_passthrough")
        val ENABLE_DV_FALLBACK = booleanPreferencesKey("enable_dv_fallback")
        val ENABLE_AUTO_FRAME_RATE = booleanPreferencesKey("enable_auto_frame_rate")
        val PREFERRED_SUB_LANG = stringPreferencesKey("preferred_subtitle_lang")
        val SUBTITLE_FONT_SIZE_SP = floatPreferencesKey("subtitle_font_size_sp")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val priorityName = prefs[Keys.DECODER_PRIORITY]
        val priority = DecoderPriority.entries.firstOrNull { it.name == priorityName }
            ?: DecoderPriority.HARDWARE_FIRST

        AppSettings(
            tmdbApiKey = prefs[Keys.TMDB_API_KEY]?.ifBlank { BuildConfig.DEFAULT_TMDB_API_KEY }
                ?: BuildConfig.DEFAULT_TMDB_API_KEY,
            assrtToken = prefs[Keys.ASSRT_TOKEN]?.ifBlank { BuildConfig.DEFAULT_ASSRT_TOKEN }
                ?: BuildConfig.DEFAULT_ASSRT_TOKEN,
            openSubtitlesApiKey = prefs[Keys.OPENSUBTITLES_API_KEY]?.ifBlank { BuildConfig.DEFAULT_OPENSUBTITLES_API_KEY }
                ?: BuildConfig.DEFAULT_OPENSUBTITLES_API_KEY,
            decoderPriority = priority,
            enableAudioPassthrough = prefs[Keys.ENABLE_AUDIO_PASSTHROUGH] ?: true,
            enableDolbyVisionFallback = prefs[Keys.ENABLE_DV_FALLBACK] ?: true,
            enableAutoFrameRate = prefs[Keys.ENABLE_AUTO_FRAME_RATE] ?: true,
            preferredSubtitleLanguage = prefs[Keys.PREFERRED_SUB_LANG] ?: "zh-CN",
            subtitleFontSizeSp = prefs[Keys.SUBTITLE_FONT_SIZE_SP] ?: 24f
        )
    }

    suspend fun updateTmdbApiKey(value: String) {
        context.dataStore.edit { it[Keys.TMDB_API_KEY] = value.trim() }
    }

    suspend fun updateAssrtToken(value: String) {
        context.dataStore.edit { it[Keys.ASSRT_TOKEN] = value.trim() }
    }

    suspend fun updateOpenSubtitlesApiKey(value: String) {
        context.dataStore.edit { it[Keys.OPENSUBTITLES_API_KEY] = value.trim() }
    }

    suspend fun updateDecoderPriority(priority: DecoderPriority) {
        context.dataStore.edit { it[Keys.DECODER_PRIORITY] = priority.name }
    }

    suspend fun updateAudioPassthrough(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ENABLE_AUDIO_PASSTHROUGH] = enabled }
    }

    suspend fun updateDolbyVisionFallback(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ENABLE_DV_FALLBACK] = enabled }
    }

    suspend fun updateAutoFrameRate(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ENABLE_AUTO_FRAME_RATE] = enabled }
    }

    suspend fun updateSubtitleFontSize(sizeSp: Float) {
        context.dataStore.edit { it[Keys.SUBTITLE_FONT_SIZE_SP] = sizeSp.coerceIn(16f, 42f) }
    }
}
