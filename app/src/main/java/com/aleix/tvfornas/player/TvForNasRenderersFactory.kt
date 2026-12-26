package com.aleix.tvfornas.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import com.aleix.tvfornas.data.settings.DecoderPriority
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory

/**
 * Custom Android TV RenderersFactory combining:
 * 1. Hardware MediaCodec for 4K HDR10 / HLG / Dolby Vision hardware display pipeline activation.
 * 2. Dolby Vision Profile 7/8 -> HEVC Main10 HDR10 automatic hardware base-layer fallback
 *    when the TV lacks a specific Dolby Vision profile hardware decoder.
 * 3. HDMI ARC/eARC Bitstream Audio Passthrough (Dolby Atmos E-AC-3 JOC, TrueHD, DTS-HD)
 *    with instant FFmpeg multi-channel PCM software decode fallback so surround tracks never go silent.
 */
@OptIn(UnstableApi::class)
class TvForNasRenderersFactory(
    context: Context,
    private val decoderPriority: DecoderPriority,
    private val enableAudioPassthrough: Boolean,
    enableDolbyVisionFallback: Boolean
) : NextRenderersFactory(context.applicationContext) {

    init {
        setEnableDecoderFallback(true)
        setExtensionRendererMode(
            when (decoderPriority) {
                DecoderPriority.HARDWARE_FIRST -> EXTENSION_RENDERER_MODE_ON
                DecoderPriority.FFMPEG_FIRST -> EXTENSION_RENDERER_MODE_PREFER
                DecoderPriority.FFMPEG_AUDIO_ONLY -> EXTENSION_RENDERER_MODE_ON
            }
        )
        setMediaCodecSelector(createDolbyAwareCodecSelector(enableDolbyVisionFallback))
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink {
        val usePassthrough = enableAudioPassthrough && decoderPriority != DecoderPriority.FFMPEG_AUDIO_ONLY
        return if (usePassthrough) {
            DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .build()
        } else {
            // Lock capabilities to PCM so FFmpeg decodes AC-3 / E-AC-3 / TrueHD / DTS / DTS-HD to PCM
            DefaultAudioSink.Builder()
                .setAudioCapabilities(AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .build()
        }
    }

    private fun createDolbyAwareCodecSelector(enableDvFallback: Boolean): MediaCodecSelector {
        return MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
            val primaryDecoders = MediaCodecSelector.DEFAULT.getDecoderInfos(
                mimeType,
                requiresSecureDecoder,
                requiresTunnelingDecoder
            )
            if (enableDvFallback && mimeType.equals(MimeTypes.VIDEO_DOLBY_VISION, ignoreCase = true)) {
                val hevcFallbackDecoders = MediaCodecSelector.DEFAULT.getDecoderInfos(
                    MimeTypes.VIDEO_H265,
                    requiresSecureDecoder,
                    requiresTunnelingDecoder
                )
                mergeDecoders(primaryDecoders, hevcFallbackDecoders)
            } else {
                primaryDecoders
            }
        }
    }

    private fun mergeDecoders(
        primary: List<MediaCodecInfo>,
        fallback: List<MediaCodecInfo>
    ): List<MediaCodecInfo> {
        if (fallback.isEmpty()) return primary
        val seen = HashSet<String>(primary.size + fallback.size)
        val combined = ArrayList<MediaCodecInfo>(primary.size + fallback.size)
        for (info in primary) {
            if (seen.add(info.name)) combined.add(info)
        }
        for (info in fallback) {
            if (seen.add(info.name)) combined.add(info)
        }
        return combined
    }
}
