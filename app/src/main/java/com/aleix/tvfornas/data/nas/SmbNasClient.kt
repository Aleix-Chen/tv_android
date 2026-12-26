package com.aleix.tvfornas.data.nas

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.msfscc.fileinformation.FileStandardInformation
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.protocol.commons.EnumWithValue
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.EnumSet
import java.util.Locale
import java.util.concurrent.TimeUnit

class SmbNasClient {

    private val smbConfig: SmbConfig = SmbConfig.builder()
        .withMultiProtocolNegotiate(true)
        .withTimeout(15, TimeUnit.SECONDS)
        .withSoTimeout(30, TimeUnit.SECONDS)
        .withBufferSize(1024 * 1024) // 1 MB buffer for smooth 4K UHD Blu-ray Remux throughput
        .build()

    fun createSmbClient(): SMBClient = SMBClient(smbConfig)

    fun buildAuthContext(config: NasServerConfig): AuthenticationContext {
        return if (config.isGuest || config.username.isBlank()) {
            AuthenticationContext.guest()
        } else {
            AuthenticationContext(
                config.username,
                config.password.toCharArray(),
                config.domain.ifBlank { null }
            )
        }
    }

    private inline fun <T> withDiskShare(
        config: NasServerConfig,
        block: (DiskShare) -> T
    ): T {
        createSmbClient().use { client ->
            client.connect(config.host.trim(), config.port).use { connection ->
                val session: Session = connection.authenticate(buildAuthContext(config))
                session.use { activeSession ->
                    val share = activeSession.connectShare(config.shareName.trim('/'))
                    if (share !is DiskShare) {
                        throw IllegalStateException("共享 '${config.shareName}' 不是磁盘文件共享 (DiskShare)")
                    }
                    share.use { diskShare ->
                        return block(diskShare)
                    }
                }
            }
        }
    }

    suspend fun testConnection(config: NasServerConfig): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            withDiskShare(config) { share ->
                val rootPath = normalizeSmbPath(config.basePath)
                val items = share.list(rootPath)
                    .filterNot { MediaFileExtensions.isHiddenOrSystemEntry(it.fileName) }
                val folderCount = items.count { isDirectoryAttr(it.fileAttributes) }
                val videoCount = items.count {
                    !isDirectoryAttr(it.fileAttributes) &&
                        it.fileName.substringAfterLast('.', "").lowercase(Locale.ROOT) in MediaFileExtensions.VIDEO_EXTENSIONS
                }
                "连接成功 (${config.host}/${config.shareName})：当前目录包含 $folderCount 个文件夹、$videoCount 个视频文件"
            }
        }
    }

    suspend fun listDirectory(
        config: NasServerConfig,
        relativePath: String = config.basePath
    ): Result<List<NasFileEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            withDiskShare(config) { share ->
                val smbDir = normalizeSmbPath(relativePath)
                val cleanPrefix = relativePath.trim('/', '\\').replace('\\', '/')

                share.list(smbDir)
                    .filterNot { MediaFileExtensions.isHiddenOrSystemEntry(it.fileName) }
                    .mapNotNull { info ->
                        val isDir = isDirectoryAttr(info.fileAttributes)
                        val childRelPath = if (cleanPrefix.isEmpty()) {
                            info.fileName
                        } else {
                            "$cleanPrefix/${info.fileName}"
                        }
                        val entry = NasFileEntry(
                            name = info.fileName,
                            relativePath = childRelPath,
                            uri = SmbUriCodec.buildUri(config.id, config.shareName, childRelPath),
                            isDirectory = isDir,
                            sizeBytes = info.endOfFile,
                            lastModifiedMs = info.changeTime?.toEpochMillis() ?: 0L,
                            serverId = config.id
                        )
                        if (isDir || entry.isVideo || entry.isSubtitle) entry else null
                    }
                    .sortedWith(
                        compareByDescending<NasFileEntry> { it.isDirectory }
                            .thenBy { it.name.lowercase(Locale.ROOT) }
                    )
            }
        }
    }

    suspend fun scanMediaFiles(
        config: NasServerConfig,
        startPath: String = config.basePath,
        maxDepth: Int = 5
    ): Result<List<NasFileEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            withDiskShare(config) { share ->
                val collected = mutableListOf<NasFileEntry>()
                fun walk(currentRelPath: String, depth: Int) {
                    if (depth > maxDepth) return
                    val smbDir = normalizeSmbPath(currentRelPath)
                    val cleanPrefix = currentRelPath.trim('/', '\\').replace('\\', '/')
                    val children = if (depth == 0) share.list(smbDir) else runCatching { share.list(smbDir) }.getOrDefault(emptyList())

                    for (info in children) {
                        if (MediaFileExtensions.isHiddenOrSystemEntry(info.fileName)) continue
                        val isDir = isDirectoryAttr(info.fileAttributes)
                        val childRelPath = if (cleanPrefix.isEmpty()) {
                            info.fileName
                        } else {
                            "$cleanPrefix/${info.fileName}"
                        }
                        if (isDir) {
                            walk(childRelPath, depth + 1)
                        } else {
                            val entry = NasFileEntry(
                                name = info.fileName,
                                relativePath = childRelPath,
                                uri = SmbUriCodec.buildUri(config.id, config.shareName, childRelPath),
                                isDirectory = false,
                                sizeBytes = info.endOfFile,
                                lastModifiedMs = info.changeTime?.toEpochMillis() ?: 0L,
                                serverId = config.id
                            )
                            if (entry.isVideo) {
                                collected += entry
                            }
                        }
                    }
                }
                walk(startPath, 0)
                collected
            }
        }
    }

    suspend fun findSidecarSubtitles(
        config: NasServerConfig,
        videoRelativePath: String
    ): List<NasFileEntry> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = videoRelativePath.trim('/', '\\').replace('\\', '/')
            val parentDir = clean.substringBeforeLast('/', "")
            val videoFileName = clean.substringAfterLast('/')
            val videoBaseName = videoFileName.substringBeforeLast('.', videoFileName).lowercase(Locale.ROOT)

            withDiskShare(config) { share ->
                share.list(normalizeSmbPath(parentDir))
                    .filterNot { MediaFileExtensions.isHiddenOrSystemEntry(it.fileName) }
                    .mapNotNull { info ->
                        if (isDirectoryAttr(info.fileAttributes)) return@mapNotNull null
                        val childRelPath = if (parentDir.isEmpty()) info.fileName else "$parentDir/${info.fileName}"
                        val entry = NasFileEntry(
                            name = info.fileName,
                            relativePath = childRelPath,
                            uri = SmbUriCodec.buildUri(config.id, config.shareName, childRelPath),
                            isDirectory = false,
                            sizeBytes = info.endOfFile,
                            lastModifiedMs = info.changeTime?.toEpochMillis() ?: 0L,
                            serverId = config.id
                        )
                        if (entry.isSubtitle && info.fileName.lowercase(Locale.ROOT).startsWith(videoBaseName)) {
                            entry
                        } else {
                            null
                        }
                    }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun readFileBytes(
        config: NasServerConfig,
        relativePath: String,
        maxBytes: Int = 10 * 1024 * 1024
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            withDiskShare(config) { share ->
                val smbPath = normalizeSmbPath(relativePath)
                share.openFile(
                    smbPath,
                    EnumSet.of(AccessMask.GENERIC_READ),
                    null,
                    SMB2ShareAccess.ALL,
                    SMB2CreateDisposition.FILE_OPEN,
                    null
                ).use { smbFile ->
                    val fileSize = smbFile.fileInformation
                        .standardInformation
                        .endOfFile
                        .coerceAtMost(maxBytes.toLong())
                        .toInt()
                    val output = ByteArray(fileSize)
                    var offset = 0
                    while (offset < fileSize) {
                        val read = smbFile.read(output, offset.toLong(), offset, fileSize - offset)
                        if (read <= 0) break
                        offset += read
                    }
                    if (offset == fileSize) output else output.copyOf(offset)
                }
            }
        }
    }

    /**
     * Computes the official 64-bit OpenSubtitles hash directly over SMB2/3 by reading only
     * the first 64 KiB and last 64 KiB of the file (instantaneous even on 80 GB 4K Remux MKVs).
     */
    suspend fun computeOpenSubtitlesHash(
        config: NasServerConfig,
        relativePath: String
    ): Result<Pair<String, Long>> = withContext(Dispatchers.IO) {
        runCatching {
            withDiskShare(config) { share ->
                val smbPath = normalizeSmbPath(relativePath)
                share.openFile(
                    smbPath,
                    EnumSet.of(AccessMask.GENERIC_READ),
                    null,
                    SMB2ShareAccess.ALL,
                    SMB2CreateDisposition.FILE_OPEN,
                    null
                ).use { smbFile ->
                    val stdInfo: FileStandardInformation = smbFile.fileInformation.standardInformation
                    val fileSize = stdInfo.endOfFile
                    val chunkSize = 64 * 1024
                    require(fileSize >= chunkSize * 2) {
                        "视频文件小于 128 KB，无法计算 OpenSubtitles 特征哈希"
                    }

                    val head = readExactChunk(smbFile, 0L, chunkSize)
                    val tail = readExactChunk(smbFile, fileSize - chunkSize, chunkSize)
                    val hashHex = OpenSubtitlesHasher.computeHashFromChunks(fileSize, head, tail)
                    hashHex to fileSize
                }
            }
        }
    }

    private fun readExactChunk(
        smbFile: com.hierynomus.smbj.share.File,
        fileOffset: Long,
        size: Int
    ): ByteArray {
        val buf = ByteArray(size)
        var total = 0
        while (total < size) {
            val read = smbFile.read(buf, fileOffset + total, total, size - total)
            if (read <= 0) break
            total += read
        }
        return buf
    }

    companion object {
        fun normalizeSmbPath(path: String): String {
            return path.trim().trim('/', '\\').replace('/', '\\')
        }

        private fun isDirectoryAttr(fileAttributes: Long): Boolean {
            return EnumWithValue.EnumUtils.isSet(fileAttributes, FileAttributes.FILE_ATTRIBUTE_DIRECTORY)
        }
    }
}

object OpenSubtitlesHasher {
    private const val CHUNK_SIZE = 64 * 1024

    fun computeHashFromChunks(fileSize: Long, head64k: ByteArray, tail64k: ByteArray): String {
        require(head64k.size == CHUNK_SIZE && tail64k.size == CHUNK_SIZE) {
            "OpenSubtitles hash requires exact 64 KiB head and tail chunks"
        }
        var hash = fileSize
        hash += sumLittleEndianLongs(head64k)
        hash += sumLittleEndianLongs(tail64k)
        return java.lang.Long.toUnsignedString(hash, 16).padStart(16, '0').lowercase(Locale.ROOT)
    }

    private fun sumLittleEndianLongs(bytes: ByteArray): Long {
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var sum = 0L
        val count = bytes.size / java.lang.Long.BYTES
        for (i in 0 until count) {
            sum += buffer.long
        }
        return sum
    }
}
