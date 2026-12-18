/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library.collection

import androidx.compose.runtime.Immutable
import com.bobbyesp.metadator.core.common.formatDuration
import com.bobbyesp.metadator.core.common.groupingKey
import com.bobbyesp.metadator.core.domain.library.albums
import com.bobbyesp.metadator.core.domain.library.needsFixing
import com.bobbyesp.metadator.core.domain.library.sorted
import com.bobbyesp.metadator.core.model.CollectionType
import com.bobbyesp.metadator.core.model.SortOrder
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackCollection
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.model.TrackSort
import com.bobbyesp.metadator.core.navigation.Collection
import com.bobbyesp.metadator.core.navigation.CollectionPreview

internal sealed interface CollectionPage {
    data object Loading : CollectionPage

    /**
     * The library loaded and holds no collection with the page's key, for instance after an edit.
     */
    data object Missing : CollectionPage

    data class Ready(val collection: TrackCollection) : CollectionPage
}

internal fun collectionPage(collection: TrackCollection?): CollectionPage =
    collection?.let(CollectionPage::Ready) ?: CollectionPage.Missing

/**
 * Header summary for a collection page, populated immediately from [CollectionPreview] while
 * loading.
 */
@Immutable
internal data class CollectionHeaderData(
    val type: CollectionType,
    val key: String,
    val title: String,
    val subtitle: String?,
    val year: Int?,
    val songs: Int,
    val albumCount: Int,
    val totalDurationMs: Long,
    val artwork: String?,
    val collageCovers: List<String>,
)

/** One disc section inside a multi-disc album. */
@Immutable internal data class CollectionDiscGroup(val discNumber: Int?, val tracks: List<Track>)

/** Pre-computed presentation model built off the main thread for a loaded [TrackCollection]. */
@Immutable
internal data class CollectionView(
    val collection: TrackCollection,
    val header: CollectionHeaderData,
    val allTracks: List<Track>,
    val visibleTracks: List<Track>,
    val discGroups: List<CollectionDiscGroup>,
    val artistAlbums: List<TrackCollection.Album>,
    val needsAttentionCount: Int,
)

internal data class CollectionState(
    val type: CollectionType = CollectionType.Album,
    val page: CollectionPage = CollectionPage.Loading,
    val view: CollectionView? = null,
    val needsAttentionOnly: Boolean = false,
    val sort: SortOrder = defaultCollectionSort(type),
    val selection: Set<TrackId> = emptySet(),
    val playingId: TrackId? = null,
    val playerActive: Boolean = false,
    val playbackRunning: Boolean = false,
    val showFileNames: Boolean = false,
    /** Null until settings load so artwork-disabled users never see an initial theme flash. */
    val colorFromCover: Boolean? = null,
) {
    val selecting: Boolean
        get() = selection.isNotEmpty()

    val allTracks: List<Track>
        get() = view?.allTracks.orEmpty()

    val visibleTracks: List<Track>
        get() = view?.visibleTracks.orEmpty()

    val selectedTracks: List<Track>
        get() = visibleTracks.filter { it.id in selection }

    val canSort: Boolean
        get() = type != CollectionType.Album

    val needsAttentionCount: Int
        get() = view?.needsAttentionCount ?: 0
}

internal sealed interface CollectionIntent {
    data class PlayAll(val shuffle: Boolean) : CollectionIntent

    data class PlayTrack(val track: Track) : CollectionIntent

    data object PlaySelection : CollectionIntent

    data object ToggleNeedsAttention : CollectionIntent

    data class Sort(val sort: TrackSort) : CollectionIntent

    data object ToggleSortDirection : CollectionIntent

    data object ClearFilters : CollectionIntent

    data class ToggleSelection(val id: TrackId) : CollectionIntent

    data object SelectAll : CollectionIntent

    data object ClearSelection : CollectionIntent
}

internal fun defaultCollectionSort(type: CollectionType): SortOrder =
    when (type) {
        CollectionType.Artist -> SortOrder(TrackSort.Album)
        CollectionType.Folder -> SortOrder(TrackSort.Title)
        CollectionType.Album -> SortOrder(TrackSort.Album)
    }

internal val TrackCollection.type: CollectionType
    get() =
        when (this) {
            is TrackCollection.Album -> CollectionType.Album
            is TrackCollection.Artist -> CollectionType.Artist
            is TrackCollection.Folder -> CollectionType.Folder
        }

internal fun TrackCollection.subtitle(): String? =
    (this as? TrackCollection.Album)?.let {
        listOfNotNull(it.artist, it.year?.toString()).joinToString(" · ").ifEmpty { null }
    }

internal fun TrackCollection.preview(accent: Int?) =
    CollectionPreview(
        artwork = artworkRef?.uri,
        subtitle = subtitle(),
        songs = tracks.size,
        accent = accent,
    )

/** Up to four different covers of the collection's songs, for a collage. */
internal fun TrackCollection.collageCovers(): List<String> =
    tracks.asSequence().mapNotNull { it.artworkRef?.uri }.distinct().take(MaxCollageCovers).toList()

/** Builds the complete [CollectionView] off the main thread. */
internal fun buildCollectionView(
    collection: TrackCollection,
    needsAttentionOnly: Boolean,
    sort: SortOrder,
): CollectionView {
    val allTracks = collection.tracks
    val needsAttentionCount = allTracks.count { it.needsFixing }
    val filtered = if (needsAttentionOnly) allTracks.filter { it.needsFixing } else allTracks
    // Album track order is governed by disc/track numbers rather than arbitrary sort orders.
    val visibleTracks = if (collection is TrackCollection.Album) filtered else filtered.sorted(sort)
    val discGroups =
        if (collection is TrackCollection.Album) buildDiscGroups(visibleTracks) else emptyList()
    val artistAlbums = if (collection is TrackCollection.Artist) allTracks.albums() else emptyList()
    val totalDurationMs = allTracks.sumOf { it.durationMs.coerceAtLeast(0L) }
    val subtitle =
        when (collection) {
            is TrackCollection.Album -> collection.artist
            is TrackCollection.Folder ->
                allTracks.firstNotNullOfOrNull { it.folder?.trimEnd('/')?.ifEmpty { null } }
            is TrackCollection.Artist -> null
        }
    val header =
        CollectionHeaderData(
            type = collection.type,
            key = collection.key,
            title = collection.title,
            subtitle = subtitle,
            year = (collection as? TrackCollection.Album)?.year,
            songs = allTracks.size,
            albumCount = artistAlbums.size,
            totalDurationMs = totalDurationMs,
            artwork = collection.artworkRef?.uri,
            collageCovers = collection.collageCovers(),
        )
    return CollectionView(
        collection = collection,
        header = header,
        allTracks = allTracks,
        visibleTracks = visibleTracks,
        discGroups = discGroups,
        artistAlbums = artistAlbums,
        needsAttentionCount = needsAttentionCount,
    )
}

/** Splits album tracks into disc sections only when at least two distinct discs exist. */
private fun buildDiscGroups(tracks: List<Track>): List<CollectionDiscGroup> {
    val distinctDiscs = tracks.mapNotNullTo(HashSet()) { it.discNumber }
    if (distinctDiscs.size <= 1) return emptyList()
    val grouped = tracks.groupBy { it.discNumber }
    val numbered =
        grouped.entries
            .filter { it.key != null }
            .sortedBy { it.key }
            .map { (disc, list) -> CollectionDiscGroup(disc, list) }
    val unnumbered = grouped[null]?.let { listOf(CollectionDiscGroup(null, it)) }.orEmpty()
    return numbered + unnumbered
}

/** Returns the loaded header when ready, or a preview header from [key] so frame 1 is complete. */
internal fun collectionHeader(key: Collection, view: CollectionView?): CollectionHeaderData {
    if (view != null) return view.header
    val (previewSubtitle, previewYear) =
        if (key.type == CollectionType.Album) parsePreviewSubtitle(key.preview.subtitle)
        else null to null
    return CollectionHeaderData(
        type = key.type,
        key = key.key,
        title = key.title,
        subtitle = previewSubtitle,
        year = previewYear,
        songs = key.preview.songs,
        albumCount = 0,
        totalDurationMs = 0L,
        artwork = key.preview.artwork,
        collageCovers = listOfNotNull(key.preview.artwork),
    )
}

private fun parsePreviewSubtitle(subtitle: String?): Pair<String?, Int?> {
    if (subtitle.isNullOrBlank()) return null to null
    val parts = subtitle.split(" · ")
    val tailYear = parts.lastOrNull()?.toIntOrNull()?.takeIf { parts.size > 1 && it in 1000..9999 }
    return if (tailYear != null) {
        parts.dropLast(1).joinToString(" · ").ifBlank { null } to tailYear
    } else {
        subtitle to null
    }
}

/**
 * Formats an album track's supporting line without repeating the album name, showing the track
 * artist only when it differs from the album artist.
 */
internal fun albumTrackSubtitle(track: Track, albumArtist: String?): String {
    val trackArtist = track.artist?.takeIf { it.isNotBlank() }
    val showArtist =
        trackArtist != null &&
            (albumArtist.isNullOrBlank() || trackArtist.groupingKey() != albumArtist.groupingKey())
    val duration = track.durationMs.takeIf { it > 0L }?.let(::formatDuration)
    return listOfNotNull(trackArtist.takeIf { showArtist }, duration).joinToString(" · ")
}

private const val MaxCollageCovers = 4
