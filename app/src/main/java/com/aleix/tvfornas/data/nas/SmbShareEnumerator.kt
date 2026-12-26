package com.aleix.tvfornas.data.nas

import androidx.compose.runtime.Immutable
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2CreateOptions
import com.hierynomus.mssmb2.SMB2ImpersonationLevel
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.NamedPipe
import com.hierynomus.smbj.share.PipeShare
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.EnumSet

@Immutable
data class DiscoveredSmbShare(
    val name: String,
    val remark: String = ""
)

/**
 * Lightweight zero-dependency MS-SRVS (`\pipe\srvsvc` DCE/RPC `NetrShareEnum` Level 1) share enumerator
 * built directly atop SMBJ's [PipeShare] and [NamedPipe].
 *
 * Lists all user-visible disk shared folders on Synology, fnOS, QNAP, ZSpace, UGREEN, TrueNAS,
 * macOS, OpenWrt, and Windows SMBv2/v3 servers without requiring users to type share names manually.
 */
object SmbShareEnumerator {

    // srvsvc UUID: 4b324fc8-1670-01d3-1278-5a47bf6ee188 (v3.0)
    private val SRVSVC_UUID_LE = byteArrayOf(
        0xc8.toByte(), 0x4f, 0x32, 0x4b,
        0x70, 0x16,
        0xd3.toByte(), 0x01,
        0x12, 0x78,
        0x5a, 0x47, 0xbf.toByte(), 0x6e, 0xe1.toByte(), 0x88.toByte()
    )

    // NDR 32-bit Transfer Syntax UUID: 8a885d04-1ceb-11c9-9fe8-08002b104860 (v2.0)
    private val NDR32_UUID_LE = byteArrayOf(
        0x04, 0x5d, 0x88.toByte(), 0x8a.toByte(),
        0xeb.toByte(), 0x1c,
        0xc9.toByte(), 0x11,
        0x9f.toByte(), 0xe8.toByte(),
        0x08, 0x00, 0x2b, 0x10, 0x48, 0x60
    )

    private const val PTYPE_REQUEST: Int = 0x00
    private const val PTYPE_RESPONSE: Int = 0x02
    private const val PTYPE_BIND: Int = 0x0B
    private const val PTYPE_BIND_ACK: Int = 0x0C
    private const val PFC_FIRST_FRAG: Int = 0x01
    private const val PFC_LAST_FRAG: Int = 0x02

    private const val OPNUM_NETR_SHARE_ENUM: Int = 15
    private const val STYPE_DISKTREE: Int = 0x00000000
    private const val STYPE_MASK: Int = 0x000000FF
    private const val STYPE_SPECIAL: Int = -0x80000000 // 0x80000000

    private val COMMON_FALLBACK_SHARE_NAMES = listOf(
        "video", "videos", "media", "movies", "movie", "tv", "film", "films",
        "share", "public", "nas", "data", "usb", "downloads", "download",
        "影视", "电影", "剧集", "媒体库"
    )

    fun enumerateDiskShares(session: Session, host: String): List<DiscoveredSmbShare> {
        val rpcShares = runCatching { enumerateViaSrvsvcRpc(session, host) }.getOrNull()
        if (!rpcShares.isNullOrEmpty()) {
            return rpcShares
        }

        // Fallback: if the NAS blocks IPC$ or srvsvc pipe access, probe common media share names
        val probed = probeCommonShares(session)
        if (probed.isNotEmpty()) {
            return probed
        }

        // If RPC succeeded with an empty list (no shares exported to this user), return emptyList
        if (rpcShares != null) {
            return emptyList()
        }

        throw IOException("该服务器限制了匿名共享列表枚举，请输入 NAS 用户名和密码后再读取共享目录")
    }

    private fun enumerateViaSrvsvcRpc(session: Session, host: String): List<DiscoveredSmbShare> {
        val ipcShare = session.connectShare("IPC$")
        try {
            if (ipcShare !is PipeShare) {
                throw IOException("IPC$ 不是有效的命名管道共享")
            }
            val pipe: NamedPipe = ipcShare.open(
                "srvsvc",
                SMB2ImpersonationLevel.Impersonation,
                EnumSet.of(AccessMask.GENERIC_READ, AccessMask.GENERIC_WRITE),
                null,
                EnumSet.of(SMB2ShareAccess.FILE_SHARE_READ, SMB2ShareAccess.FILE_SHARE_WRITE),
                SMB2CreateDisposition.FILE_OPEN,
                EnumSet.noneOf(SMB2CreateOptions::class.java)
            )
            pipe.use { namedPipe ->
                // 1. DCE/RPC Bind to srvsvc v3.0
                val bindPdu = buildBindPdu(callId = 1)
                val bindAck = transactOrWriteRead(namedPipe, bindPdu)
                if (bindAck.size < 16 || (bindAck[2].toInt() and 0xFF) != PTYPE_BIND_ACK) {
                    throw IOException("DCE/RPC srvsvc Bind 握手失败")
                }

                // 2. DCE/RPC NetrShareEnum (Opnum 15, Level 1)
                val reqPdu = buildNetrShareEnumRequestPdu(serverUnc = "\\\\$host", callId = 2)
                val firstFrag = transactOrWriteRead(namedPipe, reqPdu)
                val fullStub = collectResponseStubFragments(firstFrag) {
                    val buf = ByteArray(16 * 1024)
                    val n = namedPipe.read(buf)
                    if (n <= 0) ByteArray(0) else buf.copyOf(n)
                }
                return parseNetrShareEnumResponseStub(fullStub)
            }
        } finally {
            runCatching { ipcShare.close() }
        }
    }

    private fun transactOrWriteRead(pipe: NamedPipe, request: ByteArray): ByteArray {
        val transacted = runCatching { pipe.transact(request) }.getOrNull()
        if (transacted != null && transacted.size >= 16) {
            return transacted
        }
        pipe.write(request)
        val buf = ByteArray(16 * 1024)
        val read = pipe.read(buf)
        if (read <= 0) throw IOException("srvsvc 管道未返回响应")
        return buf.copyOf(read)
    }

    internal fun collectResponseStubFragments(
        firstPacket: ByteArray,
        readMore: () -> ByteArray
    ): ByteArray {
        val stubOut = ByteArrayOutputStream()
        val pending = ByteArrayOutputStream()
        pending.write(firstPacket)

        var safetyChunks = 0
        while (safetyChunks < 32) {
            safetyChunks++
            var bytes = pending.toByteArray()
            while (bytes.size >= 16) {
                val ptype = bytes[2].toInt() and 0xFF
                val flags = bytes[3].toInt() and 0xFF
                val fragLen = ((bytes[8].toInt() and 0xFF) or ((bytes[9].toInt() and 0xFF) shl 8))
                if (ptype != PTYPE_RESPONSE || fragLen < 24) {
                    throw IOException("DCE/RPC 返回异常 PDU (type=$ptype, len=$fragLen)")
                }
                if (bytes.size < fragLen) {
                    break
                }
                val authLen = ((bytes[10].toInt() and 0xFF) or ((bytes[11].toInt() and 0xFF) shl 8))
                val authSectionBytes = if (authLen > 0) authLen + 8 else 0
                val stubEnd = (fragLen - authSectionBytes).coerceAtLeast(24)
                stubOut.write(bytes, 24, stubEnd - 24)

                val remaining = bytes.copyOfRange(fragLen, bytes.size)
                pending.reset()
                pending.write(remaining)
                bytes = remaining

                if ((flags and PFC_LAST_FRAG) != 0) {
                    return stubOut.toByteArray()
                }
            }
            val nextChunk = readMore()
            if (nextChunk.isEmpty()) break
            pending.write(nextChunk)
        }
        return stubOut.toByteArray()
    }

    internal fun buildBindPdu(callId: Int = 1): ByteArray {
        val buf = ByteBuffer.allocate(72).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(5) // rpc_vers
        buf.put(0) // rpc_vers_minor
        buf.put(PTYPE_BIND.toByte())
        buf.put((PFC_FIRST_FRAG or PFC_LAST_FRAG).toByte())
        buf.putInt(0x00000010) // Little-Endian NDR data representation
        buf.putShort(72.toShort()) // frag_length
        buf.putShort(0.toShort()) // auth_length
        buf.putInt(callId)
        buf.putShort(4280.toShort()) // max_xmit_frag
        buf.putShort(4280.toShort()) // max_recv_frag
        buf.putInt(0) // assoc_group_id
        buf.put(1) // n_context_elem = 1
        buf.put(0); buf.put(0); buf.put(0) // alignment pad

        // p_cont_elem_t (44 bytes)
        buf.putShort(0.toShort()) // p_cont_id
        buf.put(1) // n_transfer_syn = 1
        buf.put(0) // reserved
        buf.put(SRVSVC_UUID_LE)
        buf.putInt(3) // srvsvc v3.0
        buf.put(NDR32_UUID_LE)
        buf.putInt(2) // NDR v2.0
        return buf.array()
    }

    internal fun buildNetrShareEnumRequestPdu(serverUnc: String, callId: Int = 2): ByteArray {
        val stub = ByteBuffer.allocate(256 + serverUnc.length * 2).order(ByteOrder.LITTLE_ENDIAN)

        // 1. [in, string, unique] ServerName
        stub.putInt(0x00020000) // unique referent ID
        writeConformantVaryingUtf16(stub, serverUnc)

        // 2. [in, out] LPSHARE_ENUM_STRUCT InfoStruct (Level = 1)
        stub.putInt(1) // Level = 1
        stub.putInt(1) // Switch discriminant = 1
        stub.putInt(0x00020004) // LPSHARE_INFO_1_CONTAINER referent ID
        stub.putInt(0) // EntriesRead = 0
        stub.putInt(0) // Buffer = NULL

        // 3. [in] DWORD PreferedMaximumLength = MAX_PREFERRED_LENGTH (0xFFFFFFFF)
        stub.putInt(-1)

        // 4. [in, out, unique] LPDWORD ResumeHandle
        stub.putInt(0x00020008)
        stub.putInt(0)

        val stubBytes = stub.array().copyOf(stub.position())
        val totalLen = 24 + stubBytes.size

        val pdu = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
        pdu.put(5) // rpc_vers
        pdu.put(0) // rpc_vers_minor
        pdu.put(PTYPE_REQUEST.toByte())
        pdu.put((PFC_FIRST_FRAG or PFC_LAST_FRAG).toByte())
        pdu.putInt(0x00000010) // Little-Endian NDR
        pdu.putShort(totalLen.toShort()) // frag_length
        pdu.putShort(0.toShort()) // auth_length
        pdu.putInt(callId)
        pdu.putInt(stubBytes.size) // alloc_hint
        pdu.putShort(0.toShort()) // p_cont_id = 0
        pdu.putShort(OPNUM_NETR_SHARE_ENUM.toShort()) // opnum = 15
        pdu.put(stubBytes)
        return pdu.array()
    }

    private fun probeCommonShares(session: Session): List<DiscoveredSmbShare> {
        val found = mutableListOf<DiscoveredSmbShare>()
        val seenLower = HashSet<String>()
        for (candidate in COMMON_FALLBACK_SHARE_NAMES) {
            if (!seenLower.add(candidate.lowercase())) continue
            val share = runCatching { session.connectShare(candidate) }.getOrNull() ?: continue
            try {
                if (share is DiskShare) {
                    found += DiscoveredSmbShare(name = candidate, remark = "自动探测到的媒体共享目录")
                }
            } finally {
                runCatching { share.close() }
            }
        }
        return found
    }

    private fun writeConformantVaryingUtf16(buf: ByteBuffer, text: String) {
        val utf16Bytes = text.toByteArray(StandardCharsets.UTF_16LE)
        val charCountWithNull = (utf16Bytes.size / 2) + 1
        buf.putInt(charCountWithNull) // MaxCount
        buf.putInt(0)                 // Offset
        buf.putInt(charCountWithNull) // ActualCount
        buf.put(utf16Bytes)
        buf.putShort(0.toShort())     // UTF-16 null terminator
        while (buf.position() % 4 != 0) {
            buf.put(0)
        }
    }

    internal fun parseNetrShareEnumResponseStub(stubBytes: ByteArray): List<DiscoveredSmbShare> {
        if (stubBytes.size < 20) return emptyList()
        val buf = ByteBuffer.wrap(stubBytes).order(ByteOrder.LITTLE_ENDIAN)

        val level = buf.int
        val switchLevel = buf.int
        if (level != 1 || switchLevel != 1) return emptyList()

        val containerPtr = buf.int
        if (containerPtr == 0 || buf.remaining() < 8) return emptyList()

        val entriesRead = buf.int
        val bufferPtr = buf.int
        if (entriesRead <= 0 || entriesRead > 2048 || bufferPtr == 0) {
            return emptyList()
        }

        if (buf.remaining() < 4) return emptyList()
        val maxCount = buf.int
        val headerCount = maxCount.coerceAtLeast(entriesRead)
        if (buf.remaining() < headerCount * 12) return emptyList()

        data class RawHeader(val namePtr: Int, val type: Int, val remarkPtr: Int)
        val headers = ArrayList<RawHeader>(headerCount)
        for (i in 0 until headerCount) {
            headers += RawHeader(
                namePtr = buf.int,
                type = buf.int,
                remarkPtr = buf.int
            )
        }

        val results = mutableListOf<DiscoveredSmbShare>()
        for (i in 0 until entriesRead) {
            val h = headers[i]
            val name = if (h.namePtr != 0) readConformantVaryingUtf16(buf) else ""
            val remark = if (h.remarkPtr != 0) readConformantVaryingUtf16(buf) else ""

            val baseType = h.type and STYPE_MASK
            val isSpecialAdmin = (h.type and STYPE_SPECIAL) != 0
            val isHiddenDollar = name.endsWith("$")
            val isPrinter = name.equals("print$", ignoreCase = true) || name.equals("printers", ignoreCase = true)

            if (name.isNotBlank() && baseType == STYPE_DISKTREE && !isSpecialAdmin && !isHiddenDollar && !isPrinter) {
                results += DiscoveredSmbShare(name = name, remark = remark)
            }
        }
        return results.distinctBy { it.name.lowercase() }
    }

    private fun readConformantVaryingUtf16(buf: ByteBuffer): String {
        align4(buf)
        if (buf.remaining() < 12) return ""
        val maxCount = buf.int
        val offset = buf.int
        val actualCount = buf.int
        if (actualCount < 0 || actualCount > 4096 || maxCount < 0 || offset < 0) return ""
        val byteLen = actualCount * 2
        if (buf.remaining() < byteLen) return ""
        val strBytes = ByteArray(byteLen)
        buf.get(strBytes)
        align4(buf)
        return String(strBytes, StandardCharsets.UTF_16LE).trimEnd('\u0000').trim()
    }

    private fun align4(buf: ByteBuffer) {
        val rem = buf.position() % 4
        if (rem != 0) {
            val skip = (4 - rem).coerceAtMost(buf.remaining())
            buf.position(buf.position() + skip)
        }
    }
}
