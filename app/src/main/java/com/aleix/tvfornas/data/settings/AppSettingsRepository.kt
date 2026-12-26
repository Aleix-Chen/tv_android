package com.aleix.tvfornas.data.settings

import android.content.Context
import androidx.compose.runtime.Immutable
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

enum class TopShelfMode(val label: String, val description: String) {
    UP_NEXT(
        label = "最近观看 / 下一个清单",
        description = "媒体架优先展示未看完的影片与正在追更剧集的下一集"
    ),
    RECENTLY_ADDED(
        label = "最近新增",
        description = "媒体架展示最近从 NAS 入库与刮削的新影片"
    ),
    HIDDEN(
        label = "精简隐藏",
        description = "收起顶部大图媒体架，直接显示分类海报网格或清单"
    )
}

enum class LibraryViewMode(val label: String) {
    GRID("海报网格"),
    LIST("清单视图")
}

@Immutable
data class AppSettings(
    val tmdbApiKey: String = BuildConfig.DEFAULT_TMDB_API_KEY,
    val assrtToken: String = BuildConfig.DEFAULT_ASSRT_TOKEN,
    val openSubtitlesApiKey: String = BuildConfig.DEFAULT_OPENSUBTITLES_API_KEY,
    val decoderPriority: DecoderPriority = DecoderPriority.HARDWARE_FIRST,
    val enableAudioPassthrough: Boolean = true,
    val enableDolbyVisionFallback: Boolean = true,
    val enableAutoFrameRate: Boolean = true,
    val preferredSubtitleLanguage: String = "zh-CN",
    val subtitleFontSizeSp: Float = 24f,
    // Infuse Media Library & Browsing Details
    val topShelfMode: TopShelfMode = TopShelfMode.UP_NEXT,
    val libraryViewMode: LibraryViewMode = LibraryViewMode.GRID,
    val showPosterTitles: Boolean = true,
    val useFullFileName: Boolean = false,
    val showFileExtension: Boolean = false,
    val showWatchedIndicators: Boolean = true,
    val hideSpoilers: Boolean = true,
    val showGridFanart: Boolean = true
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

        val TOP_SHELF_MODE = stringPreferencesKey("top_shelf_mode")
        val LIBRARY_VIEW_MODE = stringPreferencesKey("library_view_mode")
        val SHOW_POSTER_TITLES = booleanPreferencesKey("show_poster_titles")
        val USE_FULL_FILE_NAME = booleanPreferencesKey("use_full_file_name")
        val SHOW_FILE_EXTENSION = booleanPreferencesKey("show_file_extension")
        val SHOW_WATCHED_INDICATORS = booleanPreferencesKey("show_watched_indicators")
        val HIDE_SPOILERS = booleanPreferencesKey("hide_spoilers")
        val SHOW_GRID_FANART = booleanPreferencesKey("show_grid_fanart")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val priority = DecoderPriority.entries.firstOrNull { it.name == prefs[Keys.DECODER_PRIORITY] }
            ?: DecoderPriority.HARDWARE_FIRST
        val shelfMode = TopShelfMode.entries.firstOrNull { it.name == prefs[Keys.TOP_SHELF_MODE] }
            ?: TopShelfMode.UP_NEXT
        val viewMode = LibraryViewMode.entries.firstOrNull { it.name == prefs[Keys.LIBRARY_VIEW_MODE] }
            ?: LibraryViewMode.GRID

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
            subtitleFontSizeSp = prefs[Keys.SUBTITLE_FONT_SIZE_SP] ?: 24f,
            topShelfMode = shelfMode,
            libraryViewMode = viewMode,
            showPosterTitles = prefs[Keys.SHOW_POSTER_TITLES] ?: true,
            useFullFileName = prefs[Keys.USE_FULL_FILE_NAME] ?: false,
            showFileExtension = prefs[Keys.SHOW_FILE_EXTENSION] ?: false,
            showWatchedIndicators = prefs[Keys.SHOW_WATCHED_INDICATORS] ?: true,
            hideSpoilers = prefs[Keys.HIDE_SPOILERS] ?: true,
            showGridFanart = prefs[Keys.SHOW_GRID_FANART] ?: true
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

    suspend fun updateTopShelfMode(mode: TopShelfMode) {
        context.dataStore.edit { it[Keys.TOP_SHELF_MODE] = mode.name }
    }

    suspend fun updateLibraryViewMode(mode: LibraryViewMode) {
        context.dataStore.edit { it[Keys.LIBRARY_VIEW_MODE] = mode.name }
    }

    suspend fun updateShowPosterTitles(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_POSTER_TITLES] = show }
    }

    suspend fun updateUseFullFileName(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USE_FULL_FILE_NAME] = enabled }
    }

    suspend fun updateShowFileExtension(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_FILE_EXTENSION] = show }
    }

    suspend fun updateShowWatchedIndicators(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_WATCHED_INDICATORS] = show }
    }

    suspend fun updateHideSpoilers(hide: Boolean) {
        context.dataStore.edit { it[Keys.HIDE_SPOILERS] = hide }
    }

    suspend fun updateShowGridFanart(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_GRID_FANART] = show }
    }
}
