package com.aleix.tvfornas.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderCounters
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.aleix.tvfornas.data.nas.CompositeNasDataSourceFactory
import com.aleix.tvfornas.data.settings.DecoderPriority
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

data class TrackOption(
    val id: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val detail: String,
    val isSelected: Boolean
)

data class PlaybackDiagnostics(
    val videoCodec: String = "检测中",
    val videoDecoder: String = "待初始化",
    val resolution: String = "-",
    val frameRate: Float = 0f,
    val dynamicRange: String = "SDR",
    val isDolbyVision: Boolean = false,
    val isHdr: Boolean = false,
    val audioCodec: String = "检测中",
    val audioDecoder: String = "待初始化",
    val audioChannels: String = "-",
    val isDolbyAtmos: Boolean = false,
    val outputMode: String = "-",
    val droppedVideoFrames: Int = 0
)

@OptIn(UnstableApi::class)
class PlayerController(
    private val context: Context,
    private val dataSourceFactory: CompositeNasDataSourceFactory
) {
    var exoPlayer: ExoPlayer? = null
        private set

    private var trackSelector: DefaultTrackSelector? = null

    private val _diagnostics = MutableStateFlow(PlaybackDiagnostics())
    val diagnostics: StateFlow<PlaybackDiagnostics> = _diagnostics.asStateFlow()

    private val _audioTracks = MutableStateFlow<List<TrackOption>>(emptyList())
    val audioTracks: StateFlow<List<TrackOption>> = _audioTracks.asStateFlow()

    private val _embeddedSubtitleTracks = MutableStateFlow<List<TrackOption>>(emptyList())
    val embeddedSubtitleTracks: StateFlow<List<TrackOption>> = _embeddedSubtitleTracks.asStateFlow()

    private val _playbackError = MutableStateFlow<String?>(null)
    val playbackError: StateFlow<String?> = _playbackError.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isBuffering = MutableStateFlow(true)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

    private val _isEnded = MutableStateFlow(false)
    val isEnded: StateFlow<Boolean> = _isEnded.asStateFlow()

    fun initializePlayer(
        uri: String,
        startPositionMs: Long,
        decoderPriority: DecoderPriority,
        enableAudioPassthrough: Boolean,
        enableDolbyVisionFallback: Boolean
    ): ExoPlayer {
        release()
        _playbackError.value = null
        _isEnded.value = false
        _diagnostics.value = PlaybackDiagnostics()

        val renderersFactory = TvForNasRenderersFactory(
            context = context,
            decoderPriority = decoderPriority,
            enableAudioPassthrough = enableAudioPassthrough,
            enableDolbyVisionFallback = enableDolbyVisionFallback
        )

        val selector = DefaultTrackSelector(context).apply {
            parameters = buildUponParameters()
                .setPreferredTextLanguages("zh", "zh-CN", "zh-Hans", "zho", "chi", "zh-TW", "en")
                .setPreferredAudioLanguages("zh", "zho", "chi", "en", "ja")
                .build()
        }
        trackSelector = selector

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 60_000,
                /* bufferForPlaybackMs = */ 2_000,
                /* bufferForPlaybackAfterRebufferMs = */ 4_000
            )
            .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val player = ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setTrackSelector(selector)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .build()

        attachListeners(player, enableAudioPassthrough, decoderPriority)

        val mediaItem = MediaItem.fromUri(uri)
        player.setMediaItem(mediaItem, startPositionMs.coerceAtLeast(0L))
        player.prepare()
        player.playWhenReady = true

        exoPlayer = player
        return player
    }

    fun selectAudioTrack(option: TrackOption) {
        val player = exoPlayer ?: return
        val groups = player.currentTracks.groups
        val targetGroup = groups.getOrNull(option.groupIndex) ?: return
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setOverrideForType(
                TrackSelectionOverride(targetGroup.mediaTrackGroup, listOf(option.trackIndex))
            )
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .build()
    }

    fun selectEmbeddedSubtitleTrack(option: TrackOption?) {
        val player = exoPlayer ?: return
        if (option == null) {
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
        } else {
            val groups = player.currentTracks.groups
            val targetGroup = groups.getOrNull(option.groupIndex) ?: return
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(
                    TrackSelectionOverride(targetGroup.mediaTrackGroup, listOf(option.trackIndex))
                )
                .build()
        }
    }

    fun release() {
        exoPlayer?.release()
        exoPlayer = null
        trackSelector = null
    }

    private fun attachListeners(
        player: ExoPlayer,
        enableAudioPassthrough: Boolean,
        decoderPriority: DecoderPriority
    ) {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _isPlaying.value = isPlaying
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                _isBuffering.value = playbackState == Player.STATE_BUFFERING
                _isEnded.value = playbackState == Player.STATE_ENDED
            }

            override fun onTracksChanged(tracks: Tracks) {
                refreshTrackLists(tracks)
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    _diagnostics.update {
                        it.copy(resolution = "${videoSize.width} × ${videoSize.height}")
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                _playbackError.value = "播放出错 (${error.errorCodeName}): ${error.localizedMessage ?: "未知解码或网络异常"}"
            }
        })

        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onVideoDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long
            ) {
                val modeTag = if (decoderName.contains("ffmpeg", ignoreCase = true)) "FFmpeg 软解" else "MediaCodec 硬解"
                _diagnostics.update { it.copy(videoDecoder = "$decoderName ($modeTag)") }
            }

            override fun onVideoInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: Format,
                decoderReuseEvaluation: DecoderReuseEvaluation?
            ) {
                val isDv = format.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION ||
                    format.codecs?.startsWith("dvh", ignoreCase = true) == true ||
                    format.codecs?.startsWith("dav1", ignoreCase = true) == true
                val transfer = format.colorInfo?.colorTransfer ?: C.INDEX_UNSET
                val dynamicRange = when {
                    isDv -> "Dolby Vision (杜比视界)"
                    transfer == C.COLOR_TRANSFER_ST2084 -> "HDR10 / PQ"
                    transfer == C.COLOR_TRANSFER_HLG -> "HLG HDR"
                    ColorInfo.isTransferHdr(format.colorInfo) -> "HDR"
                    else -> "SDR"
                }
                _diagnostics.update {
                    it.copy(
                        videoCodec = formatVideoMime(format),
                        frameRate = if (format.frameRate > 0f) format.frameRate else it.frameRate,
                        dynamicRange = dynamicRange,
                        isDolbyVision = isDv,
                        isHdr = isDv || dynamicRange != "SDR",
                        resolution = if (format.width > 0 && format.height > 0) {
                            "${format.width} × ${format.height}"
                        } else {
                            it.resolution
                        }
                    )
                }
            }

            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long
            ) {
                _diagnostics.update { it.copy(audioDecoder = decoderName) }
            }

            override fun onAudioInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: Format,
                decoderReuseEvaluation: DecoderReuseEvaluation?
            ) {
                val mime = format.sampleMimeType.orEmpty()
                val isAtmos = mime == MimeTypes.AUDIO_E_AC3_JOC ||
                    (mime == MimeTypes.AUDIO_TRUEHD && (format.label?.contains("atmos", ignoreCase = true) == true || format.channelCount >= 8))
                val passthroughActive = enableAudioPassthrough &&
                    decoderPriority != DecoderPriority.FFMPEG_AUDIO_ONLY &&
                    mime in PASSTHROUGH_CAPABLE_MIMES
                _diagnostics.update {
                    it.copy(
                        audioCodec = formatAudioMime(format),
                        audioChannels = formatChannelCount(format.channelCount),
                        isDolbyAtmos = isAtmos,
                        outputMode = if (passthroughActive) "HDMI 源码直通 / 自适应" else "多声道 PCM 解码"
                    )
                }
            }

            override fun onDroppedVideoFrames(
                eventTime: AnalyticsListener.EventTime,
                droppedFrames: Int,
                elapsedMs: Long
            ) {
                _diagnostics.update {
                    it.copy(droppedVideoFrames = it.droppedVideoFrames + droppedFrames)
                }
            }

            override fun onVideoDisabled(
                eventTime: AnalyticsListener.EventTime,
                decoderCounters: DecoderCounters
            ) = Unit
        })
    }

    private fun refreshTrackLists(tracks: Tracks) {
        val audioList = mutableListOf<TrackOption>()
        val subList = mutableListOf<TrackOption>()

        tracks.groups.forEachIndexed { groupIdx, group ->
            when (group.type) {
                C.TRACK_TYPE_AUDIO -> {
                    for (trackIdx in 0 until group.length) {
                        val fmt = group.getTrackFormat(trackIdx)
                        val lang = formatLanguage(fmt.language)
                        val codec = formatAudioMime(fmt)
                        val channels = formatChannelCount(fmt.channelCount)
                        val title = fmt.label?.takeIf { it.isNotBlank() } ?: lang
                        audioList += TrackOption(
                            id = "audio_${groupIdx}_$trackIdx",
                            groupIndex = groupIdx,
                            trackIndex = trackIdx,
                            label = "$title · $codec",
                            detail = "$channels${fmt.bitrate.takeIf { it > 0 }?.let { " · ${it / 1000} kbps" }.orEmpty()}",
                            isSelected = group.isTrackSelected(trackIdx)
                        )
                    }
                }

                C.TRACK_TYPE_TEXT -> {
                    for (trackIdx in 0 until group.length) {
                        val fmt = group.getTrackFormat(trackIdx)
                        val lang = formatLanguage(fmt.language)
                        val title = fmt.label?.takeIf { it.isNotBlank() } ?: lang
                        val subFormat = fmt.sampleMimeType?.substringAfterLast('/')?.uppercase(Locale.ROOT) ?: "SUB"
                        subList += TrackOption(
                            id = "text_${groupIdx}_$trackIdx",
                            groupIndex = groupIdx,
                            trackIndex = trackIdx,
                            label = title,
                            detail = "$lang · 内封 $subFormat",
                            isSelected = group.isTrackSelected(trackIdx)
                        )
                    }
                }
            }
        }

        _audioTracks.value = audioList
        _embeddedSubtitleTracks.value = subList
    }

    companion object {
        private val PASSTHROUGH_CAPABLE_MIMES = setOf(
            MimeTypes.AUDIO_AC3,
            MimeTypes.AUDIO_E_AC3,
            MimeTypes.AUDIO_E_AC3_JOC,
            MimeTypes.AUDIO_TRUEHD,
            MimeTypes.AUDIO_DTS,
            MimeTypes.AUDIO_DTS_HD,
            MimeTypes.AUDIO_DTS_EXPRESS
        )

        fun formatVideoMime(format: Format): String {
            return when (format.sampleMimeType) {
                MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision (${format.codecs ?: "DVHE"})"
                MimeTypes.VIDEO_H265 -> "HEVC / H.265"
                MimeTypes.VIDEO_AV1 -> "AV1"
                MimeTypes.VIDEO_H264 -> "AVC / H.264"
                MimeTypes.VIDEO_VP9 -> "VP9"
                MimeTypes.VIDEO_MPEG2 -> "MPEG-2"
                else -> format.sampleMimeType?.substringAfterLast('/')?.uppercase(Locale.ROOT) ?: "未知视频编码"
            }
        }

        fun formatAudioMime(format: Format): String {
            return when (format.sampleMimeType) {
                MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Atmos (DD+)"
                MimeTypes.AUDIO_TRUEHD -> "Dolby TrueHD / Atmos"
                MimeTypes.AUDIO_E_AC3 -> "Dolby Digital Plus (E-AC-3)"
                MimeTypes.AUDIO_AC3 -> "Dolby Digital (AC-3)"
                MimeTypes.AUDIO_DTS_HD -> "DTS-HD Master Audio"
                MimeTypes.AUDIO_DTS -> "DTS Surround"
                MimeTypes.AUDIO_FLAC -> "FLAC 无损"
                MimeTypes.AUDIO_ALAC -> "ALAC 无损"
                MimeTypes.AUDIO_AAC -> "AAC"
                MimeTypes.AUDIO_OPUS -> "Opus"
                MimeTypes.AUDIO_VORBIS -> "Vorbis"
                else -> format.sampleMimeType?.substringAfterLast('/')?.uppercase(Locale.ROOT) ?: "PCM / Audio"
            }
        }

        fun formatChannelCount(channels: Int): String {
            return when (channels) {
                8 -> "7.1 声道"
                6 -> "5.1 声道"
                2 -> "2.0 立体声"
                1 -> "1.0 单声道"
                in 3..16 -> "${channels}ch"
                else -> "自适应声道"
            }
        }

        fun formatLanguage(langCode: String?): String {
            if (langCode.isNullOrBlank() || langCode == C.LANGUAGE_UNDETERMINED) return "默认语言"
            return Locale.forLanguageTag(langCode).getDisplayLanguage(Locale.SIMPLIFIED_CHINESE)
                .takeIf { it.isNotBlank() } ?: langCode
        }
    }
}
