/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.library

import com.bobbyesp.metadator.core.common.groupingKey
import com.bobbyesp.metadator.core.common.normalizedForComparison
import com.bobbyesp.metadator.core.model.CollectionType
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.core.model.SortOrder
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackCollection
import com.bobbyesp.metadator.core.model.TrackSort
import com.bobbyesp.metadator.tags.api.model.isEditable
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
 * stay under "Needs attention" forever.
 */
val Track.needsFixing: Boolean
    get() = needsAttention && isEditable

fun List<Track>.filtered(filter: LibraryFilter): List<Track> = filtered(filter) { it.searchText() }

/**
 * Same result as [filtered] without an index, reading each song's text from [index] instead of
 * normalizing it again. A song the index does not know is normalized on the spot.
 */
fun List<Track>.filtered(filter: LibraryFilter, index: LibrarySearchIndex): List<Track> =
    filtered(filter) { index.textOf(it) }

/**
 * Matches tracks where every query term appears in any searchable field (for example, `"beatles
 * abbey"` finds Come Together).
 */
private inline fun List<Track>.filtered(
    filter: LibraryFilter,
    searchText: (Track) -> String,
): List<Track> {
    val terms = filter.search.normalizedForComparison().split(' ').filter { it.isNotEmpty() }
    return filter { track ->
        (!filter.needsAttention || track.needsFixing) &&
            (filter.formats.isEmpty() || track.fileExtension in filter.formats) &&
            (terms.isEmpty() || searchText(track).let { text -> terms.all { it in text } })
    }
}

internal fun Track.searchText(): String =
    listOfNotNull(title, artist, album, albumArtist, displayName, genre)
        .joinToString(" ")
        .normalizedForComparison()

/**
 * The songs in [order]. A missing value goes last in both directions, so it never crowds the top,
 * and ties end on the song id, so the order never depends on the order of the input.
 */
fun List<Track>.sorted(order: SortOrder, locale: Locale = Locale.getDefault()): List<Track> =
    sorted(order, trackCollator(locale))

private fun trackCollator(locale: Locale = Locale.getDefault()): Collator =
    Collator.getInstance(locale).apply { strength = Collator.PRIMARY }

/** Takes the collator so a caller that sorts many lists builds only one. */
private fun List<Track>.sorted(order: SortOrder, collator: Collator): List<Track> {
    val text =
        Comparator<String?> { a, b ->
            when {
                a.isNullOrBlank() && b.isNullOrBlank() -> 0
                a.isNullOrBlank() -> if (order.ascending) 1 else -1
                b.isNullOrBlank() -> if (order.ascending) -1 else 1
                else -> collator.compare(a, b)
            }
        }
    val year =
        Comparator<Int?> { a, b ->
            when {
                a == null && b == null -> 0
                a == null -> if (order.ascending) 1 else -1
                b == null -> if (order.ascending) -1 else 1
                else -> a.compareTo(b)
            }
        }
    val comparator: Comparator<Track> =
        when (order.sort) {
            TrackSort.Title -> compareBy<Track, String?>(text) { it.title }
            TrackSort.Artist ->
                compareBy<Track, String?>(text) { it.artist }
                    .thenBy(text) { it.album }
                    .thenBy(year) { it.year }
                    .thenBy { it.discNumber ?: 0 }
                    .thenBy { it.trackNumber ?: 0 }

            // The album artist and year keep albums with the same title apart.
            TrackSort.Album ->
                compareBy<Track, String?>(text) { it.album }
                    .thenBy(text) { it.albumArtist ?: it.artist }
                    .thenBy(year) { it.year }
                    .thenBy { it.discNumber ?: 0 }
                    .thenBy { it.trackNumber ?: 0 }

            TrackSort.FileName ->
                Comparator<Track> { a, b ->
                    naturalCompare(a.displayName, b.displayName, collator)
                }

            TrackSort.DateAdded -> compareBy<Track> { it.dateAddedEpochSeconds }
            TrackSort.DateModified -> compareBy<Track> { it.dateModifiedEpochSeconds }
            TrackSort.Duration -> compareBy<Track> { it.durationMs }
        }.thenBy { it.id.value }
    return sortedWith(if (order.ascending) comparator else comparator.reversed())
}

/**
 * Compares strings by treating digit runs as numbers so `"2 - B.mp3"` sorts before `"10 - A.mp3"`
 * and `"Track 02"` sorts right after `"Track 2"`. Non-digit segments are compared with [collator].
 *
 * Never returns 0 for distinct strings, making it safe for sorted sets and maps.
 */
internal fun naturalCompare(a: String, b: String, collator: Collator): Int {
    var i = 0
    var j = 0
    // Remember secondary differences such as "2" vs "02" to break ties if everything else matches.
    var tieBreak = 0
    while (i < a.length && j < b.length) {
        if (a[i].isDigit() && b[j].isDigit()) {
            // Leading zeros do not change a number's value, only the tie-break.
            val zerosStartI = i
            val zerosStartJ = j
            while (i < a.length && a[i].isZeroDigit()) i++
            while (j < b.length && b[j].isZeroDigit()) j++
            if (tieBreak == 0) tieBreak = (i - zerosStartI) - (j - zerosStartJ)

            val startI = i
            val startJ = j
            while (i < a.length && a[i].isDigit()) i++
            while (j < b.length && b[j].isDigit()) j++
            // Without leading zeros, a longer number is a larger one, however long it is.
            val byLength = (i - startI) - (j - startJ)
            if (byLength != 0) return byLength
            // When digit runs have equal length, compare digit values (not code points) so digits
            // from different scripts order properly.
            for (k in 0 until i - startI) {
                val byDigit = a[startI + k].digitToInt() - b[startJ + k].digitToInt()
                if (byDigit != 0) return byDigit
            }
        } else {
            val startI = i
            val startJ = j
            while (i < a.length && !a[i].isDigit()) i++
            while (j < b.length && !b[j].isDigit()) j++
            val byText = collator.compare(a.substring(startI, i), b.substring(startJ, j))
            if (byText != 0) return byText
        }
    }
    val byRest = (a.length - i) - (b.length - j)
    if (byRest != 0) return byRest
    if (tieBreak != 0) return tieBreak
    // Fall back to exact code-unit order when strings compare equal under the collator (for
    // example, differing only in case or accents).
    return a.compareTo(b)
}

private fun Char.isZeroDigit(): Boolean = isDigit() && digitToInt() == 0

/**
 * Albums by album artist and title, so two albums called "Greatest Hits" stay apart. MediaStore
 * names an untagged album after its folder and gives it one id for every artist in it, so neither
 * the id nor the title alone tells albums apart.
 *
 * Names are told apart as [groupingKey] does, the same way [artists] does. An album shows the
 * spelling most of its songs use.
 */
fun List<Track>.albums(): List<TrackCollection.Album> {
    val collator = Collator.getInstance()
    return filter { !it.album.isNullOrBlank() }
        .groupBy { albumKey(it) }
        .map { (key, tracks) -> buildAlbum(key, tracks) }
        .sortedWith(
            compareBy<TrackCollection.Album, String>(collator) { it.title }
                .thenBy(nullsLast(collator)) { it.artist }
                .thenBy { it.key }
        )
}

private fun buildAlbum(key: String, tracks: List<Track>): TrackCollection.Album {
    val ordered =
        tracks.sortedWith(
            compareBy<Track>({ it.discNumber ?: 0 }, { it.trackNumber ?: 0 }, { it.id.value })
        )
    return TrackCollection.Album(
        key = key,
        title = ordered.mapNotNull { it.album }.commonSpelling().orEmpty(),
        artist = ordered.mapNotNull { it.albumArtist ?: it.artist }.commonSpelling(),
        year = ordered.firstNotNullOfOrNull { it.year },
        tracks = ordered,
    )
}

private fun albumKey(track: Track): String =
    ItemKey.of(
        "album",
        (track.albumArtist ?: track.artist).orEmpty().groupingKey(),
        track.album!!.groupingKey(),
    )

private fun artistKey(artist: String): String = ItemKey.of("artist", artist.groupingKey())

private fun folderKey(folder: String): String = ItemKey.of("folder", folder)

/**
 * Artists by album artist when there is one, so features do not split an album's artist. An artist
 * shows the spelling most of its songs use.
 */
fun List<Track>.artists(): List<TrackCollection.Artist> {
    val titles = Collator.getInstance()
    val trackCollator = trackCollator()
    return filter { !(it.albumArtist ?: it.artist).isNullOrBlank() }
        .groupBy { artistKey((it.albumArtist ?: it.artist)!!) }
        .map { (key, tracks) -> buildArtist(key, tracks, trackCollator) }
        .sortedWith(
            compareBy<TrackCollection.Artist, String>(titles) { it.title }.thenBy { it.key }
        )
}

private fun buildArtist(
    key: String,
    tracks: List<Track>,
    collator: Collator,
): TrackCollection.Artist =
    TrackCollection.Artist(
        key = key,
        title = tracks.mapNotNull { it.albumArtist ?: it.artist }.commonSpelling().orEmpty(),
        tracks = tracks.sorted(SortOrder(TrackSort.Album), collator),
    )

fun List<Track>.folders(): List<TrackCollection.Folder> {
    val titles = Collator.getInstance()
    val trackCollator = trackCollator()
    return groupBy { it.folder.orEmpty() }
        .map { (folder, tracks) -> buildFolder(folderKey(folder), folder, tracks, trackCollator) }
        .sortedWith(
            compareBy<TrackCollection.Folder, String>(titles) { it.title }.thenBy { it.key }
        )
}

private fun buildFolder(
    key: String,
    folder: String,
    tracks: List<Track>,
    collator: Collator,
): TrackCollection.Folder =
    TrackCollection.Folder(
        key = key,
        title = folder.trimEnd('/').substringAfterLast('/').ifEmpty { folder.ifEmpty { "/" } },
        tracks = tracks.sorted(SortOrder(TrackSort.Title), collator),
    )

/**
 * Builds the single collection identified by [type] and [key], matching the grouping and track
 * ordering of [albums], [artists], and [folders] without allocating or sorting unrelated
 * collections. Returns `null` when no song matches.
 */
fun List<Track>.collection(type: CollectionType, key: String): TrackCollection? =
    when (type) {
        CollectionType.Album -> {
            val matched = filter { !it.album.isNullOrBlank() && albumKey(it) == key }
            if (matched.isEmpty()) null else buildAlbum(key, matched)
        }
        CollectionType.Artist -> {
            val matched = filter {
                val artist = it.albumArtist ?: it.artist
                !artist.isNullOrBlank() && artistKey(artist) == key
            }
            if (matched.isEmpty()) null else buildArtist(key, matched, trackCollator())
        }
        CollectionType.Folder -> {
            val matched = filter { folderKey(it.folder.orEmpty()) == key }
            if (matched.isEmpty()) {
                null
            } else {
                buildFolder(key, matched.first().folder.orEmpty(), matched, trackCollator())
            }
        }
    }

/**
 * The trimmed spelling most of [this] use. A tie goes to the smallest, so the result never depends
 * on the order of the input.
 */
private fun List<String>.commonSpelling(): String? = map {
    it.trim()
}
    .groupingBy { it }
    .eachCount()
    .entries
    .minWithOrNull(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
    ?.key
