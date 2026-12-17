/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library

import androidx.lifecycle.viewModelScope
import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.common.StringProvider
import com.bobbyesp.metadator.core.domain.library.collection
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.CollectionType
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.player.api.PlayerController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach

internal data class CollectionState(
    val page: CollectionPage = CollectionPage.Loading,
    val playingId: TrackId? = null,
    val playbackRunning: Boolean = false,
    val showFileNames: Boolean = false,
    val colorFromCover: Boolean = true,
)

internal sealed interface CollectionIntent {
    data class Play(val tracks: List<Track>, val index: Int, val shuffle: Boolean) :
        CollectionIntent
}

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
) : BaseViewModel<CollectionIntent, CollectionState, Nothing>(CollectionState()) {

    private data class PlaybackSummary(val playingId: TrackId?, val running: Boolean)

    private data class DisplaySettings(val showFileNames: Boolean, val colorFromCover: Boolean)

    private val source: Source =
        when (type) {
            CollectionType.Album -> Source.Album
            CollectionType.Artist -> Source.Artist
            CollectionType.Folder -> Source.Folder
        }

    init {
        observeCollection()

        player.state
            .map { PlaybackSummary(it.current?.id, it.isPlaying) }
            .distinctUntilChanged()
            .onEach { playback ->
                setState {
                    copy(playingId = playback.playingId, playbackRunning = playback.running)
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
            is CollectionIntent.Play -> play(intent.tracks, intent.index, intent.shuffle)
        }
    }

    private fun observeCollection() {
        library
            .observeTracks()
            .mapLatest { tracks -> collectionPage(tracks.collection(type, key)) }
            .flowOn(dispatchers.default)
            .conflate()
            .distinctUntilChanged()
            .onEach { page -> setState { copy(page = page) } }
            .catch { error ->
                if (error is OutOfMemoryError) throw error
                setState { copy(page = CollectionPage.Missing) }
                showMessage(UiMessage(strings.get(R.string.library_load_failed)))
            }
            .launchIn(viewModelScope)
    }

    private fun play(tracks: List<Track>, index: Int, shuffle: Boolean) {
        if (tracks.isEmpty()) return
        player.play(tracks, index.coerceIn(tracks.indices), shuffle)
        analytics.log(AnalyticsEvent.PlaybackStart(source, tracks.size, shuffle))
    }
}
