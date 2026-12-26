package com.aleix.tvfornas.player

import android.content.Context
import android.hardware.display.DisplayManager
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.MediaCodecList
import android.os.Build
import android.view.Display
import androidx.media3.common.MimeTypes
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegLibrary

data class DeviceMediaCapabilities(
    val supportsDolbyVisionDisplay: Boolean,
    val supportsHdr10Display: Boolean,
    val supportsHdr10PlusDisplay: Boolean,
    val supportsHlgDisplay: Boolean,
    val hardwareDolbyVisionDecoders: List<String>,
    val hardwareHevcDecoders: List<String>,
    val hardwareAv1Decoders: List<String>,
    val supportsDolbyAtmosPassthrough: Boolean,
    val supportsDolbyDigitalPlusPassthrough: Boolean,
    val supportsTrueHdPassthrough: Boolean,
    val supportsDtsPassthrough: Boolean,
    val supportsDtsHdPassthrough: Boolean,
    val ffmpegAvailable: Boolean,
    val ffmpegVersion: String
) {
    val hdrSummary: String
        get() = buildList {
            if (supportsDolbyVisionDisplay || hardwareDolbyVisionDecoders.isNotEmpty()) add("Dolby Vision")
            if (supportsHdr10PlusDisplay) add("HDR10+")
            if (supportsHdr10Display) add("HDR10")
            if (supportsHlgDisplay) add("HLG")
        }.ifEmpty { listOf("SDR (标准动态范围)") }.joinToString(" · ")

    val audioPassthroughSummary: String
        get() = buildList {
            if (supportsDolbyAtmosPassthrough) add("Dolby Atmos (E-AC-3 JOC)")
            if (supportsTrueHdPassthrough) add("Dolby TrueHD")
            if (supportsDolbyDigitalPlusPassthrough && !supportsDolbyAtmosPassthrough) add("Dolby Digital+")
            if (supportsDtsHdPassthrough) add("DTS-HD / DTS:X")
            else if (supportsDtsPassthrough) add("DTS")
        }.ifEmpty { listOf("PCM 多声道输出 (由内置 FFmpeg 软解环绕声)") }.joinToString(" · ")
}

object DolbyCapabilityDetector {

    @Suppress("DEPRECATION")
    fun inspect(context: Context): DeviceMediaCapabilities {
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val defaultDisplay = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        val hdrTypes: IntArray = defaultDisplay?.hdrCapabilities?.supportedHdrTypes ?: IntArray(0)

        val supportsDvDisplay = Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION in hdrTypes
        val supportsHdr10 = Display.HdrCapabilities.HDR_TYPE_HDR10 in hdrTypes
        val supportsHlg = Display.HdrCapabilities.HDR_TYPE_HLG in hdrTypes
        val supportsHdr10Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS in hdrTypes

        val dvDecoders = mutableListOf<String>()
        val hevcDecoders = mutableListOf<String>()
        val av1Decoders = mutableListOf<String>()

        runCatching {
            val codecInfos = MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
            for (info in codecInfos) {
                if (info.isEncoder) continue
                val nameLower = info.name.lowercase()
                val isSoftware = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    info.isSoftwareOnly
                } else {
                    nameLower.startsWith("omx.google.") ||
                        nameLower.startsWith("c2.android.") ||
                        nameLower.contains("sw")
                }
                if (isSoftware) continue

                for (type in info.supportedTypes) {
                    when {
                        type.equals(MimeTypes.VIDEO_DOLBY_VISION, ignoreCase = true) -> dvDecoders += info.name
                        type.equals(MimeTypes.VIDEO_H265, ignoreCase = true) -> hevcDecoders += info.name
                        type.equals(MimeTypes.VIDEO_AV1, ignoreCase = true) -> av1Decoders += info.name
                    }
                }
            }
        }

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val supportedEncodings = mutableSetOf<Int>()
        runCatching {
            val outputs = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
            for (device in outputs) {
                if (
                    device.type == AudioDeviceInfo.TYPE_HDMI ||
                    device.type == AudioDeviceInfo.TYPE_HDMI_ARC ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && device.type == AudioDeviceInfo.TYPE_HDMI_EARC) ||
                    device.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER ||
                    device.type == AudioDeviceInfo.TYPE_AUX_LINE
                ) {
                    supportedEncodings.addAll(device.encodings.toList())
                }
            }
        }

        val supportsEac3Joc = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            AudioFormat.ENCODING_E_AC3_JOC in supportedEncodings
        val supportsEac3 = AudioFormat.ENCODING_E_AC3 in supportedEncodings ||
            AudioFormat.ENCODING_AC3 in supportedEncodings
        val supportsTrueHd = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1 &&
            AudioFormat.ENCODING_DOLBY_TRUEHD in supportedEncodings
        val supportsDts = AudioFormat.ENCODING_DTS in supportedEncodings
        val supportsDtsHd = AudioFormat.ENCODING_DTS_HD in supportedEncodings

        val ffmpegReady = runCatching { FfmpegLibrary.isAvailable() }.getOrDefault(false)
        val ffmpegVer = runCatching { FfmpegLibrary.getVersion() ?: "未知" }.getOrDefault("未加载")

        return DeviceMediaCapabilities(
            supportsDolbyVisionDisplay = supportsDvDisplay,
            supportsHdr10Display = supportsHdr10,
            supportsHdr10PlusDisplay = supportsHdr10Plus,
            supportsHlgDisplay = supportsHlg,
            hardwareDolbyVisionDecoders = dvDecoders.distinct(),
            hardwareHevcDecoders = hevcDecoders.distinct(),
            hardwareAv1Decoders = av1Decoders.distinct(),
            supportsDolbyAtmosPassthrough = supportsEac3Joc,
            supportsDolbyDigitalPlusPassthrough = supportsEac3,
            supportsTrueHdPassthrough = supportsTrueHd,
            supportsDtsPassthrough = supportsDts,
            supportsDtsHdPassthrough = supportsDtsHd,
            ffmpegAvailable = ffmpegReady,
            ffmpegVersion = ffmpegVer
        )
    }
}
