package com.aleix.tvfornas.data.subtitle

import com.aleix.tvfornas.data.nas.OpenSubtitlesHasher
import com.aleix.tvfornas.player.TimedSubtitleParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SubtitleEngineTest {

    @Test
    fun `converts GB18030 Chinese subtitle bytes cleanly to UTF-8`() {
        val sample = "1\n00:00:01,000 --> 00:00:04,000\n欢迎使用 tv_for_nas 杜比视界家庭影院\n"
        val gbkBytes = sample.toByteArray(Charset.forName("GB18030"))
        val decoded = SubtitleCharsetConverter.decodeBytesToUtf8(gbkBytes)
        assertTrue(decoded.contains("欢迎使用 tv_for_nas 杜比视界家庭影院"))
    }

    @Test
    fun `converts UTF-16LE with BOM subtitle bytes cleanly to UTF-8`() {
        val text = "中英双语字幕测试\nHello Dolby Atmos"
        val bom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        val payload = bom + text.toByteArray(Charsets.UTF_16LE)
        val decoded = SubtitleCharsetConverter.decodeBytesToUtf8(payload)
        assertEquals(text, decoded)
    }

    @Test
    fun `extracts matching episode simplified Chinese ASS from multi-file ZIP archive`() {
        val zipOut = ByteArrayOutputStream()
        ZipOutputStream(zipOut).use { zos ->
            zos.putNextEntry(ZipEntry("Show.S01E01.chs.ass"))
            zos.write("第一集字幕".toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("Show.S01E03.chs&eng.ass"))
            zos.write("第三集双语精确匹配".toByteArray(Charset.forName("GB18030")))
            zos.closeEntry()
        }

        val extracted = SubtitleCharsetConverter.extractAndConvertToUtf8(
            rawBytes = zipOut.toByteArray(),
            fileNameHint = "archive.zip",
            targetSeason = 1,
            targetEpisode = 3
        )
        assertEquals("ass", extracted.extension)
        assertEquals("Show.S01E03.chs&eng.ass", extracted.entryFileName)
        assertEquals("第三集双语精确匹配", extracted.utf8Content)
    }

    @Test
    fun `parses ASS dialogue tags and applies real-time sync offset`() {
        val assContent = """
            [Script Info]
            Title: Demo Bilingual ASS

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:10.00,0:00:14.50,Default,,0,0,0,,{\fad(200,200)\pos(960,1020)}这是第一行中文\NThis is English line
        """.trimIndent()

        val cues = TimedSubtitleParser.parse(assContent, "ass")
        assertEquals(1, cues.size)
        assertEquals(10_000L, cues[0].startMs)
        assertEquals(14_500L, cues[0].endMs)
        assertEquals("这是第一行中文\nThis is English line", cues[0].text)

        // At 10.2s with 0ms offset -> visible
        assertNotNull(TimedSubtitleParser.findActiveText(cues, playbackPositionMs = 10_200L, offsetMs = 0L))
        // If subtitle is delayed by +1000ms (appears at 11.0s..15.5s), at 10.2s -> null, at 15.0s -> visible
        assertNull(TimedSubtitleParser.findActiveText(cues, playbackPositionMs = 10_200L, offsetMs = 1_000L))
        assertNotNull(TimedSubtitleParser.findActiveText(cues, playbackPositionMs = 15_000L, offsetMs = 1_000L))
    }

    @Test
    fun `computes deterministic 16-hex OpenSubtitles 64-bit hash`() {
        val head = ByteArray(64 * 1024)
        val tail = ByteArray(64 * 1024)
        val hash = OpenSubtitlesHasher.computeHashFromChunks(
            fileSize = 1_048_576L,
            head64k = head,
            tail64k = tail
        )
        assertEquals(16, hash.length)
        assertEquals("0000000000100000", hash)
    }
}
