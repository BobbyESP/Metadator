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
import com.bobbyesp.metadator.analytics.api.PermissionResult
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
import com.bobbyesp.metadator.core.model.TrackCollection
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.model.TrackSort
import com.bobbyesp.metadator.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.feature.library.chrome.reported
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

class LibraryViewModel(
    private val library: AudioLibrary,
    private val allFoldersHidden: ObserveAllFoldersHiddenUseCase,
    private val settings: SettingsRepository,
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
    private var observing: Job? = null
    private var searchReport: Job? = null

    private data class Query(val filter: LibraryFilter, val sort: SortOrder)

    init {
        player.state
            .onEach { playback ->
                setState {
                    copy(
                        playingId = playback.current?.id,
                        playerActive = playback.isActive,
                        playbackRunning = playback.isPlaying,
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
                savedState[KEY_SEARCH] = intent.query
                updateQuery { copy(filter = filter.copy(search = intent.query)) }
                reportSearch()
            }

            is LibraryIntent.SelectTab -> {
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
                player.play(queue, startIndex = queue.indexOf(intent.track).coerceAtLeast(0))
                reportPlayback(Source.Library, queue)
            }

            is LibraryIntent.PlayAll -> {
                val queue = currentState.tracks
                player.play(queue, 0, shuffle = intent.shuffle)
                reportPlayback(Source.Library, queue, intent.shuffle)
            }

            LibraryIntent.PlaySelection -> {
                val queue = currentState.selectedTracks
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
        query.update(transform)
        savedState[KEY_SORT] = query.value.sort.sort.name
        savedState[KEY_ASCENDING] = query.value.sort.ascending
        setState { copy(filter = query.value.filter, sort = query.value.sort) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun startObserving() {
        if (observing?.isActive == true) return
        observing =
            combine(
                    library.observeTracks().map { tracks ->
                        profiler.onLibrary(tracks)
                        LibrarySnapshot(tracks)
                    },
                    allFoldersHidden().catch { emit(false) },
                    query,
                ) { snapshot, hidden, query ->
                    Inputs(snapshot, hidden, query)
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
                .onEach { presented -> setState { presented(this) } }
                .launchIn(viewModelScope)
    }

    private data class Inputs(val snapshot: LibrarySnapshot, val hidden: Boolean, val query: Query)

    /** Computes the filtered and sorted library view off the main thread. */
    private suspend fun present(inputs: Inputs): LibraryState.() -> LibraryState {
        val (snapshot, hidden, query) = inputs
        val view = presenter.present(snapshot, query.filter, query.sort)
        crashContext.set(CrashKey.Library(LibrarySize.of(snapshot.tracks.size)))
        crashContext.set(CrashKey.HeapUsed.now())
        val visibleIds =
            if (currentState.selection.isNotEmpty()) {
                view.tracks.mapTo(HashSet(view.tracks.size * 2)) { it.id }
            } else {
                null
            }
        return {
            copy(
                loading = false,
                totalTracks = snapshot.tracks.size,
                allFoldersHidden = hidden,
                view = view,
                formats = snapshot.formats,
                needsAttentionCount = snapshot.needsAttentionCount,
                selection =
                    when {
                        selection.isEmpty() -> selection
                        visibleIds != null ->
                            selection.filterTo(mutableSetOf()) { it in visibleIds }
                        else -> {
                            val ids = view.tracks.mapTo(HashSet(view.tracks.size * 2)) { it.id }
                            selection.filterTo(mutableSetOf()) { it in ids }
                        }
                    },
            )
        }
    }

    private fun refresh() {
        launch {
            setState { copy(refreshing = true) }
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

private fun TrackSort.reported(): LibrarySortKind =
    when (this) {
        TrackSort.Title -> LibrarySortKind.Title
        TrackSort.Artist -> LibrarySortKind.Artist
        TrackSort.Album -> LibrarySortKind.Album
        TrackSort.FileName -> LibrarySortKind.FileName
        TrackSort.DateAdded -> LibrarySortKind.DateAdded
        TrackSort.DateModified -> LibrarySortKind.DateModified
        TrackSort.Duration -> LibrarySortKind.Duration
    }
