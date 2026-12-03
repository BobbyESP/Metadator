/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.library

import com.bobbyesp.metadator.core.model.SortOrder
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackCollection
import com.bobbyesp.metadator.core.model.TrackId
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Each song's normalized search text, built once for a list of songs. Normalizing a song's fields
 * is the expensive part of a search, and it does not change from one keystroke to the next, while
 * the library changes rarely.
 */
class LibrarySearchIndex(tracks: List<Track>) {
    private val texts: Map<TrackId, String> =
        HashMap<TrackId, String>(tracks.size * 2).apply {
            for (track in tracks) put(track.id, track.searchText())
        }

    fun textOf(track: Track): String = texts[track.id] ?: track.searchText()
}

/**
 * What the library screen derives from the songs alone, not from what the user asked for: computed
 * once when the library changes, then shared by every query made against it. A snapshot is told
 * apart from another by identity, so the caches that depend on it never compare lists.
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
 * Turns a snapshot, a filter and a sort into a [LibraryView], remembering the last visible set. The
 * albums, artists and folders depend on which songs are visible and never on their order, so a
 * change of sort only reorders the songs and reuses them. A change of filter or of snapshot builds
 * everything again.
 *
 * Checks for cancellation between steps, so a newer request can drop the work of an older one. Safe
 * to call from several coroutines: the cache is replaced as a whole.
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
        val visible =
            last?.takeIf { it.snapshot === snapshot && it.filter == filter }
                ?: build(snapshot, filter).also { last = it }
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
