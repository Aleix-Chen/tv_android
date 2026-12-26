package com.aleix.tvfornas.data.subtitle

import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

data class ExtractedSubtitlePayload(
    val utf8Content: String,
    val extension: String,
    val entryFileName: String
)

/**
 * Normalizes downloaded or NAS sidecar subtitle payloads (raw, GZIP, or multi-file ZIP archives)
 * across UTF-8, UTF-16LE/BE, GB18030/GBK, and Big5 into clean UTF-8 text so Chinese subtitles
 * never display mojibake on Android TV.
 */
object SubtitleCharsetConverter {

    private val SUBTITLE_EXTS = listOf("ass", "ssa", "srt", "vtt")

    fun extractAndConvertToUtf8(
        rawBytes: ByteArray,
        fileNameHint: String,
        targetSeason: Int? = null,
        targetEpisode: Int? = null
    ): ExtractedSubtitlePayload {
        if (rawBytes.isEmpty()) {
            return ExtractedSubtitlePayload("", guessExt(fileNameHint), fileNameHint)
        }

        // 1. Check ZIP magic bytes (PK\x03\x04)
        if (rawBytes.size >= 4 &&
            rawBytes[0] == 0x50.toByte() &&
            rawBytes[1] == 0x4B.toByte() &&
            rawBytes[2] == 0x03.toByte() &&
            rawBytes[3] == 0x04.toByte()
        ) {
            extractFromZip(rawBytes, targetSeason, targetEpisode)?.let { return it }
        }

        // 2. Check GZIP magic bytes (\x1F\x8B)
        val unpackedBytes = if (rawBytes.size >= 2 &&
            rawBytes[0] == 0x1F.toByte() &&
            rawBytes[1] == 0x8B.toByte()
        ) {
            runCatching {
                GZIPInputStream(ByteArrayInputStream(rawBytes)).use { it.readBytes() }
            }.getOrDefault(rawBytes)
        } else {
            rawBytes
        }

        return ExtractedSubtitlePayload(
            utf8Content = decodeBytesToUtf8(unpackedBytes),
            extension = guessExt(fileNameHint),
            entryFileName = fileNameHint
        )
    }

    fun decodeBytesToUtf8(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""

        // BOM detection first
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }

        // Strict UTF-8 check
        val strictUtf8 = runCatching {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        }.getOrNull()
        if (strictUtf8 != null) {
            return strictUtf8
        }

        // Fallback between GB18030 (covers GBK / GB2312) and Big5
        val gb18030 = decodeSafe(bytes, "GB18030")
        val big5 = decodeSafe(bytes, "Big5")

        return if (scoreChineseReadability(big5) > scoreChineseReadability(gb18030) + 15) {
            big5
        } else {
            gb18030
        }
    }

    private fun extractFromZip(
        zipBytes: ByteArray,
        targetSeason: Int?,
        targetEpisode: Int?
    ): ExtractedSubtitlePayload? {
        // Try UTF-8 ZIP entry names first, then GB18030 for older Chinese subtitle archives
        val candidates = readZipCandidates(zipBytes, Charsets.UTF_8)
            .ifEmpty { readZipCandidates(zipBytes, Charset.forName("GB18030")) }

        if (candidates.isEmpty()) return null

        val best = candidates.maxByOrNull { (entryName, _) ->
            scoreSubtitleEntry(entryName, targetSeason, targetEpisode)
        } ?: candidates.first()

        return ExtractedSubtitlePayload(
            utf8Content = decodeBytesToUtf8(best.second),
            extension = guessExt(best.first),
            entryFileName = best.first.substringAfterLast('/')
        )
    }

    private fun readZipCandidates(zipBytes: ByteArray, entryCharset: Charset): List<Pair<String, ByteArray>> {
        return runCatching {
            val found = mutableListOf<Pair<String, ByteArray>>()
            ZipInputStream(ByteArrayInputStream(zipBytes), entryCharset).use { zis ->
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val name = entry.name
                        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                        if (!name.contains("__MACOSX") && ext in SUBTITLE_EXTS) {
                            found += name to zis.readBytes()
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            found
        }.getOrDefault(emptyList())
    }

    private fun scoreSubtitleEntry(name: String, season: Int?, episode: Int?): Int {
        val lower = name.lowercase(Locale.ROOT)
        var score = 0
        when {
            lower.endsWith(".ass") || lower.endsWith(".ssa") -> score += 30
            lower.endsWith(".srt") -> score += 25
            lower.endsWith(".vtt") -> score += 15
        }
        if (lower.contains("chs") || lower.contains("简体") || lower.contains("简英") || lower.contains("双语") || lower.contains("zh-cn")) {
            score += 40
        } else if (lower.contains("cht") || lower.contains("繁体") || lower.contains("zh-tw")) {
            score += 20
        }
        if (episode != null) {
            val ep2 = "%02d".format(episode)
            val s2e2 = if (season != null) "s%02de%02d".format(season, episode) else "e$ep2"
            if (lower.contains(s2e2)) score += 100
            else if (Regex("""(?:ep?|第)\s*0?$episode(?:\D|$)""").containsMatchIn(lower)) score += 80
        }
        return score
    }

    private fun decodeSafe(bytes: ByteArray, charsetName: String): String {
        return runCatching {
            String(bytes, Charset.forName(charsetName))
        }.getOrElse {
            String(bytes, Charsets.UTF_8)
        }
    }

    private fun scoreChineseReadability(text: String): Int {
        var score = 0
        for (ch in text) {
            when {
                ch == '\uFFFD' -> score -= 20
                ch.code in 0x4E00..0x9FFF -> score += 2
            }
        }
        return score
    }

    private fun guessExt(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return if (ext in SUBTITLE_EXTS) ext else "srt"
    }
}
