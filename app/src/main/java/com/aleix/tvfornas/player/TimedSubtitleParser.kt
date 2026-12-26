package com.aleix.tvfornas.player

data class TimedSubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

/**
 * Lightweight SRT / WebVTT / ASS / SSA parser enabling zero-rebuffer hot-loading of
 * online & NAS sidecar subtitles with real-time ±0.2s sync offset adjustment during 4K Dolby playback.
 */
object TimedSubtitleParser {

    private val SRT_TIMING_REGEX = Regex(
        """(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})"""
    )
    private val VTT_SHORT_TIMING_REGEX = Regex(
        """(\d{2}):(\d{2})\.(\d{1,3})\s*-->\s*(\d{2}):(\d{2})\.(\d{1,3})"""
    )
    private val ASS_TAG_REGEX = Regex("""\{[^}]*}""")
    private val HTML_TAG_REGEX = Regex("""</?[a-zA-Z][^>]*>""")

    fun parse(content: String, extensionHint: String = "srt"): List<TimedSubtitleCue> {
        val normalized = content
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')

        val ext = extensionHint.lowercase()
        val isAss = ext == "ass" || ext == "ssa" ||
            normalized.contains("[Script Info]", ignoreCase = true) ||
            normalized.contains("\nDialogue:", ignoreCase = true)

        return if (isAss) {
            parseAss(normalized)
        } else {
            parseSrtOrVtt(normalized)
        }.sortedBy { it.startMs }
    }

    fun findActiveText(cues: List<TimedSubtitleCue>, playbackPositionMs: Long, offsetMs: Long): String? {
        if (cues.isEmpty()) return null
        val adjustedTime = playbackPositionMs - offsetMs

        // Binary search last cue with startMs <= adjustedTime, then scan nearby overlapping bilingual cues
        var low = 0
        var high = cues.lastIndex
        var candidateIdx = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (cues[mid].startMs <= adjustedTime) {
                candidateIdx = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        if (candidateIdx < 0) return null

        val activeLines = mutableListOf<String>()
        val scanStart = (candidateIdx - 6).coerceAtLeast(0)
        for (i in scanStart..candidateIdx) {
            val cue = cues[i]
            if (adjustedTime in cue.startMs..cue.endMs && cue.text.isNotBlank()) {
                activeLines += cue.text
            }
        }
        return activeLines.distinct().joinToString("\n").takeIf { it.isNotBlank() }
    }

    private fun parseSrtOrVtt(text: String): List<TimedSubtitleCue> {
        val cues = mutableListOf<TimedSubtitleCue>()
        val blocks = text.split(Regex("""\n\s*\n"""))
        for (block in blocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) continue
            if (lines.first().startsWith("WEBVTT", ignoreCase = true) && lines.size == 1) continue

            var timingLineIdx = -1
            var startMs = 0L
            var endMs = 0L

            for (i in lines.indices) {
                val fullMatch = SRT_TIMING_REGEX.find(lines[i])
                if (fullMatch != null) {
                    timingLineIdx = i
                    startMs = toMillis(
                        fullMatch.groupValues[1],
                        fullMatch.groupValues[2],
                        fullMatch.groupValues[3],
                        fullMatch.groupValues[4]
                    )
                    endMs = toMillis(
                        fullMatch.groupValues[5],
                        fullMatch.groupValues[6],
                        fullMatch.groupValues[7],
                        fullMatch.groupValues[8]
                    )
                    break
                }
                val shortMatch = VTT_SHORT_TIMING_REGEX.find(lines[i])
                if (shortMatch != null) {
                    timingLineIdx = i
                    startMs = toMillis("0", shortMatch.groupValues[1], shortMatch.groupValues[2], shortMatch.groupValues[3])
                    endMs = toMillis("0", shortMatch.groupValues[4], shortMatch.groupValues[5], shortMatch.groupValues[6])
                    break
                }
            }

            if (timingLineIdx >= 0 && timingLineIdx < lines.lastIndex && endMs > startMs) {
                val body = lines.subList(timingLineIdx + 1, lines.size)
                    .joinToString("\n") { cleanCueLine(it) }
                    .trim()
                if (body.isNotEmpty()) {
                    cues += TimedSubtitleCue(startMs = startMs, endMs = endMs, text = body)
                }
            }
        }
        return cues
    }

    private fun parseAss(text: String): List<TimedSubtitleCue> {
        val cues = mutableListOf<TimedSubtitleCue>()
        var startIdx = 1
        var endIdx = 2
        var textIdx = 9
        var inEvents = false

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.equals("[Events]", ignoreCase = true)) {
                inEvents = true
                continue
            }
            if (line.startsWith("[") && line.endsWith("]") && !line.equals("[Events]", ignoreCase = true)) {
                inEvents = false
                continue
            }
            if (!inEvents && !line.startsWith("Dialogue:", ignoreCase = true)) continue

            if (line.startsWith("Format:", ignoreCase = true)) {
                val cols = line.substringAfter(':').split(',').map { it.trim().lowercase() }
                cols.indexOf("start").takeIf { it >= 0 }?.let { startIdx = it }
                cols.indexOf("end").takeIf { it >= 0 }?.let { endIdx = it }
                cols.indexOf("text").takeIf { it >= 0 }?.let { textIdx = it }
            } else if (line.startsWith("Dialogue:", ignoreCase = true)) {
                val payload = line.substringAfter(':').trimStart()
                val splitLimit = (maxOf(startIdx, endIdx, textIdx) + 1)
                val parts = payload.split(',', limit = splitLimit)
                if (parts.size >= splitLimit) {
                    val startMs = parseAssTimestamp(parts[startIdx].trim())
                    val endMs = parseAssTimestamp(parts[endIdx].trim())
                    // Filter out ASS vector drawing commands (\p1 ... \p0)
                    if (parts[textIdx].contains("\\p1")) continue
                    val cleaned = cleanAssText(parts[textIdx])
                    if (startMs != null && endMs != null && endMs > startMs && cleaned.isNotEmpty()) {
                        cues += TimedSubtitleCue(startMs = startMs, endMs = endMs, text = cleaned)
                    }
                }
            }
        }
        return cues
    }

    private fun parseAssTimestamp(ts: String): Long? {
        val m = Regex("""(\d+):(\d{2}):(\d{2})[.](\d{1,3})""").matchEntire(ts) ?: return null
        val h = m.groupValues[1].toLong()
        val min = m.groupValues[2].toLong()
        val sec = m.groupValues[3].toLong()
        val fracStr = m.groupValues[4]
        val ms = when (fracStr.length) {
            1 -> fracStr.toLong() * 100L
            2 -> fracStr.toLong() * 10L
            else -> fracStr.take(3).toLong()
        }
        return ((h * 3600L) + (min * 60L) + sec) * 1000L + ms
    }

    private fun toMillis(h: String, m: String, s: String, msRaw: String): Long {
        val ms = msRaw.padEnd(3, '0').take(3).toLong()
        return ((h.toLong() * 3600L) + (m.toLong() * 60L) + s.toLong()) * 1000L + ms
    }

    private fun cleanAssText(raw: String): String {
        return raw
            .replace(ASS_TAG_REGEX, "")
            .replace("\\N", "\n")
            .replace("\\n", "\n")
            .replace("\\h", " ")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    private fun cleanCueLine(raw: String): String {
        return raw
            .replace(ASS_TAG_REGEX, "")
            .replace(HTML_TAG_REGEX, "")
            .trim()
    }
}
