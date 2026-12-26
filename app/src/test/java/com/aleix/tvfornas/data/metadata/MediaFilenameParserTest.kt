package com.aleix.tvfornas.data.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaFilenameParserTest {

    @Test
    fun `parses 4K UHD BluRay Remux Dolby Vision and Atmos movie filename`() {
        val parsed = MediaFilenameParser.parse(
            "Dune.Part.Two.2024.2160p.UHD.BluRay.Remux.DV.HDR10.TrueHD.7.1.Atmos.HEVC-GROUP.mkv"
        )
        assertEquals("Dune Part Two", parsed.cleanTitle)
        assertEquals(2024, parsed.year)
        assertFalse(parsed.isTvShow)
        assertEquals("4K", parsed.resolutionBadge)
        assertTrue("Dolby Vision" in parsed.hdrBadges)
        assertTrue("HDR10" in parsed.hdrBadges)
        assertTrue("Dolby Atmos" in parsed.audioBadges)
        assertTrue("TrueHD" in parsed.audioBadges)
        assertTrue("REMUX" in parsed.codecBadges)
        assertTrue("HEVC" in parsed.codecBadges)
    }

    @Test
    fun `parses bilingual Chinese NAS filename with DoVi and DDP Atmos`() {
        val parsed = MediaFilenameParser.parse(
            "流浪地球2.The.Wandering.Earth.II.2023.2160p.WEB-DL.DoVi.HDR.DDP5.1.Atmos.H265.mkv"
        )
        assertEquals("流浪地球2 The Wandering Earth II", parsed.cleanTitle)
        assertEquals(2023, parsed.year)
        assertEquals("4K", parsed.resolutionBadge)
        assertTrue("Dolby Vision" in parsed.hdrBadges)
        assertTrue("Dolby Atmos" in parsed.audioBadges)
        assertTrue("DD+" in parsed.audioBadges)
        assertTrue("HEVC" in parsed.codecBadges)
    }

    @Test
    fun `parses TV episode SxxExx and extracts season and episode`() {
        val parsed = MediaFilenameParser.parse(
            "Severance.S02E03.2160p.ATVP.WEB-DL.DDP5.1.Atmos.DV.H.265.mkv"
        )
        assertEquals("Severance", parsed.cleanTitle)
        assertTrue(parsed.isTvShow)
        assertEquals(2, parsed.season)
        assertEquals(3, parsed.episode)
        assertTrue("Dolby Vision" in parsed.allBadges)
        assertTrue("Dolby Atmos" in parsed.allBadges)
    }

    @Test
    fun `strips fansub bracket prefix and parses Chinese episode number`() {
        val parsed = MediaFilenameParser.parse(
            "[动漫国字幕组][葬送的芙莉莲][第05集][1080p][HEVC][FLAC].mkv"
        )
        assertEquals("葬送的芙莉莲", parsed.cleanTitle)
        assertTrue(parsed.isTvShow)
        assertEquals(5, parsed.episode)
        assertEquals("1080p", parsed.resolutionBadge)
        assertTrue("FLAC" in parsed.audioBadges)
    }
    @Test
    fun chineseAndSeparatedSeasonNumbers() {
        for (name in listOf("来自星海第2季第03集.mkv", "来自星海.S02.E03.1080p.mkv")) {
            val parsed = MediaFilenameParser.parse(name)
            assertEquals("来自星海", parsed.cleanTitle)
            assertTrue(parsed.isTvShow)
            assertEquals(2, parsed.season)
            assertEquals(3, parsed.episode)
        }
    }
}
