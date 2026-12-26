package com.aleix.tvfornas.data.nas

import com.aleix.tvfornas.data.local.MediaItemEntity
import com.aleix.tvfornas.data.metadata.AutoMetadataScraper
import com.aleix.tvfornas.data.metadata.DoubanScraperClient
import com.aleix.tvfornas.data.settings.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

class LanDiscoveryAndInfuseTest {

    @Test
    fun `srvsvc Bind and NetrShareEnum request PDUs follow DCE-RPC little-endian layout`() {
        val bind = SmbShareEnumerator.buildBindPdu(callId = 1)
        assertEquals(72, bind.size)
        assertEquals(5, bind[0].toInt() and 0xFF)
        assertEquals(0x0B, bind[2].toInt() and 0xFF) // PTYPE_BIND

        val req = SmbShareEnumerator.buildNetrShareEnumRequestPdu("\\\\192.168.31.100", callId = 2)
        assertTrue(req.size > 48)
        assertEquals(5, req[0].toInt() and 0xFF)
        assertEquals(0x00, req[2].toInt() and 0xFF) // PTYPE_REQUEST
        val fragLen = (req[8].toInt() and 0xFF) or ((req[9].toInt() and 0xFF) shl 8)
        assertEquals(req.size, fragLen)
        val opnum = (req[22].toInt() and 0xFF) or ((req[23].toInt() and 0xFF) shl 8)
        assertEquals(15, opnum) // NetrShareEnum
    }

    @Test
    fun `parseNetrShareEnumResponseStub extracts disk shares and filters admin and IPC shares`() {
        val stub = ByteBuffer.allocate(512).order(ByteOrder.LITTLE_ENDIAN)
        stub.putInt(1) // Level = 1
        stub.putInt(1) // Switch = 1
        stub.putInt(0x00020000) // Container ptr
        stub.putInt(4) // EntriesRead = 4
        stub.putInt(0x00020004) // Buffer ptr
        stub.putInt(4) // Conformant MaxCount = 4

        // Entry 0: "video" (STYPE_DISKTREE = 0)
        stub.putInt(0x00020008); stub.putInt(0x00000000); stub.putInt(0x0002000C)
        // Entry 1: "IPC$" (STYPE_IPC | STYPE_SPECIAL = 0x80000003)
        stub.putInt(0x00020010); stub.putInt(-0x7ffffffd); stub.putInt(0x00020014)
        // Entry 2: "Movies" (STYPE_DISKTREE = 0)
        stub.putInt(0x00020018); stub.putInt(0x00000000); stub.putInt(0x0002001C)
        // Entry 3: "ADMIN$" (STYPE_DISKTREE | STYPE_SPECIAL = 0x80000000)
        stub.putInt(0x00020020); stub.putInt(-0x80000000); stub.putInt(0)

        fun putNdrString(s: String) {
            while (stub.position() % 4 != 0) stub.put(0)
            val bytes = s.toByteArray(StandardCharsets.UTF_16LE)
            val chars = bytes.size / 2 + 1
            stub.putInt(chars)
            stub.putInt(0)
            stub.putInt(chars)
            stub.put(bytes)
            stub.putShort(0)
            while (stub.position() % 4 != 0) stub.put(0)
        }

        putNdrString("video")
        putNdrString("4K 影视共享")
        putNdrString("IPC$")
        putNdrString("Remote IPC")
        putNdrString("Movies")
        putNdrString("蓝光原盘库")
        putNdrString("ADMIN$")

        stub.putInt(4) // TotalEntries
        stub.putInt(0) // ResumeHandle NULL
        stub.putInt(0) // NERR_Success

        val bytes = stub.array().copyOf(stub.position())
        val shares = SmbShareEnumerator.parseNetrShareEnumResponseStub(bytes)

        assertEquals(2, shares.size)
        assertEquals("video", shares[0].name)
        assertEquals("4K 影视共享", shares[0].remark)
        assertEquals("Movies", shares[1].name)
        assertEquals("蓝光原盘库", shares[1].remark)
    }

    @Test
    fun `NetBIOS NBSTAT parser extracts File Server host name and classifies NAS vendor`() {
        val query = LanNasDiscoveryScanner.buildNetBiosNodeStatusQueryPacket()
        assertEquals(50, query.size)

        val resp = ByteArray(24 + 1 + 18 * 2 + 6)
        resp[12] = 0xC0.toByte()
        resp[13] = 0x0C.toByte()
        resp[24] = 2 // 2 NetBIOS names

        fun writeNbEntry(offset: Int, name: String, suffix: Int, isGroup: Boolean) {
            val padded = name.padEnd(15, ' ').toByteArray(StandardCharsets.US_ASCII)
            System.arraycopy(padded, 0, resp, offset, 15)
            resp[offset + 15] = suffix.toByte()
            resp[offset + 16] = if (isGroup) 0x80.toByte() else 0x04.toByte()
            resp[offset + 17] = 0x00
        }

        writeNbEntry(25, "WORKGROUP", 0x00, isGroup = true)
        writeNbEntry(43, "FNOS-NAS", 0x20, isGroup = false)

        val parsedName = LanNasDiscoveryScanner.parseNetBiosNodeStatusResponse(resp, resp.size)
        assertEquals("FNOS-NAS", parsedName)
        assertEquals(
            "飞牛 fnOS NAS",
            LanNasDiscoveryScanner.inferVendorLabel("FNOS-NAS", hasAlist = false, hasWebDav = false)
        )
        assertEquals(
            "群晖 Synology NAS",
            LanNasDiscoveryScanner.inferVendorLabel("DiskStation", hasAlist = false, hasWebDav = false)
        )
    }

    @Test
    fun `Infuse displayTitle respects full filename and file extension toggles`() {
        val item = MediaItemEntity(
            uri = "smb://1/video/Dune.Part.Two.2024.2160p.DV.Atmos.mkv",
            fileName = "Dune.Part.Two.2024.2160p.DV.Atmos.mkv",
            title = "沙丘2"
        )
        assertEquals("沙丘2", item.displayTitle(AppSettings(useFullFileName = false, showFileExtension = false)))
        assertEquals("沙丘2.mkv", item.displayTitle(AppSettings(useFullFileName = false, showFileExtension = true)))
        assertEquals(
            "Dune.Part.Two.2024.2160p.DV.Atmos",
            item.displayTitle(AppSettings(useFullFileName = true, showFileExtension = false))
        )
        assertEquals(
            "Dune.Part.Two.2024.2160p.DV.Atmos.mkv",
            item.displayTitle(AppSettings(useFullFileName = true, showFileExtension = true))
        )

        assertEquals("流浪地球 合集", AutoMetadataScraper.inferFranchiseCollectionName("流浪地球2"))
        assertEquals("沙丘 合集", AutoMetadataScraper.inferFranchiseCollectionName("沙丘：第二部"))
        assertNull(AutoMetadataScraper.inferFranchiseCollectionName("星际穿越"))
        assertEquals(
            "https://img2.doubanio.com/view/photo/l_ratio_poster/public/p123.jpg",
            DoubanScraperClient.upgradeDoubanPosterUrl("https://img1.doubanio.com/view/photo/s_ratio_poster/public/p123.jpg")
        )
    }
}
