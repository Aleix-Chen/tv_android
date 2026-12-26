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
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.EnumSet
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class SmbNasClient {

    private class PooledShareEntry(
        val connection: Connection,
        val session: Session,
        val diskShare: DiskShare
    ) {
        fun isAlive(): Boolean {
            return runCatching { connection.isConnected && diskShare.isConnected }.getOrDefault(false)
        }

        fun closeQuietly() {
            runCatching { diskShare.close() }
            runCatching { session.close() }
            runCatching { connection.close() }
        }
    }

    private val smbConfig: SmbConfig = SmbConfig.builder()
        .withMultiProtocolNegotiate(true)
        .withTimeout(15, TimeUnit.SECONDS)
        .withSoTimeout(30, TimeUnit.SECONDS)
        .withBufferSize(1024 * 1024) // 1 MB transport buffer for 4K Remux throughput
        .build()

    // Singleton SMBClient avoids repeated BouncyCastle crypto provider initialization overhead
    private val sharedSmbClient: SMBClient by lazy { SMBClient(smbConfig) }
    private val sharePool = ConcurrentHashMap<String, PooledShareEntry>()
    private val poolLocks = ConcurrentHashMap<String, Any>()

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

    private fun poolKey(config: NasServerConfig, overrideShare: String? = null): String {
        val share = (overrideShare?.takeIf { it.isNotBlank() } ?: config.shareName).trim('/')
        return "${config.host.trim()}:${config.port}/$share/${config.isGuest}/${config.domain}/${config.username}"
    }

    /**
     * Returns an authenticated, pooled [DiskShare] for instant folder browsing and sub-10ms 4K video seeking.
     */
    fun getOrConnectDiskShare(config: NasServerConfig, overrideShareName: String? = null): DiskShare {
        val key = poolKey(config, overrideShareName)
        val existing = sharePool[key]
        if (existing != null && existing.isAlive()) {
            return existing.diskShare
        }

        val lock = poolLocks.getOrPut(key) { Any() }
        synchronized(lock) {
            val doubleCheck = sharePool[key]
            if (doubleCheck != null && doubleCheck.isAlive()) {
                return doubleCheck.diskShare
            }
            doubleCheck?.closeQuietly()
            sharePool.remove(key)

            val conn = sharedSmbClient.connect(config.host.trim(), config.port)
            try {
                val sess = conn.authenticate(buildAuthContext(config))
                val targetShare = (overrideShareName?.takeIf { it.isNotBlank() } ?: config.shareName).trim('/')
                val share = sess.connectShare(targetShare)
                if (share !is DiskShare) {
                    runCatching { share.close() }
                    runCatching { sess.close() }
                    runCatching { conn.close() }
                    throw IOException("共享 '$targetShare' 不是有效的磁盘目录共享 (DiskShare)")
                }
                val entry = PooledShareEntry(conn, sess, share)
                sharePool[key] = entry
                return share
            } catch (e: Exception) {
                runCatching { conn.close() }
                throw e
            }
        }
    }

    fun evictShare(config: NasServerConfig, overrideShareName: String? = null) {
        val key = poolKey(config, overrideShareName)
        sharePool.remove(key)?.closeQuietly()
    }

    /**
     * Executes an operation against a pooled [DiskShare], automatically reconnecting once if an idle
     * LAN connection was dropped by the NAS.
     */
    private inline fun <T> withPooledDiskShare(
        config: NasServerConfig,
        block: (DiskShare) -> T
    ): T {
        return try {
            block(getOrConnectDiskShare(config))
        } catch (firstErr: Exception) {
            evictShare(config)
            block(getOrConnectDiskShare(config))
        }
    }

    suspend fun testConnection(config: NasServerConfig): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            evictShare(config)
            withPooledDiskShare(config) { share ->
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

    /**
     * Automatically enumerates all user-accessible SMB shared folders on a discovered LAN NAS host.
     * For Guest attempts, tries both [AuthenticationContext.guest] and [AuthenticationContext.anonymous].
     */
    suspend fun listServerShares(
        host: String,
        port: Int = 445,
        username: String = "",
        password: String = "",
        domain: String = "",
        isGuest: Boolean = false
    ): Result<List<DiscoveredSmbShare>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanHost = host.trim()
            val authCandidates = if (isGuest || username.isBlank()) {
                listOf(AuthenticationContext.guest(), AuthenticationContext.anonymous())
            } else {
                listOf(
                    AuthenticationContext(
                        username.trim(),
                        password.toCharArray(),
                        domain.ifBlank { null }
                    )
                )
            }

            var lastError: Throwable? = null
            for (auth in authCandidates) {
                val conn = sharedSmbClient.connect(cleanHost, port)
                try {
                    val sess = conn.authenticate(auth)
                    try {
                        val shares = SmbShareEnumerator.enumerateDiskShares(sess, cleanHost)
                        if (shares.isNotEmpty() || authCandidates.size == 1) {
                            return@runCatching shares
                        }
                    } finally {
                        runCatching { sess.close() }
                    }
                } catch (err: Throwable) {
                    lastError = err
                } finally {
                    runCatching { conn.close() }
                }
            }
            throw (lastError ?: IOException("未能自动列出共享文件夹，请输入 NAS 用户名与密码"))
        }
    }

    suspend fun listDirectory(
        config: NasServerConfig,
        relativePath: String = config.basePath
    ): Result<List<NasFileEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            withPooledDiskShare(config) { share ->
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
            withPooledDiskShare(config) { share ->
                val collected = mutableListOf<NasFileEntry>()
                fun walk(currentRelPath: String, depth: Int) {
                    if (depth > maxDepth) return
                    val smbDir = normalizeSmbPath(currentRelPath)
                    val cleanPrefix = currentRelPath.trim('/', '\\').replace('\\', '/')
                    val children = runCatching { share.list(smbDir) }.getOrDefault(emptyList())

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

            withPooledDiskShare(config) { share ->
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
            withPooledDiskShare(config) { share ->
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

    suspend fun computeOpenSubtitlesHash(
        config: NasServerConfig,
        relativePath: String
    ): Result<Pair<String, Long>> = withContext(Dispatchers.IO) {
        runCatching {
            withPooledDiskShare(config) { share ->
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
