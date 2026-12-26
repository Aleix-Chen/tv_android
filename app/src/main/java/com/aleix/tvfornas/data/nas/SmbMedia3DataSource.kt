package com.aleix.tvfornas.data.nas

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.share.File
import okhttp3.OkHttpClient
import java.io.EOFException
import java.io.IOException
import java.util.EnumSet
import kotlin.math.min

/**
 * High-throughput SMB2/SMB3 Media3 DataSource featuring:
 * 1. Pooled SMB2/3 DiskShare reuse (sub-10ms seeks without NTLMv2 re-authentication).
 * 2. 512 KiB in-memory read-ahead buffer so ExoPlayer's small 4B..16KB extractor reads
 *    are served from RAM via System.arraycopy instead of firing thousands of Wi-Fi RPCs.
 */
@OptIn(UnstableApi::class)
class SmbMedia3DataSource(
    private val smbNasClient: SmbNasClient,
    private val serverResolver: (Long) -> NasServerConfig?
) : BaseDataSource(/* isNetwork = */ true) {

    private var currentUri: Uri? = null
    private var smbFile: File? = null
    private var activeServerConfig: NasServerConfig? = null
    private var activeShareName: String? = null

    private var fileReadOffset: Long = 0L
    private var bytesRemaining: Long = 0L
    private var fileTotalLength: Long = 0L
    private var opened: Boolean = false

    // Reusable 512 KiB read-ahead buffer
    private val readAheadBuffer = ByteArray(READ_AHEAD_BUFFER_SIZE)
    private var bufferPos: Int = 0
    private var bufferLimit: Int = 0

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val uri = dataSpec.uri
        currentUri = uri
        bufferPos = 0
        bufferLimit = 0

        val parsed = SmbUriCodec.parse(uri.toString())
            ?: throw IOException("无效的 SMB 播放地址: $uri")

        val serverConfig = serverResolver(parsed.serverId)
            ?: throw IOException("找不到编号为 ${parsed.serverId} 的 NAS 服务器配置")

        val shareName = parsed.shareName.ifBlank { serverConfig.shareName }
        activeServerConfig = serverConfig
        activeShareName = shareName
        val smbPath = SmbNasClient.normalizeSmbPath(parsed.relativePath)

        try {
            val file = openSmbFileWithRetry(serverConfig, shareName, smbPath)
            smbFile = file

            fileTotalLength = file.fileInformation.standardInformation.endOfFile
            if (dataSpec.position > fileTotalLength) {
                throw EOFException("请求偏移量 (${dataSpec.position}) 超出文件总大小 ($fileTotalLength)")
            }

            fileReadOffset = dataSpec.position
            bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                dataSpec.length
            } else {
                fileTotalLength - dataSpec.position
            }

            opened = true
            transferStarted(dataSpec)
            return bytesRemaining
        } catch (e: Exception) {
            closeFileOnly()
            throw if (e is IOException) e else IOException("打开 SMB 视频流失败: ${e.message}", e)
        }
    }

    private fun openSmbFileWithRetry(
        config: NasServerConfig,
        shareName: String,
        smbPath: String
    ): File {
        return try {
            val share = smbNasClient.getOrConnectDiskShare(config, shareName)
            share.openFile(
                smbPath,
                EnumSet.of(AccessMask.GENERIC_READ),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null
            )
        } catch (firstErr: Exception) {
            smbNasClient.evictShare(config, shareName)
            val share = smbNasClient.getOrConnectDiskShare(config, shareName)
            share.openFile(
                smbPath,
                EnumSet.of(AccessMask.GENERIC_READ),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null
            )
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

        val maxAllowed = if (bytesRemaining == C.LENGTH_UNSET.toLong()) {
            length
        } else {
            min(bytesRemaining, length.toLong()).toInt()
        }

        // Fast path: serve directly from 512 KiB in-memory read-ahead buffer
        val bufferedAvailable = bufferLimit - bufferPos
        if (bufferedAvailable > 0) {
            val toCopy = min(bufferedAvailable, maxAllowed)
            System.arraycopy(readAheadBuffer, bufferPos, buffer, offset, toCopy)
            bufferPos += toCopy
            if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
                bytesRemaining -= toCopy
            }
            bytesTransferred(toCopy)
            return toCopy
        }

        val activeFile = smbFile ?: throw IOException("SMB 文件尚未打开")

        // Refill the 512 KiB read-ahead buffer in one bulk SMB2_READ network burst
        val remainingInFile = (fileTotalLength - fileReadOffset).coerceAtLeast(0L)
        if (remainingInFile == 0L) return C.RESULT_END_OF_INPUT

        val chunkToFetch = min(READ_AHEAD_BUFFER_SIZE.toLong(), remainingInFile).toInt()
        val fetched = try {
            activeFile.read(readAheadBuffer, fileReadOffset, 0, chunkToFetch)
        } catch (e: Exception) {
            throw IOException("读取 SMB 视频数据块失败 (offset=$fileReadOffset): ${e.message}", e)
        }

        if (fetched <= 0) {
            return C.RESULT_END_OF_INPUT
        }

        fileReadOffset += fetched
        bufferPos = 0
        bufferLimit = fetched

        val toCopy = min(fetched, maxAllowed)
        System.arraycopy(readAheadBuffer, 0, buffer, offset, toCopy)
        bufferPos = toCopy
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
            bytesRemaining -= toCopy
        }
        bytesTransferred(toCopy)
        return toCopy
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        currentUri = null
        bufferPos = 0
        bufferLimit = 0
        try {
            // Only close the SMB File handle; keep the pooled DiskShare alive for instant seeks!
            closeFileOnly()
        } finally {
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }

    private fun closeFileOnly() {
        runCatching { smbFile?.close() }
        smbFile = null
    }

    companion object {
        private const val READ_AHEAD_BUFFER_SIZE = 512 * 1024 // 512 KiB burst read-ahead
    }
}

@OptIn(UnstableApi::class)
class CompositeNasDataSourceFactory(
    context: Context,
    okHttpClient: OkHttpClient,
    private val smbNasClient: SmbNasClient,
    private val serverResolver: (Long) -> NasServerConfig?
) : DataSource.Factory {

    private val defaultFactory = DefaultDataSource.Factory(
        context.applicationContext,
        OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent("tv_for_nas/0.2.0 (Android TV; Media3)")
    )

    override fun createDataSource(): DataSource {
        return RoutingNasDataSource(
            fallback = defaultFactory.createDataSource(),
            smbFactory = { SmbMedia3DataSource(smbNasClient, serverResolver) }
        )
    }
}

@OptIn(UnstableApi::class)
private class RoutingNasDataSource(
    private val fallback: DataSource,
    private val smbFactory: () -> SmbMedia3DataSource
) : DataSource {

    private var activeSource: DataSource? = null
    private var smbSource: SmbMedia3DataSource? = null
    private val transferListeners = mutableListOf<androidx.media3.datasource.TransferListener>()

    override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
        transferListeners += transferListener
        fallback.addTransferListener(transferListener)
        smbSource?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val scheme = dataSpec.uri.scheme?.lowercase()
        val chosen = if (scheme == "smb") {
            (smbSource ?: smbFactory().also { created ->
                transferListeners.forEach { created.addTransferListener(it) }
                smbSource = created
            })
        } else {
            fallback
        }
        activeSource = chosen
        return chosen.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        return activeSource?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
    }

    override fun getUri(): Uri? = activeSource?.uri

    override fun getResponseHeaders(): Map<String, List<String>> {
        return activeSource?.responseHeaders ?: emptyMap()
    }

    override fun close() {
        try {
            activeSource?.close()
        } finally {
            activeSource = null
        }
    }
}
