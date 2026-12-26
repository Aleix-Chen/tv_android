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
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File
import okhttp3.OkHttpClient
import java.io.EOFException
import java.io.IOException
import java.util.EnumSet
import kotlin.math.min

/**
 * Random-access SMB2/SMB3 Media3 DataSource supporting instant byte-range seeking
 * for large 4K UHD Blu-ray Remux MKV/MP4/TS streams over local area network.
 */
@OptIn(UnstableApi::class)
class SmbMedia3DataSource(
    private val smbNasClient: SmbNasClient,
    private val serverResolver: (Long) -> NasServerConfig?
) : BaseDataSource(/* isNetwork = */ true) {

    private var currentUri: Uri? = null
    private var smbClient: SMBClient? = null
    private var connection: Connection? = null
    private var session: Session? = null
    private var diskShare: DiskShare? = null
    private var smbFile: File? = null

    private var readPosition: Long = 0L
    private var bytesRemaining: Long = 0L
    private var opened: Boolean = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val uri = dataSpec.uri
        currentUri = uri

        val parsed = SmbUriCodec.parse(uri.toString())
            ?: throw IOException("无效的 SMB 播放地址: $uri")

        val serverConfig = serverResolver(parsed.serverId)
            ?: throw IOException("找不到编号为 ${parsed.serverId} 的 NAS 服务器配置")

        try {
            val client = smbNasClient.createSmbClient().also { smbClient = it }
            val conn = client.connect(serverConfig.host.trim(), serverConfig.port).also { connection = it }
            val sess = conn.authenticate(smbNasClient.buildAuthContext(serverConfig)).also { session = it }
            val shareName = parsed.shareName.ifBlank { serverConfig.shareName }
            val share = sess.connectShare(shareName.trim('/')) as? DiskShare
                ?: throw IOException("SMB 共享 '$shareName' 不是有效的磁盘目录")
            diskShare = share

            val smbPath = SmbNasClient.normalizeSmbPath(parsed.relativePath)
            val file = share.openFile(
                smbPath,
                EnumSet.of(AccessMask.GENERIC_READ),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null
            )
            smbFile = file

            val fileLength = file.fileInformation.standardInformation.endOfFile
            if (dataSpec.position > fileLength) {
                throw EOFException("请求偏移量 (${dataSpec.position}) 超出文件总大小 ($fileLength)")
            }

            readPosition = dataSpec.position
            bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                dataSpec.length
            } else {
                fileLength - dataSpec.position
            }

            opened = true
            transferStarted(dataSpec)
            return bytesRemaining
        } catch (e: Exception) {
            closeQuietly()
            throw if (e is IOException) e else IOException("打开 SMB 视频流失败: ${e.message}", e)
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

        val activeFile = smbFile ?: throw IOException("SMB 文件尚未打开")
        val bytesToRead = if (bytesRemaining == C.LENGTH_UNSET.toLong()) {
            length
        } else {
            min(bytesRemaining, length.toLong()).toInt()
        }

        val bytesRead = try {
            activeFile.read(buffer, readPosition, offset, bytesToRead)
        } catch (e: Exception) {
            throw IOException("读取 SMB 视频数据块失败 (offset=$readPosition): ${e.message}", e)
        }

        if (bytesRead <= 0) {
            return C.RESULT_END_OF_INPUT
        }

        readPosition += bytesRead
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
            bytesRemaining -= bytesRead
        }
        bytesTransferred(bytesRead)
        return bytesRead
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        currentUri = null
        try {
            closeQuietly()
        } finally {
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }

    private fun closeQuietly() {
        runCatching { smbFile?.close() }
        smbFile = null
        runCatching { diskShare?.close() }
        diskShare = null
        runCatching { session?.close() }
        session = null
        runCatching { connection?.close() }
        connection = null
        runCatching { smbClient?.close() }
        smbClient = null
    }
}

/**
 * Routes `smb://` URIs to [SmbMedia3DataSource] and `http(s)://` / `file://` / `content://`
 * URIs (including local downloaded UTF-8 subtitles and HTTP/WebDAV streams) to Media3 DefaultDataSource.
 */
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
            .setUserAgent("tv_for_nas/0.1.0 (Android TV; Media3)")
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
