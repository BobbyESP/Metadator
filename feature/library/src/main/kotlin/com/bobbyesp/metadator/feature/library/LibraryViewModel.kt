/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.AudioFormat
import com.bobbyesp.metadator.analytics.api.CrashContext
import com.bobbyesp.metadator.analytics.api.CrashKey
import com.bobbyesp.metadator.analytics.api.LibraryFilterKind
import com.bobbyesp.metadator.analytics.api.LibrarySearchResult
import com.bobbyesp.metadator.analytics.api.LibrarySize
import com.bobbyesp.metadator.analytics.api.LibrarySortKind
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.common.StringProvider
import com.bobbyesp.metadator.core.domain.analytics.LibraryProfiler
import com.bobbyesp.metadator.core.domain.library.LibraryFilter
import com.bobbyesp.metadator.core.domain.library.LibraryPresenter
import com.bobbyesp.metadator.core.domain.library.LibrarySnapshot
import com.bobbyesp.metadator.core.domain.library.LibraryView
import com.bobbyesp.metadator.core.domain.library.ObserveAllFoldersHiddenUseCase
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.SortOrder
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.model.TrackSort
import com.bobbyesp.metadator.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.player.api.PlayerController
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update

class LibraryViewModel(
    private val library: AudioLibrary,
    private val allFoldersHidden: ObserveAllFoldersHiddenUseCase,
    settings: SettingsRepository,
    private val player: PlayerController,
    private val strings: StringProvider,
    private val analytics: Analytics,
    private val profiler: LibraryProfiler,
    private val crashContext: CrashContext,
    private val dispatchers: AppDispatchers,
    private val savedState: SavedStateHandle,
) :
    BaseViewModel<LibraryIntent, LibraryState, Nothing>(
        LibraryState(
            tab =
                savedState.get<String>(KEY_TAB)?.let { name ->
                    LibraryTab.entries.firstOrNull { it.name == name }
                } ?: LibraryTab.Songs,
            filter = LibraryFilter(search = savedState[KEY_SEARCH] ?: ""),
            sort =
                SortOrder(
                    sort =
                        savedState.get<String>(KEY_SORT)?.let { name ->
                            TrackSort.entries.firstOrNull { it.name == name }
                        } ?: TrackSort.Title,
                    ascending = savedState[KEY_ASCENDING] ?: true,
                ),
        )
    ) {
    private val query = MutableStateFlow(Query(currentState.filter, currentState.sort))
    private val presenter = LibraryPresenter()
    private var started = false
    private var tracksLoaded = false
    private var foldersLoaded = false
    private var observing: Job? = null
    private var observingFolders: Job? = null
    private var refreshJob: Job? = null
    private var searchReport: Job? = null

    private data class Query(val filter: LibraryFilter, val sort: SortOrder)

    private data class PlaybackSummary(
        val playingId: TrackId?,
        val active: Boolean,
        val running: Boolean,
    )

    init {
        player.state
            .map { PlaybackSummary(it.current?.id, it.isActive, it.isPlaying) }
            .distinctUntilChanged()
            .onEach { playback ->
                setState {
                    copy(
                        playingId = playback.playingId,
                        playerActive = playback.active,
                        playbackRunning = playback.running,
                    )
                }
            }
            .launchIn(viewModelScope)
        settings.settings
            .map { it.showFileNames to it.colorEditorFromArtwork }
            .distinctUntilChanged()
            .onEach { (show, color) ->
                setState { copy(showFileNames = show, colorFromCover = color) }
            }
            .launchIn(viewModelScope)
    }

    override fun handleIntent(intent: LibraryIntent) {
        when (intent) {
            LibraryIntent.Start -> startObserving()
            is LibraryIntent.PermissionAnswered ->
                analytics.log(AnalyticsEvent.PermissionAnswered(intent.result))

            is LibraryIntent.Search -> {
                if (intent.query == currentState.filter.search) return
                savedState[KEY_SEARCH] = intent.query
                updateQuery { copy(filter = filter.copy(search = intent.query)) }
                reportSearch()
            }

            is LibraryIntent.SelectTab -> {
                if (intent.tab == currentState.tab) return
                savedState[KEY_TAB] = intent.tab.name
                setState { copy(tab = intent.tab, selection = emptySet()) }
            }

            LibraryIntent.ToggleNeedsAttention -> {
                updateQuery { copy(filter = filter.copy(needsAttention = !filter.needsAttention)) }
                if (currentState.filter.needsAttention) {
                    analytics.log(AnalyticsEvent.LibraryFilter(LibraryFilterKind.NeedsAttention))
                }
            }

            is LibraryIntent.ToggleFormat -> {
                updateQuery {
                    val formats = filter.formats
                    copy(
                        filter =
                            filter.copy(
                                formats =
                                    if (intent.format in formats) formats - intent.format
                                    else formats + intent.format
                            )
                    )
                }
                if (intent.format in currentState.filter.formats) {
                    analytics.log(
                        AnalyticsEvent.LibraryFilter(
                            LibraryFilterKind.Format,
                            AudioFormat.of(intent.format),
                        )
                    )
                }
            }

            is LibraryIntent.Sort -> {
                if (intent.sort == currentState.sort.sort) return
                updateQuery { copy(sort = sort.copy(sort = intent.sort)) }
                analytics.log(AnalyticsEvent.LibrarySort(intent.sort.reported()))
            }

            LibraryIntent.ToggleSortDirection ->
                updateQuery { copy(sort = sort.copy(ascending = !sort.ascending)) }

            LibraryIntent.ClearFilters ->
                updateQuery { copy(filter = LibraryFilter(search = filter.search)) }

            is LibraryIntent.ToggleSelection ->
                setState {
                    copy(
                        selection =
                            if (intent.id in selection) selection - intent.id
                            else selection + intent.id
                    )
                }

            LibraryIntent.SelectAll ->
                setState { copy(selection = tracks.mapTo(mutableSetOf()) { it.id }) }

            LibraryIntent.ClearSelection -> setState { copy(selection = emptySet()) }
            LibraryIntent.Refresh -> refresh()
            is LibraryIntent.Play -> {
                val queue = currentState.tracks
                val index = queue.indexOfFirst { it.id == intent.track.id }
                if (index >= 0) {
                    player.play(queue, startIndex = index)
                    reportPlayback(Source.Library, queue)
                } else {
                    val single = listOf(intent.track)
                    player.play(single, startIndex = 0)
                    reportPlayback(Source.Library, single)
                }
            }

            is LibraryIntent.PlayAll -> {
                val queue = currentState.tracks
                if (queue.isEmpty()) return
                player.play(queue, 0, shuffle = intent.shuffle)
                reportPlayback(Source.Library, queue, intent.shuffle)
            }

            LibraryIntent.PlaySelection -> {
                val queue = currentState.selectedTracks
                if (queue.isEmpty()) return
                player.play(queue)
                reportPlayback(Source.Selection, queue)
                setState { copy(selection = emptySet()) }
            }
        }
    }

    private fun reportPlayback(source: Source, queue: List<Track>, shuffle: Boolean = false) {
        if (queue.isEmpty()) return
        analytics.log(AnalyticsEvent.PlaybackStart(source, queue.size, shuffle))
    }

    /** Logs the search result after input settles so we do not report per-keystroke events. */
    private fun reportSearch() {
        searchReport?.cancel()
        if (currentState.filter.search.isBlank()) return
        searchReport = launch {
            delay(SEARCH_SETTLES)
            val state = currentState
            if (state.totalTracks == 0) return@launch
            val result =
                if (state.tracks.isEmpty()) LibrarySearchResult.Empty else LibrarySearchResult.Found
            analytics.log(AnalyticsEvent.LibrarySearch(result))
        }
    }

    private fun updateQuery(transform: Query.() -> Query) {
        val previous = query.value
        query.update(transform)
        val updated = query.value
        if (updated.sort != previous.sort) {
            savedState[KEY_SORT] = updated.sort.sort.name
            savedState[KEY_ASCENDING] = updated.sort.ascending
        }
        setState { copy(filter = updated.filter, sort = updated.sort) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun startObserving() {
        started = true
        if (observingFolders?.isActive != true) {
            observingFolders =
                allFoldersHidden()
                    .catch { emit(false) }
                    .onEach { hidden ->
                        foldersLoaded = true
                        setState {
                            copy(
                                allFoldersHidden = hidden,
                                loading = loading && !tracksLoaded,
                            )
                        }
                    }
                    .launchIn(viewModelScope)
        }
        if (observing?.isActive == true) return
        observing =
            combine(
                    library.observeTracks().map { tracks ->
                        profiler.onLibrary(tracks)
                        LibrarySnapshot(tracks)
                    },
                    query,
                ) { snapshot, currentQuery ->
                    Inputs(snapshot, currentQuery)
                }
                // Cancel any in-flight library presentation when a newer query or snapshot arrives.
                .mapLatest { present(it) }
                .flowOn(dispatchers.default)
                // Keep only the latest presentation waiting for the main thread because each one
                // holds the entire library.
                .conflate()
                .catch { error ->
                    // Rethrow OutOfMemoryError so the crash is reported instead of silently
                    // aborting library loading on a full heap.
                    if (error is OutOfMemoryError) throw error
                    setState { copy(loading = false) }
                    showMessage(UiMessage(strings.get(R.string.library_load_failed)))
                }
                .onEach { applyPresented(it) }
                .launchIn(viewModelScope)
    }

    private data class Inputs(val snapshot: LibrarySnapshot, val query: Query)

    private class Presented(
        val snapshot: LibrarySnapshot,
        val view: LibraryView,
        val visibleIds: Set<TrackId>?,
        val prunedFormats: Set<String>?,
    )

    /** Computes the filtered and sorted library view off the main thread. */
    private suspend fun present(inputs: Inputs): Presented {
        val (snapshot, currentQuery) = inputs
        val prunedFormats = pruneFormats(currentQuery.filter.formats, snapshot)
        val effectiveFilter =
            if (prunedFormats != null) currentQuery.filter.copy(formats = prunedFormats)
            else currentQuery.filter
        val view = presenter.present(snapshot, effectiveFilter, currentQuery.sort)
        crashContext.set(CrashKey.Library(LibrarySize.of(snapshot.tracks.size)))
        crashContext.set(CrashKey.HeapUsed.now())
        val visibleIds =
            if (currentState.selection.isNotEmpty()) {
                view.tracks.mapTo(HashSet(view.tracks.size * 2)) { it.id }
            } else {
                null
            }
        return Presented(
            snapshot = snapshot,
            view = view,
            visibleIds = visibleIds,
            prunedFormats = prunedFormats,
        )
    }

    /**
     * Drops format filters that no longer have a visible chip (because the format vanished or the
     * library dropped to a single format), preventing invisible filters from trapping the user.
     */
    private fun pruneFormats(selected: Set<String>, snapshot: LibrarySnapshot): Set<String>? {
        if (selected.isEmpty() || snapshot.tracks.isEmpty()) return null
        if (snapshot.formats.size <= 1) return emptySet()
        val available = snapshot.formats.toHashSet()
        val kept = selected.filterTo(LinkedHashSet()) { it in available }
        return if (kept.size == selected.size) null else kept
    }

    private fun applyPresented(presented: Presented) {
        tracksLoaded = true
        val snapshot = presented.snapshot
        if (presented.prunedFormats != null) {
            val allowed =
                if (snapshot.formats.size <= 1) emptySet() else snapshot.formats.toHashSet()
            query.update { current ->
                val kept =
                    if (allowed.isEmpty()) emptySet()
                    else current.filter.formats.filterTo(LinkedHashSet()) { it in allowed }
                if (kept == current.filter.formats) current
                else current.copy(filter = current.filter.copy(formats = kept))
            }
        }
        val stillWaitingForFolders = snapshot.tracks.isEmpty() && !foldersLoaded
        setState {
            copy(
                loading = stillWaitingForFolders,
                totalTracks = snapshot.tracks.size,
                view = presented.view,
                filter = query.value.filter,
                formats = snapshot.formats,
                needsAttentionCount = snapshot.needsAttentionCount,
                selection =
                    when {
                        selection.isEmpty() -> selection
                        presented.visibleIds != null ->
                            selection.filterTo(mutableSetOf()) { it in presented.visibleIds }
                        else -> {
                            val ids =
                                presented.view.tracks.mapTo(
                                    HashSet(presented.view.tracks.size * 2)
                                ) {
                                    it.id
                                }
                            selection.filterTo(mutableSetOf()) { it in ids }
                        }
                    },
            )
        }
    }

    private fun refresh() {
        if (started && observing?.isActive != true) startObserving()
        if (currentState.refreshing || refreshJob?.isActive == true) return
        setState { copy(refreshing = true) }
        refreshJob =
            launch(
                onError = {
                    setState { copy(refreshing = false) }
                    showMessage(UiMessage(strings.get(R.string.library_load_failed)))
                }
            ) {
                try {
                    library.refresh()
                } finally {
                    setState { copy(refreshing = false) }
                }
            }
    }

    private companion object {
        const val KEY_TAB = "tab"
        const val KEY_SEARCH = "search"
        const val KEY_SORT = "sort"
        const val KEY_ASCENDING = "ascending"
        val SEARCH_SETTLES = 2.seconds
    }
}

internal fun TrackSort.reported(): LibrarySortKind =
    when (this) {
        TrackSort.Title -> LibrarySortKind.Title
        TrackSort.Artist -> LibrarySortKind.Artist
        TrackSort.Album -> LibrarySortKind.Album
        TrackSort.FileName -> LibrarySortKind.FileName
        TrackSort.DateAdded -> LibrarySortKind.DateAdded
        TrackSort.DateModified -> LibrarySortKind.DateModified
        TrackSort.Duration -> LibrarySortKind.Duration
    }
