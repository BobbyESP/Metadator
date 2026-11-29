/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.library

import com.bobbyesp.metadator.core.common.normalizedForComparison
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.core.model.SortOrder
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackCollection
import com.bobbyesp.metadator.core.model.TrackSort
import com.bobbyesp.metadator.tags.api.isEditable
import java.text.Collator
import java.util.Locale

/** What the library is narrowed to. */
data class LibraryFilter(
    val search: String = "",
    val needsAttention: Boolean = false,
    /** File extensions, lower case. Empty means every format. */
    val formats: Set<String> = emptySet(),
) {
    val isActive: Boolean
        get() = search.isNotBlank() || needsAttention || formats.isNotEmpty()
}

/**
 * Missing essential tags on a file the app can write to. A file in a format it cannot edit would
 * stay under "Needs attention" for ever.
 */
val Track.needsFixing: Boolean
    get() = needsAttention && isEditable

fun List<Track>.filtered(filter: LibraryFilter): List<Track> {
    val terms = filter.search.normalizedForComparison().split(' ').filter { it.isNotEmpty() }
    return filter { track ->
        (!filter.needsAttention || track.needsFixing) &&
            (filter.formats.isEmpty() || track.fileExtension in filter.formats) &&
            (terms.isEmpty() || track.matches(terms))
    }
}

/** Every term must appear in one of the fields: "beatles abbey" finds Come Together. */
private fun Track.matches(terms: List<String>): Boolean {
    val haystack =
        listOfNotNull(title, artist, album, albumArtist, displayName, genre)
            .joinToString(" ")
            .normalizedForComparison()
    return terms.all { it in haystack }
}

fun List<Track>.sorted(order: SortOrder, locale: Locale = Locale.getDefault()): List<Track> {
    val collator = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }
    val text =
        Comparator<String?> { a, b ->
            when {
                a.isNullOrBlank() && b.isNullOrBlank() -> 0
                // Missing values last, whichever the direction, so they never crowd the top.
                a.isNullOrBlank() -> if (order.ascending) 1 else -1
                b.isNullOrBlank() -> if (order.ascending) -1 else 1
                else -> collator.compare(a, b)
            }
        }
    val comparator: Comparator<Track> =
        when (order.sort) {
            TrackSort.Title -> compareBy(text) { it.title }
            TrackSort.Artist ->
                compareBy<Track, String?>(text) { it.artist }
                    .thenBy(text) { it.album }
                    .thenBy { it.discNumber ?: 0 }
                    .thenBy { it.trackNumber ?: 0 }

            TrackSort.Album ->
                compareBy<Track, String?>(text) { it.album }
                    .thenBy { it.discNumber ?: 0 }
                    .thenBy { it.trackNumber ?: 0 }

            TrackSort.FileName ->
                Comparator<Track> { a, b ->
                        naturalCompare(a.displayName, b.displayName, collator)
                    }
                    .thenBy { it.displayName }
                    .thenBy { it.id.value }

            TrackSort.DateAdded -> compareBy { it.dateAddedEpochSeconds }
            TrackSort.DateModified -> compareBy { it.dateModifiedEpochSeconds }
            TrackSort.Duration -> compareBy { it.durationMs }
        }
    return sortedWith(if (order.ascending) comparator else comparator.reversed())
}

/**
 * Text with the numbers in it read as numbers, so "2 - B.mp3" comes before "10 - A.mp3" and "Track
 * 02" next to "Track 2", which is how file names are numbered.
 */
internal fun naturalCompare(a: String, b: String, collator: Collator): Int {
    var i = 0
    var j = 0
    while (i < a.length && j < b.length) {
        val startI = i
        val startJ = j
        if (a[i].isDigit() && b[j].isDigit()) {
            while (i < a.length && a[i].isDigit()) i++
            while (j < b.length && b[j].isDigit()) j++
            val x = a.substring(startI, i).trimStart('0')
            val y = b.substring(startJ, j).trimStart('0')
            // Digit runs have no sign or limit: a longer run without leading zeros is larger.
            val byValue = if (x.length != y.length) x.length - y.length else x.compareTo(y)
            if (byValue != 0) return byValue
        } else {
            while (i < a.length && !a[i].isDigit()) i++
            while (j < b.length && !b[j].isDigit()) j++
            val byText = collator.compare(a.substring(startI, i), b.substring(startJ, j))
            if (byText != 0) return byText
        }
    }
    return (a.length - i) - (b.length - j)
}

/**
 * Albums by album artist and title, so two albums called "Greatest Hits" stay apart. MediaStore
 * names an untagged album after its folder and gives it one id for every artist in it, so neither
 * the id nor the title alone tells albums apart.
 */
fun List<Track>.albums(): List<TrackCollection.Album> = filter {
    !it.album.isNullOrBlank()
}
    .groupBy { albumKey(it) }
    .map { (key, tracks) ->
        val ordered = tracks.sortedWith(compareBy({ it.discNumber ?: 0 }, { it.trackNumber ?: 0 }))
        val first = ordered.first()
        TrackCollection.Album(
            key = key,
            title = first.album!!,
            artist = first.albumArtist ?: first.artist,
            year = ordered.firstNotNullOfOrNull { it.year },
            tracks = ordered,
        )
    }
    .sortedWith(compareBy(Collator.getInstance()) { it.title })

private fun albumKey(track: Track): String =
    ItemKey.of(
        "album",
        (track.albumArtist ?: track.artist).orEmpty().lowercase(),
        track.album!!.lowercase(),
    )

/** Artists by album artist when there is one, so features do not split an album's artist. */
fun List<Track>.artists(): List<TrackCollection.Artist> = filter {
    !(it.albumArtist ?: it.artist).isNullOrBlank()
}
    .groupBy { (it.albumArtist ?: it.artist)!!.trim() }
    .map { (name, tracks) ->
        TrackCollection.Artist(
            key = ItemKey.of("artist", name),
            title = name,
            tracks = tracks.sorted(SortOrder(TrackSort.Album)),
        )
    }
    .sortedWith(compareBy(Collator.getInstance()) { it.title })

fun List<Track>.folders(): List<TrackCollection.Folder> = groupBy {
    it.folder.orEmpty()
}
    .map { (folder, tracks) ->
        TrackCollection.Folder(
            key = ItemKey.of("folder", folder),
            title = folder.trimEnd('/').substringAfterLast('/').ifEmpty { folder.ifEmpty { "/" } },
            tracks = tracks.sorted(SortOrder(TrackSort.Title)),
        )
    }
    .sortedWith(compareBy(Collator.getInstance()) { it.title })
