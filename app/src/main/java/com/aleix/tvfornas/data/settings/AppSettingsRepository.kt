package com.aleix.tvfornas.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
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

enum class LibraryOption(val label: String, val hint: String, val default: Boolean) {
    LIST("清单视图", "关闭后显示海报网格", false),
    TITLES("海报标题", "在海报下显示片名", true),
    FILES("完整文件名", "在片名下显示源文件名", false),
    EXTENSIONS("文件扩展名", "在文件名或片名后显示格式", false),
    WATCHED("观看标记", "显示已看勾选和播放进度", true),
    SPOILERS("隐藏剧透", "模糊未看剧集的图片，隐藏简介和文件名", true),
    BACKDROPS("背景剧照", "按焦点切换背景，关闭可降低内存占用", true),
    AUTO_SCAN("自动更新媒体库", "启动应用或添加共享时连接 NAS，扫描视频并匹配资料", true),
    DOUBAN("匹配豆瓣资料", "向豆瓣查询片名，匹配公开评分与海报，找不到时保留本地资料", true);

    val key = booleanPreferencesKey("library_$name")
}

enum class Shelf(val label: String) { RECENT("最近观看"), ADDED("最近新增"), OFF("关闭") }

data class AppSettings(
    val library: Set<LibraryOption> = LibraryOption.entries.filter { it.default }.toSet(),
    val shelf: Shelf = Shelf.RECENT,
    val shelfSince: Long = 0L,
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
        val SHELF = stringPreferencesKey("home_shelf")
        val SINCE = longPreferencesKey("home_since")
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
            library = LibraryOption.entries.filter { prefs[it.key] ?: it.default }.toSet(),
            shelf = Shelf.entries.find { it.name == prefs[Keys.SHELF] } ?: Shelf.RECENT,
            shelfSince = prefs[Keys.SINCE] ?: 0L,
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

    suspend fun toggle(option: LibraryOption) {
        context.dataStore.edit { it[option.key] = !(it[option.key] ?: option.default) }
    }

    suspend fun setShelf(shelf: Shelf) {
        context.dataStore.edit { it[Keys.SHELF] = shelf.name }
    }

    suspend fun clearRecent() {
        context.dataStore.edit { it[Keys.SINCE] = System.currentTimeMillis() }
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
