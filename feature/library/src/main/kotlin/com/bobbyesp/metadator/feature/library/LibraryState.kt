/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library

import com.bobbyesp.metadator.analytics.api.PermissionResult
import com.bobbyesp.metadator.core.domain.library.LibraryFilter
import com.bobbyesp.metadator.core.domain.library.LibraryView
import com.bobbyesp.metadator.core.model.SortOrder
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackCollection
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.model.TrackSort

enum class LibraryTab {
    Songs,
    Albums,
    Artists,
    Folders,
}

data class LibraryState(
    val loading: Boolean = true,
    val totalTracks: Int = 0,
    /** True when the device has audio files, but every folder containing them is excluded. */
    val allFoldersHidden: Boolean = false,
    /**
     * Visible songs and collections, compared by reference identity because deep-comparing a large
     * library on every state emission stalls the main thread.
     */
    val view: LibraryView = EmptyView,
    val tab: LibraryTab = LibraryTab.Songs,
    val filter: LibraryFilter = LibraryFilter(),
    val sort: SortOrder = SortOrder(),
    val showFileNames: Boolean = false,
    /** Whether album and artist pages derive their accent colors from cover artwork. */
    val colorFromCover: Boolean = true,
    val formats: List<String> = emptyList(),
    val needsAttentionCount: Int = 0,
    val selection: Set<TrackId> = emptySet(),
    val refreshing: Boolean = false,
    val playingId: TrackId? = null,
    val playerActive: Boolean = false,
    val playbackRunning: Boolean = false,
) {
    val tracks: List<Track>
        get() = view.tracks

    val albums: List<TrackCollection.Album>
        get() = view.albums

    val artists: List<TrackCollection.Artist>
        get() = view.artists

    val folders: List<TrackCollection.Folder>
        get() = view.folders

    val selecting: Boolean
        get() = selection.isNotEmpty()

    val selectedTracks: List<Track>
        get() = tracks.filter { it.id in selection }
}

private val EmptyView = LibraryView(emptyList(), emptyList(), emptyList(), emptyList())

sealed interface LibraryIntent {
    data object Start : LibraryIntent

    /** The user answered the permission prompt. */
    data class PermissionAnswered(val result: PermissionResult) : LibraryIntent

    data class Search(val query: String) : LibraryIntent

    data class SelectTab(val tab: LibraryTab) : LibraryIntent

    data object ToggleNeedsAttention : LibraryIntent

    data class ToggleFormat(val format: String) : LibraryIntent

    data class Sort(val sort: TrackSort) : LibraryIntent

    data object ToggleSortDirection : LibraryIntent

    data object ClearFilters : LibraryIntent

    data class ToggleSelection(val id: TrackId) : LibraryIntent

    data object SelectAll : LibraryIntent

    data object ClearSelection : LibraryIntent

    data object Refresh : LibraryIntent

    data class Play(val track: Track) : LibraryIntent

    data class PlayAll(val shuffle: Boolean) : LibraryIntent

    data object PlaySelection : LibraryIntent
}
