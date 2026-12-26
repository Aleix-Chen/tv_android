package com.aleix.tvfornas.data.subtitle

enum class SubtitleSourceProvider(val displayName: String) {
    ASSRT("射手网 (Assrt)"),
    OPENSUBTITLES("OpenSubtitles"),
    NAS_SIDECAR("NAS 同目录外挂")
}

data class OnlineSubtitleCandidate(
    val id: String,
    val provider: SubtitleSourceProvider,
    val title: String,
    val languageLabel: String,
    val format: String,
    val downloadCount: Int = 0,
    val isHashMatched: Boolean = false,
    val downloadTokenOrUrl: String,
    val fileNameHint: String
)

data class DownloadedSubtitle(
    val localFilePath: String,
    val displayTitle: String,
    val extension: String,
    val utf8Content: String
)

data class SubtitleSearchReport(
    val results: List<OnlineSubtitleCandidate>,
    val warnings: List<String> = emptyList()
)
