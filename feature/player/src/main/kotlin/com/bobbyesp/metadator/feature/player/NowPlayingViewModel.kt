/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player

import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.LyricsKind
import com.bobbyesp.metadator.analytics.api.LyricsLayout
import com.bobbyesp.metadator.core.domain.lyrics.LoadLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.LyricsEditorBridge
import com.bobbyesp.metadator.core.domain.lyrics.TrackLyrics
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.ImmersiveLyricsInfo
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.ui.artwork.ArtworkAccentSource
import com.bobbyesp.metadator.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val playerModule = module { viewModelOf(::NowPlayingViewModel) }

/**
 * Track details read directly from the audio file for the full player, beyond what the media
 * library provides.
 *
 * @param ref the track these details belong to
 * @param lyrics null while loading
 * @param accent the cover's accent color as an ARGB int, or null if unavailable
 * @param immersiveLyricsInfo whether and where track info stays visible in fullscreen lyrics mode
 */
internal data class NowPlayingState(
    val ref: ContentRef? = null,
    val lyrics: TrackLyrics? = null,
    val accent: Int? = null,
    val immersiveLyricsInfo: ImmersiveLyricsInfo = ImmersiveLyricsInfo.Side,
)

internal sealed interface NowPlayingIntent {
    /** [track] started playing, or the player was reopened on it. */
    data class Show(val track: Track) : NowPlayingIntent

    /** Chooses whether and where the cover, title, and artist stay visible in fullscreen. */
    data class SetImmersiveLyricsInfo(val info: ImmersiveLyricsInfo) : NowPlayingIntent

    /** Reports which lyrics layout is currently on screen, or null when lyrics are hidden. */
    data class LyricsShown(val layout: LyricsLayout?) : NowPlayingIntent
}

internal class NowPlayingViewModel(
    private val loadLyrics: LoadLyricsUseCase,
    private val lyricsBridge: LyricsEditorBridge,
    private val accents: ArtworkAccentSource,
    private val settings: SettingsRepository,
    private val analytics: Analytics,
) : BaseViewModel<NowPlayingIntent, NowPlayingState, Nothing>(NowPlayingState()) {

    private var loading: Job? = null
    private var lyricsLayout: LyricsLayout? = null
    private var reportedLayout: LyricsLayout? = null

    init {
        launch {
            settings.settings
                .map { it.immersiveLyricsInfo }
                .distinctUntilChanged()
                .collect { info -> setState { copy(immersiveLyricsInfo = info) } }
        }
        launch {
            lyricsBridge.savedFiles.collect { savedRef ->
                if (savedRef == currentState.ref) {
                    reloadLyrics(savedRef)
                }
            }
        }
    }

    override fun handleIntent(intent: NowPlayingIntent) {
        when (intent) {
            is NowPlayingIntent.Show -> show(intent.track)
            is NowPlayingIntent.SetImmersiveLyricsInfo ->
                launch { settings.update { it.copy(immersiveLyricsInfo = intent.info) } }

            is NowPlayingIntent.LyricsShown -> {
                lyricsLayout = intent.layout
                reportLyrics()
            }
        }
    }

    private fun show(track: Track) {
        loading?.cancel()
        // Reload even for the same track because its tags may have been edited, keeping current
        // lyrics visible until the reload finishes. Also keep the previous accent color until the
        // new cover's color resolves so the theme does not flash back to the default accent.
        if (currentState.ref != track.ref) setState { copy(ref = track.ref, lyrics = null) }
        loading =
            launch(
                onError = {
                    setState { copy(lyrics = TrackLyrics.Unreadable) }
                    reportLyrics()
                }
            ) {
                this.launch {
                    val color = track.artworkRef?.let { accents.fromUri(it.uri) }
                    setState { copy(accent = color) }
                }
                val lyrics = loadLyrics(track.ref)
                setState { copy(lyrics = lyrics) }
                reportLyrics()
            }
    }

    /**
     * Reloads lyrics in place after an external/lyrics-editor save without flashing loading state.
     */
    private fun reloadLyrics(savedRef: ContentRef) {
        loading?.cancel()
        loading =
            launch(
                onError = {
                    setState { copy(lyrics = TrackLyrics.Unreadable) }
                    reportLyrics()
                }
            ) {
                val lyrics = loadLyrics(savedRef)
                setState { copy(lyrics = lyrics) }
                reportLyrics()
            }
    }

    /**
     * Reports a lyrics view once per opening after lyrics load, rather than on every track change.
     */
    private fun reportLyrics() {
        val layout = lyricsLayout
        if (layout == null) reportedLayout = null
        if (layout == null || layout == reportedLayout) return
        val lyrics = currentState.lyrics ?: return
        reportedLayout = layout
        analytics.log(AnalyticsEvent.LyricsView(lyrics.reported(), layout))
    }

    private fun TrackLyrics.reported(): LyricsKind =
        when (this) {
            TrackLyrics.None -> LyricsKind.None
            TrackLyrics.Unreadable -> LyricsKind.Unreadable
            is TrackLyrics.Available ->
                when (val lyrics = lyrics) {
                    is SongLyrics.Plain -> LyricsKind.Plain
                    is SongLyrics.Synced ->
                        if (lyrics.isWordByWord) LyricsKind.WordSynced else LyricsKind.LineSynced
                }
        }
}
