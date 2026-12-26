package com.aleix.tvfornas.data.local

import com.aleix.tvfornas.data.settings.LibraryOption
import com.aleix.tvfornas.data.settings.Shelf
import org.junit.Assert.*
import org.junit.Test

class LibraryIndexTest {
    private fun episode(id: Long, season: Int, episode: Int) = MediaItemEntity(
        id = id, uri = "smb://test/$id", title = "来自星海", fileName = "来自星海.S0${season}E0$episode.mkv",
        isTvShow = true, season = season, episode = episode, tmdbId = 82, addedAtMs = id
    )

    @Test fun nextEpisodeAcrossSeasonsSkipsWatchedAndOtherSeries() {
        val finished = episode(1, 1, 9).copy(isWatched = true, lastPlayedAtMs = 20)
        val next = episode(3, 2, 2)
        val items = listOf(next, episode(2, 2, 1).copy(isWatched = true), finished,
            episode(4, 1, 10).copy(tmdbId = 88))
        assertEquals(next, items.episodesOf(finished).nextAfter(finished))
        val index = LibraryIndex(items)
        assertEquals(2, index.series.size)
        assertEquals(next, index.upNext.single().item)
        assertEquals(3, index.series.first { it.item == next }.count)
        assertEquals(finished, index.shelf(Shelf.RECENT, 0).single().item)
        assertTrue(index.shelf(Shelf.RECENT, 20).isEmpty())
        assertTrue(index.shelf(Shelf.OFF, 0).isEmpty())
    }

    @Test fun continueCurrentAndStopAtFinalEpisode() {
        val current = episode(1, 1, 2).copy(lastPlayedAtMs = 21, lastPositionMs = 9000)
        val old = episode(2, 1, 1).copy(isWatched = true, lastPlayedAtMs = 10)
        val index = LibraryIndex(listOf(old, current))
        assertEquals(current, index.upNext.single().item)
        assertEquals(current, index.series.single().item)
        val done = LibraryIndex(listOf(old, current.copy(isWatched = true)))
        assertTrue(done.upNext.isEmpty())
        assertTrue(done.series.single().watched)
    }

    @Test fun filenameAndSpoilerPreferences() {
        val ep = episode(2, 1, 1)
        val names = setOf(LibraryOption.FILES, LibraryOption.EXTENSIONS)
        assertEquals(ep.fileName, ep.caption(names))
        assertEquals(ep.fileName.substringBeforeLast('.'), ep.caption(setOf(LibraryOption.FILES)))
        assertEquals(".mkv", ep.caption(names + LibraryOption.SPOILERS))
        assertEquals(ep.fileName, ep.copy(isWatched = true).caption(names + LibraryOption.SPOILERS))
    }

    @Test fun moviesCollectionsAndRatingsAreDistinct() {
        val movie = MediaItemEntity(id = 4, uri = "m", title = "月球", fileName = "Moon.mp4",
            genresCsv = "科幻|悬疑", collectionName = "太空系列", lastPlayedAtMs = 10, lastPositionMs = 6000,
            addedAtMs = 15, rating = 7.5, tmdbId = 30)
        val index = LibraryIndex(listOf(movie, episode(1, 1, 1)))
        assertEquals(movie, index.movies.single().item)
        assertEquals(movie, index.shelf(Shelf.ADDED, 0).first().item)
        assertEquals(movie, index.groups.getValue("太空系列").single().item)
        assertEquals(setOf("科幻", "悬疑", "太空系列"), index.groups.keys)
        assertFalse(movie.ratingText().contains("豆瓣"))
        assertTrue(movie.ratingText().contains("TMDB"))
        assertTrue(movie.copy(doubanRating = 8.0).ratingText().contains("豆瓣"))
    }
}
