package com.aleix.tvfornas.data.nas

import android.net.Uri
import java.util.Locale

data class NasServerConfig(
    val id: Long = 0L,
    val name: String,
    val host: String,
    val port: Int = 445,
    val shareName: String,
    val basePath: String = "",
    val username: String = "",
    val password: String = "",
    val domain: String = "",
    val isGuest: Boolean = false
)

data class NasFileEntry(
    val name: String,
    val relativePath: String,
    val uri: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
    val lastModifiedMs: Long = 0L,
    val serverId: Long = 0L
) {
    val extension: String
        get() = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

    val isVideo: Boolean
        get() = !isDirectory && extension in MediaFileExtensions.VIDEO_EXTENSIONS

    val isSubtitle: Boolean
        get() = !isDirectory && extension in MediaFileExtensions.SUBTITLE_EXTENSIONS
}

object MediaFileExtensions {
    val VIDEO_EXTENSIONS = setOf(
        "mkv", "mp4", "m4v", "mov", "avi", "ts", "m2ts", "mts",
        "webm", "wmv", "flv", "mpg", "mpeg", "vob", "rmvb", "rm", "3gp", "ogv"
    )

    val SUBTITLE_EXTENSIONS = setOf(
        "srt", "ass", "ssa", "vtt", "sub", "sup"
    )

    val IGNORED_NAMES = setOf(
        ".", "..", ".ds_store", "@eadir", "#recycle", "\$recycle.bin",
        "thumbs.db", ".spotlight-v100", ".trashes"
    )

    fun isHiddenOrSystemEntry(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower in IGNORED_NAMES || name.startsWith("._")
    }
}

data class ParsedSmbUri(
    val serverId: Long,
    val shareName: String,
    val relativePath: String
)

object SmbUriCodec {
    private const val SCHEME = "smb"

    fun buildUri(serverId: Long, shareName: String, relativePath: String): String {
        val cleanPath = relativePath.trim('/').replace('\\', '/')
        val builder = Uri.Builder()
            .scheme(SCHEME)
            .authority(serverId.toString())
            .appendPath(shareName.trim('/'))
        if (cleanPath.isNotEmpty()) {
            cleanPath.split('/').filter { it.isNotEmpty() }.forEach { segment ->
                builder.appendPath(segment)
            }
        }
        return builder.build().toString()
    }

    fun parse(uriString: String): ParsedSmbUri? {
        val uri = Uri.parse(uriString)
        if (!SCHEME.equals(uri.scheme, ignoreCase = true)) return null
        val serverId = uri.host?.toLongOrNull() ?: return null
        val segments = uri.pathSegments ?: return null
        if (segments.isEmpty()) return null
        val shareName = segments.first()
        val relativePath = segments.drop(1).joinToString("/")
        return ParsedSmbUri(
            serverId = serverId,
            shareName = shareName,
            relativePath = relativePath
        )
    }
}
