/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.library

import com.bobbyesp.metadator.core.model.SortOrder
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackCollection
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Each song's normalized search text, built once for a list of songs. Normalizing a song's fields
 * is the expensive part of a search, and it does not change from one keystroke to the next, while
 * the library changes rarely.
 */
class LibrarySearchIndex(tracks: List<Track>) {
    // Sorted arrays instead of a map, whose entry for each song would weigh as much as its text.
    private val ids: LongArray
    private val texts: Array<String>

    init {
        val ordered = tracks.sortedBy { it.id.value }
        ids = LongArray(ordered.size) { ordered[it].id.value }
        texts = Array(ordered.size) { ordered[it].searchText() }
    }

    fun textOf(track: Track): String {
        val index = ids.binarySearch(track.id.value)
        return if (index >= 0) texts[index] else track.searchText()
    }
}

/**
 * Derived library data that depends only on [tracks] and not on user filters or sort order.
 * Computed once per library update and compared by reference identity so downstream caches never
 * diff track lists.
 */
class LibrarySnapshot(val tracks: List<Track>) {
    /** Built on first use, so a library nobody searches never pays for it. */
    val searchIndex: LibrarySearchIndex by
        lazy(LazyThreadSafetyMode.PUBLICATION) { LibrarySearchIndex(tracks) }

    /** File extensions of the songs, sorted. */
    val formats: List<String> =
        tracks.map { it.fileExtension }.filter { it.isNotEmpty() }.distinct().sorted()

    val needsAttentionCount: Int = tracks.count { it.needsFixing }
}

/** What the screen shows for a [LibraryFilter] and a [SortOrder]. */
class LibraryView(
    val tracks: List<Track>,
    val albums: List<TrackCollection.Album>,
    val artists: List<TrackCollection.Artist>,
    val folders: List<TrackCollection.Folder>,
)

/**
 * Builds a [LibraryView] from a snapshot, filter, and sort order while caching the last visible
 * subset. Because albums, artists, and folders depend only on visible tracks and not their sort
 * order, changing the sort reuses them and only re-sorts tracks. Changing the filter or snapshot
 * rebuilds everything.
 *
 * Checks for cancellation between steps so a newer request drops stale work, and replaces the
 * cached entry atomically so concurrent coroutines stay safe.
 */
class LibraryPresenter {
    private class Visible(
        val snapshot: LibrarySnapshot,
        val filter: LibraryFilter,
        val tracks: List<Track>,
        val albums: List<TrackCollection.Album>,
        val artists: List<TrackCollection.Artist>,
        val folders: List<TrackCollection.Folder>,
    )

    @Volatile private var last: Visible? = null

    suspend fun present(
        snapshot: LibrarySnapshot,
        filter: LibraryFilter,
        sort: SortOrder,
    ): LibraryView {
        val cached = last?.takeIf { it.snapshot === snapshot && it.filter == filter }
        val visible =
            if (cached != null) {
                cached
            } else {
                // Release the superseded snapshot and its search index before allocating the next
                // view so two full-library presentations do not overlap on the heap.
                last = null
                build(snapshot, filter).also { last = it }
            }
        coroutineContext.ensureActive()
        return LibraryView(
            tracks = visible.tracks.sorted(sort),
            albums = visible.albums,
            artists = visible.artists,
            folders = visible.folders,
        )
    }

    private suspend fun build(snapshot: LibrarySnapshot, filter: LibraryFilter): Visible {
        val tracks =
            when {
                !filter.isActive -> snapshot.tracks
                filter.search.isBlank() -> snapshot.tracks.filtered(filter)
                else -> snapshot.tracks.filtered(filter, snapshot.searchIndex)
            }
        coroutineContext.ensureActive()
        val albums = tracks.albums()
        coroutineContext.ensureActive()
        val artists = tracks.artists()
        coroutineContext.ensureActive()
        val folders = tracks.folders()
        return Visible(snapshot, filter, tracks, albums, artists, folders)
    }
}
