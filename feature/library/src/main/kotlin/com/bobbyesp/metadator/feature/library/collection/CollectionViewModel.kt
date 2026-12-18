/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library.collection

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.LibraryFilterKind
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.common.StringProvider
import com.bobbyesp.metadator.core.domain.library.collection
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.CollectionType
import com.bobbyesp.metadator.core.model.SortOrder
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.model.TrackSort
import com.bobbyesp.metadator.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.feature.library.R
import com.bobbyesp.metadator.feature.library.reported
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.player.api.PlayerController
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

/**
 * Drives a single album, artist, or folder detail page without duplicating the full library
 * presentation, search index, or folder-visibility observers.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class CollectionViewModel(
    private val type: CollectionType,
    private val key: String,
    private val library: AudioLibrary,
    settings: SettingsRepository,
    private val player: PlayerController,
    private val strings: StringProvider,
    private val analytics: Analytics,
    private val dispatchers: AppDispatchers,
    private val savedState: SavedStateHandle,
) :
    BaseViewModel<CollectionIntent, CollectionState, Nothing>(
        initialCollectionState(type, savedState)
    ) {

    private data class Query(val needsAttentionOnly: Boolean, val sort: SortOrder)

    private data class Presented(val page: CollectionPage, val view: CollectionView?)

    private data class PlaybackSummary(
        val playingId: TrackId?,
        val active: Boolean,
        val running: Boolean,
    )

    private data class DisplaySettings(val showFileNames: Boolean, val colorFromCover: Boolean)

    private val query = MutableStateFlow(Query(currentState.needsAttentionOnly, currentState.sort))

    private val source: Source =
        when (type) {
            CollectionType.Album -> Source.Album
            CollectionType.Artist -> Source.Artist
            CollectionType.Folder -> Source.Folder
        }

    init {
        observeCollection()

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
            .map { DisplaySettings(it.showFileNames, it.colorEditorFromArtwork) }
            .distinctUntilChanged()
            .onEach { display ->
                setState {
                    copy(
                        showFileNames = display.showFileNames,
                        colorFromCover = display.colorFromCover,
                    )
                }
            }
            .launchIn(viewModelScope)
    }

    override fun handleIntent(intent: CollectionIntent) {
        when (intent) {
            is CollectionIntent.PlayAll -> playAll(intent.shuffle)
            is CollectionIntent.PlayTrack -> playTrack(intent.track)
            CollectionIntent.PlaySelection -> playSelection()
            CollectionIntent.ToggleNeedsAttention -> toggleNeedsAttention()
            is CollectionIntent.Sort -> selectSort(intent.sort)
            CollectionIntent.ToggleSortDirection -> toggleSortDirection()
            CollectionIntent.ClearFilters -> clearFilters()
            is CollectionIntent.ToggleSelection -> toggleSelection(intent.id)
            CollectionIntent.SelectAll -> selectAll()
            CollectionIntent.ClearSelection -> setState { copy(selection = emptySet()) }
        }
    }

    private fun observeCollection() {
        combine(library.observeTracks(), query) { tracks, currentQuery -> tracks to currentQuery }
            .mapLatest { (tracks, currentQuery) ->
                val found = tracks.collection(type, key)
                val page = collectionPage(found)
                val view = found?.let {
                    buildCollectionView(
                        collection = it,
                        needsAttentionOnly = currentQuery.needsAttentionOnly,
                        sort = currentQuery.sort,
                    )
                }
                Presented(page, view)
            }
            .flowOn(dispatchers.default)
            .conflate()
            .distinctUntilChanged()
            .onEach { presented ->
                setState {
                    val visibleIds =
                        if (selection.isEmpty() || presented.view == null) null
                        else
                            presented.view.visibleTracks.mapTo(
                                HashSet(presented.view.visibleTracks.size * 2)
                            ) {
                                it.id
                            }
                    copy(
                        page = presented.page,
                        view = presented.view,
                        selection =
                            when {
                                selection.isEmpty() -> selection
                                visibleIds == null -> emptySet()
                                else -> selection.filterTo(mutableSetOf()) { it in visibleIds }
                            },
                    )
                }
            }
            .catch { error ->
                if (error is OutOfMemoryError) throw error
                setState {
                    copy(page = CollectionPage.Missing, view = null, selection = emptySet())
                }
                showMessage(UiMessage(strings.get(R.string.library_load_failed)))
            }
            .launchIn(viewModelScope)
    }

    private fun playAll(shuffle: Boolean) {
        val queue = currentState.visibleTracks.ifEmpty { currentState.allTracks }
        if (queue.isEmpty()) return
        player.play(queue, startIndex = 0, shuffle = shuffle)
        analytics.log(AnalyticsEvent.PlaybackStart(source, queue.size, shuffle))
    }

    private fun playTrack(track: Track) {
        val queue = currentState.visibleTracks
        val index = queue.indexOfFirst { it.id == track.id }
        if (index >= 0) {
            player.play(queue, startIndex = index, shuffle = false)
            analytics.log(AnalyticsEvent.PlaybackStart(source, queue.size, shuffle = false))
        } else {
            val single = listOf(track)
            player.play(single, startIndex = 0, shuffle = false)
            analytics.log(AnalyticsEvent.PlaybackStart(source, single.size, shuffle = false))
        }
    }

    private fun playSelection() {
        val queue = currentState.selectedTracks
        if (queue.isEmpty()) return
        player.play(queue)
        analytics.log(AnalyticsEvent.PlaybackStart(Source.Selection, queue.size, shuffle = false))
        setState { copy(selection = emptySet()) }
    }

    private fun toggleNeedsAttention() {
        val next = !currentState.needsAttentionOnly
        savedState[KEY_NEEDS_ATTENTION] = next
        updateQuery { copy(needsAttentionOnly = next) }
        if (next) analytics.log(AnalyticsEvent.LibraryFilter(LibraryFilterKind.NeedsAttention))
    }

    private fun selectSort(sort: TrackSort) {
        if (!currentState.canSort || sort == currentState.sort.sort) return
        updateQuery { copy(sort = sort.let { selected -> this.sort.copy(sort = selected) }) }
        analytics.log(AnalyticsEvent.LibrarySort(sort.reported()))
    }

    private fun toggleSortDirection() {
        if (!currentState.canSort) return
        updateQuery { copy(sort = sort.copy(ascending = !sort.ascending)) }
    }

    private fun clearFilters() {
        if (!currentState.needsAttentionOnly) return
        savedState[KEY_NEEDS_ATTENTION] = false
        updateQuery { copy(needsAttentionOnly = false) }
    }

    private fun toggleSelection(id: TrackId) {
        setState {
            copy(selection = if (id in selection) selection - id else selection + id)
        }
    }

    private fun selectAll() {
        setState { copy(selection = visibleTracks.mapTo(mutableSetOf()) { it.id }) }
    }

    private fun updateQuery(transform: Query.() -> Query) {
        val previous = query.value
        query.update(transform)
        val updated = query.value
        if (updated.sort != previous.sort) {
            savedState[KEY_SORT] = updated.sort.sort.name
            savedState[KEY_ASCENDING] = updated.sort.ascending
        }
        setState {
            copy(needsAttentionOnly = updated.needsAttentionOnly, sort = updated.sort)
        }
    }

    private companion object {
        const val KEY_NEEDS_ATTENTION = "collection_needs_attention"
        const val KEY_SORT = "collection_sort"
        const val KEY_ASCENDING = "collection_ascending"

        fun initialCollectionState(
            type: CollectionType,
            savedState: SavedStateHandle,
        ): CollectionState {
            val defaultSort = defaultCollectionSort(type)
            val savedSort =
                savedState.get<String>(KEY_SORT)?.let { name ->
                    TrackSort.entries.firstOrNull { it.name == name }
                } ?: defaultSort.sort
            val ascending = savedState[KEY_ASCENDING] ?: defaultSort.ascending
            return CollectionState(
                type = type,
                needsAttentionOnly = savedState[KEY_NEEDS_ATTENTION] ?: false,
                sort = SortOrder(savedSort, ascending),
            )
        }
    }
}
