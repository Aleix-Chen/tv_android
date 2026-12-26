package com.aleix.tvfornas.data.metadata

data class ParsedMediaFilename(
    val rawFileName: String,
    val cleanTitle: String,
    val year: Int? = null,
    val isTvShow: Boolean = false,
    val season: Int? = null,
    val episode: Int? = null,
    val resolutionBadge: String? = null,
    val hdrBadges: List<String> = emptyList(),
    val audioBadges: List<String> = emptyList(),
    val codecBadges: List<String> = emptyList()
) {
    val allBadges: List<String>
        get() = buildList {
            resolutionBadge?.let { add(it) }
            addAll(hdrBadges)
            addAll(audioBadges)
            addAll(codecBadges)
        }.distinct()
}

/**
 * Parses NAS / Blu-ray Remux / WEB-DL filenames into clean TMDB & subtitle search titles
 * while extracting Infuse-style 4K / Dolby Vision / HDR10+ / Dolby Atmos / TrueHD / HEVC badges.
 */
object MediaFilenameParser {

    private val SEASON_EPISODE_REGEX = Regex(
        pattern = """(?i)(?:^|[.\s_\-\[\]()])S(\d{1,2})[.\s_\-]*E(\d{1,3})(?:[.\s_\-\[\]()E\d]|$)"""
    )
    private val CHINESE_SEASON_EPISODE = Regex(
        """第\s*(\d{1,2})\s*季[.\s_\-]*第?\s*(\d{1,3})\s*[集话話]"""
    )
    private val ALT_EPISODE_REGEX = Regex(
        pattern = """(?i)(?:^|[.\s_\-\[\]])(?:EP?|第)\s*(\d{1,3})\s*(?:集|话|話)?(?:[.\s_\-\[\]]|$)"""
    )
    private val YEAR_REGEX = Regex(
        pattern = """(?:^|[.\s_\-\[(])((?:19[2-9]\d)|(?:20[0-3]\d))(?=[.\s_\-)\]]|$)"""
    )

    private val TECH_CUTOFF_REGEX = Regex(
        pattern = """(?i)(?:^|[.\s_\-\[])(2160p|4k|4320p|8k|1080p|1080i|720p|uhd|bluray|blu-ray|bdrip|brrip|remux|web-dl|webdl|webrip|hdtv|dv|dovi|dolby[\s.]?vision|hdr10\+?|hlg|x265|h\.?265|hevc|x264|h\.?264|av1|truehd|atmos|dts-?hd|dts-?x|ddp\d|eac3|ac3)(?:[.\s_\-\]]|$)"""
    )

    private val LEADING_BRACKET_GROUP_REGEX = Regex("""^\s*(?:\[[^\]]{1,24}]|【[^】]{1,24}】)\s*""")

    fun parse(fileName: String): ParsedMediaFilename {
        val withoutExt = fileName.substringAfterLast('/').substringAfterLast('\\')
            .let { name ->
                val dotIndex = name.lastIndexOf('.')
                if (dotIndex > 0) name.substring(0, dotIndex) else name
            }

        val resolutionBadge = detectResolution(withoutExt)
        val hdrBadges = detectHdrBadges(withoutExt)
        val audioBadges = detectAudioBadges(withoutExt)
        val codecBadges = detectCodecBadges(withoutExt)

        var season: Int? = null
        var episode: Int? = null
        var isTvShow = false
        var titleCutIndex = withoutExt.length

        val seMatch = SEASON_EPISODE_REGEX.find(withoutExt) ?: CHINESE_SEASON_EPISODE.find(withoutExt)
        if (seMatch != null) {
            isTvShow = true
            season = seMatch.groupValues[1].toIntOrNull()
            episode = seMatch.groupValues[2].toIntOrNull()
            titleCutIndex = minOf(titleCutIndex, seMatch.range.first)
        } else {
            val epMatch = ALT_EPISODE_REGEX.find(withoutExt)
            if (epMatch != null && epMatch.range.first > 1) {
                isTvShow = true
                season = 1
                episode = epMatch.groupValues[1].toIntOrNull()
                titleCutIndex = minOf(titleCutIndex, epMatch.range.first)
            }
        }

        // Find last plausible release year before technical tokens
        val techMatch = TECH_CUTOFF_REGEX.find(withoutExt)
        if (techMatch != null && techMatch.range.first > 0) {
            titleCutIndex = minOf(titleCutIndex, techMatch.range.first)
        }

        var year: Int? = null
        val yearSearchRegion = withoutExt.substring(0, (techMatch?.range?.first ?: withoutExt.length))
        val yearMatches = YEAR_REGEX.findAll(yearSearchRegion).toList()
        if (yearMatches.isNotEmpty()) {
            val chosenYearMatch = yearMatches.last()
            val parsedYear = chosenYearMatch.groupValues[1].toIntOrNull()
            if (parsedYear != null && chosenYearMatch.range.first > 0) {
                year = parsedYear
                titleCutIndex = minOf(titleCutIndex, chosenYearMatch.range.first)
            }
        }

        var candidate = withoutExt.substring(0, titleCutIndex.coerceAtLeast(1))
        while (LEADING_BRACKET_GROUP_REGEX.containsMatchIn(candidate)) {
            val stripped = candidate.replaceFirst(LEADING_BRACKET_GROUP_REGEX, "")
            if (stripped.isBlank()) break
            candidate = stripped
        }

        val cleanTitle = candidate
            .replace('[', ' ')
            .replace(']', ' ')
            .replace('【', ' ')
            .replace('】', ' ')
            .replace('.', ' ')
            .replace('_', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '-', '(', ')')
            .ifBlank { withoutExt }

        return ParsedMediaFilename(
            rawFileName = fileName,
            cleanTitle = cleanTitle,
            year = year,
            isTvShow = isTvShow,
            season = season,
            episode = episode,
            resolutionBadge = resolutionBadge,
            hdrBadges = hdrBadges,
            audioBadges = audioBadges,
            codecBadges = codecBadges
        )
    }

    private fun detectResolution(text: String): String? {
        return when {
            Regex("""(?i)(?:^|[.\s_\-\[])(4320p|8k)(?:[.\s_\-\]]|$)""").containsMatchIn(text) -> "8K"
            Regex("""(?i)(?:^|[.\s_\-\[])(2160p|4k|uhd)(?:[.\s_\-\]]|$)""").containsMatchIn(text) -> "4K"
            Regex("""(?i)(?:^|[.\s_\-\[])(1080p|1080i|fhd)(?:[.\s_\-\]]|$)""").containsMatchIn(text) -> "1080p"
            Regex("""(?i)(?:^|[.\s_\-\[])(720p|hd)(?:[.\s_\-\]]|$)""").containsMatchIn(text) -> "720p"
            else -> null
        }
    }

    private fun detectHdrBadges(text: String): List<String> = buildList {
        if (Regex("""(?i)(?:^|[.\s_\-\[])(dovi|dv|dolby[\s._-]?vision)(?:[.\s_\-\]]|$)""").containsMatchIn(text)) {
            add("Dolby Vision")
        }
        if (Regex("""(?i)(?:^|[.\s_\-\[])hdr10\+(?:[.\s_\-\]]|$)""").containsMatchIn(text)) {
            add("HDR10+")
        } else if (Regex("""(?i)(?:^|[.\s_\-\[])(hdr10|hdr)(?:[.\s_\-\]]|$)""").containsMatchIn(text)) {
            add("HDR10")
        }
        if (Regex("""(?i)(?:^|[.\s_\-\[])hlg(?:[.\s_\-\]]|$)""").containsMatchIn(text)) {
            add("HLG")
        }
    }

    private fun detectAudioBadges(text: String): List<String> = buildList {
        if (Regex("""(?i)(?:^|[.\s_\-\[])(atmos|dolby[\s._-]?atmos)(?:[.\s_\-\]]|$)""").containsMatchIn(text)) {
            add("Dolby Atmos")
        }
        if (Regex("""(?i)(?:^|[.\s_\-\[])truehd(?:[.\s_\-\]75]|$)""").containsMatchIn(text)) {
            add("TrueHD")
        }
        if (Regex("""(?i)(?:^|[.\s_\-\[])dts[\s._-]?x(?:[.\s_\-\]]|$)""").containsMatchIn(text)) {
            add("DTS:X")
        } else if (Regex("""(?i)(?:^|[.\s_\-\[])dts[\s._-]?hd(?:[.\s._\-]?ma)?(?:[.\s_\-\]]|$)""").containsMatchIn(text)) {
            add("DTS-HD")
        } else if (Regex("""(?i)(?:^|[.\s_\-\[])dts(?:[.\s_\-\]]|$)""").containsMatchIn(text)) {
            add("DTS")
        }
        if (Regex("""(?i)(?:^|[.\s_\-\[])(ddp|eac3|dd\+)(?:[.\s_\-\]572]|$)""").containsMatchIn(text)) {
            add("DD+")
        }
        if (Regex("""(?i)(?:^|[.\s_\-\[])flac(?:[.\s_\-\]]|$)""").containsMatchIn(text)) {
            add("FLAC")
        }
    }

    private fun detectCodecBadges(text: String): List<String> = buildList {
        if (Regex("""(?i)(?:^|[.\s_\-\[])remux(?:[.\s_\-\]]|$)""").containsMatchIn(text)) {
            add("REMUX")
        }
        when {
            Regex("""(?i)(?:^|[.\s_\-\[])(hevc|x265|h\.?265)(?:[.\s_\-\]]|$)""").containsMatchIn(text) -> add("HEVC")
            Regex("""(?i)(?:^|[.\s_\-\[])av1(?:[.\s_\-\]]|$)""").containsMatchIn(text) -> add("AV1")
            Regex("""(?i)(?:^|[.\s_\-\[])(x264|h\.?264|avc)(?:[.\s_\-\]]|$)""").containsMatchIn(text) -> add("H.264")
        }
    }
}
