package com.aleix.tvfornas.data.local

import com.aleix.tvfornas.data.settings.LibraryOption
import com.aleix.tvfornas.data.settings.Shelf

data class LibraryCard(
    val item: MediaItemEntity,
    val label: String = item.title,
    val count: Int = 1,
    val watched: Boolean = item.isWatched,
    val collection: String? = null
)

private val episodeOrder = compareBy<MediaItemEntity>({ it.season ?: 1 }, { it.episode ?: 0 })

fun MediaItemEntity.seriesKey() = tmdbId?.let { "tmdb:$it" } ?: "name:${title.trim().lowercase()}:$year"

fun List<MediaItemEntity>.episodesOf(item: MediaItemEntity): List<MediaItemEntity> {
    if (!item.isTvShow) return emptyList()
    val key = item.seriesKey()
    return filter { it.isTvShow && it.seriesKey() == key }.sortedWith(episodeOrder)
}

fun List<MediaItemEntity>.nextAfter(current: MediaItemEntity) =
    firstOrNull { !it.isWatched && episodeOrder.compare(it, current) > 0 }

fun MediaItemEntity.concealed(options: Set<LibraryOption>) =
    isTvShow && !isWatched && LibraryOption.SPOILERS in options

fun MediaItemEntity.caption(options: Set<LibraryOption>): String {
    val name = if (LibraryOption.FILES in options && !concealed(options)) {
        fileName.substringBeforeLast('.')
    } else ""
    val ext = fileName.substringAfterLast('.', "")
    return if (LibraryOption.EXTENSIONS in options && ext.isNotBlank()) "$name.$ext" else name
}

fun MediaItemEntity.ratingText() = listOfNotNull(
    doubanRating?.let { "豆瓣 %.1f".format(it) },
    if (rating > 0 && tmdbId != null) "TMDB %.1f".format(rating) else null
).joinToString("   ")

class LibraryIndex(items: List<MediaItemEntity>) {
    val movies = items.filterNot { it.isTvShow }.map { LibraryCard(it) }
    private val shows = items.filter { it.isTvShow }.groupBy { it.seriesKey() }.values
    private val queue = mutableListOf<Pair<Long, LibraryCard>>()
    val series = shows.map { group ->
        val episodes = group.sortedWith(episodeOrder)
        val recent = episodes.maxBy { it.lastPlayedAtMs }
        val started = recent.lastPlayedAtMs > 0
        val next = when {
            !started -> episodes.firstOrNull { !it.isWatched }
            !recent.isWatched -> recent
            else -> episodes.nextAfter(recent)
        }
        if (started && next != null) queue += recent.lastPlayedAtMs to LibraryCard(next)
        LibraryCard(next ?: episodes.first(), count = episodes.size, watched = episodes.all { it.isWatched })
    }

    val upNext = (queue + movies.filter { it.item.lastPositionMs > 5000 && !it.watched }
        .map { it.item.lastPlayedAtMs to it }).sortedByDescending { it.first }.map { it.second }

    private val added = shows.associate { group -> group.first().seriesKey() to group.maxOf { it.addedAtMs } }
    val latest = (movies + series).sortedByDescending { card ->
        if (card.item.isTvShow) added[card.item.seriesKey()] else card.item.addedAtMs
    }
    private val recent = items.filter { it.lastPlayedAtMs > 0 }.sortedByDescending { it.lastPlayedAtMs }
        .distinctBy { if (it.isTvShow) it.seriesKey() else "file:${it.id}" }.map { LibraryCard(it) }

    val groups = latest.flatMap { card ->
        val item = card.item
        (listOfNotNull(item.collectionName) + item.genres).distinct().map { it to card }
    }.groupBy({ it.first }, { it.second })

    val collections = groups.map { (name, members) ->
        LibraryCard(members.first().item, name, members.size, members.all { it.watched }, name)
    }

    fun shelf(mode: Shelf, since: Long): List<LibraryCard> = when (mode) {
        Shelf.OFF -> emptyList()
        Shelf.ADDED -> latest
        Shelf.RECENT -> recent.filter { it.item.lastPlayedAtMs > since }
    }.take(12)
}
