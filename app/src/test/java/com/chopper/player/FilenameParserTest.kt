package com.chopper.player

import com.chopper.player.data.FilenameParser
import org.junit.Assert.*
import org.junit.Test

class FilenameParserTest {

    @Test fun movieWithYearAndTags() {
        val p = FilenameParser.parse("Dune.Part.Two.2024.2160p.WEB-DL.x265.Hindi.mkv")
        assertEquals("Dune Part Two", p.title)
        assertEquals(2024, p.year)
        assertEquals("2160P", p.quality)
        assertTrue(p.languages.contains("Hindi"))
        assertFalse(p.isEpisode)
    }

    @Test fun showSxxEyy() {
        val p = FilenameParser.parse("Breaking.Bad.S02E05.720p.BluRay.x264.mkv")
        assertEquals("Breaking Bad", p.title)
        assertEquals(2, p.season); assertEquals(5, p.episode)
        assertTrue(p.isEpisode)
    }

    @Test fun showNxNN() {
        val p = FilenameParser.parse("The Office 3x07 1080p.mkv")
        assertEquals("The Office", p.title)
        assertEquals(3, p.season); assertEquals(7, p.episode)
    }

    @Test fun animeAbsoluteEp() {
        val p = FilenameParser.parse("One.Piece.EP1100.1080p.WEB-DL.mkv")
        assertEquals("One Piece", p.title)
        assertEquals(1100, p.absoluteEpisode)
        assertEquals(1100, p.episode)
    }

    @Test fun animeFansubDash() {
        val p = FilenameParser.parse("[SubsPlease] Black Clover - 171 [1080p].mkv")
        assertEquals("Black Clover", p.title)
        assertEquals(171, p.absoluteEpisode)
    }

    @Test fun multiEpisode() {
        val p = FilenameParser.parse("Show.Name.S01E01-E02.1080p.mkv")
        assertEquals(1, p.season); assertEquals(1, p.episode); assertEquals(2, p.episodeEnd)
    }

    @Test fun dualAudioMovie() {
        val p = FilenameParser.parse("Avengers.Endgame.2019.Dual.Audio.1080p.BluRay.mkv")
        assertEquals("Avengers Endgame", p.title)
        assertEquals(2019, p.year)
        assertTrue(p.languages.contains("Dual Audio"))
    }

    @Test fun titleWithYearInName() {
        val p = FilenameParser.parse("1917.2019.1080p.WEB-DL.mkv")
        // 1917 is the title, 2019 the year (first token year kept in title part).
        assertEquals(2019, p.year)
        assertTrue(p.title.contains("1917"))
    }

    @Test fun seasonWord() {
        val p = FilenameParser.parse("Dark Season 2 Episode 3 1080p.mkv")
        assertEquals("Dark", p.title)
        assertEquals(2, p.season); assertEquals(3, p.episode)
    }

    @Test fun similarity() {
        assertEquals(1.0, FilenameParser.similarity("One Piece", "one piece"), 0.001)
        assertTrue(FilenameParser.similarity("Breaking Bad", "Breaking Bad") > 0.99)
        assertTrue(FilenameParser.similarity("Dune Part Two", "Dune: Part Two") > 0.85)
        assertTrue(FilenameParser.similarity("Dune", "Avatar") < 0.4)
    }

    @Test fun extensions() {
        assertTrue(FilenameParser.isVideo("a.MKV"))
        assertTrue(FilenameParser.isVideo("b.iso"))
        assertFalse(FilenameParser.isVideo("c.srt"))
        assertTrue(FilenameParser.isSubtitle("c.ass"))
    }
}
