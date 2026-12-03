/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player

import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.LyricsKind
import com.bobbyesp.metadator.analytics.api.LyricsLayout
import com.bobbyesp.metadator.core.domain.lyrics.LoadLyricsUseCase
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
 * What the player shows of a song beyond what the library knows: read from its file.
 *
 * @param ref the song this is about
 * @param lyrics null while they are being read
 * @param accent the cover's color, as an ARGB int; null while there is none
 * @param immersiveLyricsInfo whether and where song info stays visible in fullscreen lyrics mode
 */
internal data class NowPlayingState(
    val ref: ContentRef? = null,
    val lyrics: TrackLyrics? = null,
    val accent: Int? = null,
    val immersiveLyricsInfo: ImmersiveLyricsInfo = ImmersiveLyricsInfo.Side,
)

internal sealed interface NowPlayingIntent {
    /** [track] is the one playing, or the player was opened on it again. */
    data class Show(val track: Track) : NowPlayingIntent

    /** Chooses whether and where the song's cover, title and artist stay visible in fullscreen. */
    data class SetImmersiveLyricsInfo(val info: ImmersiveLyricsInfo) : NowPlayingIntent

    /** How the lyrics are on screen, or null when they no longer are. */
    data class LyricsShown(val layout: LyricsLayout?) : NowPlayingIntent
}

internal class NowPlayingViewModel(
    private val loadLyrics: LoadLyricsUseCase,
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
        // The same song again is read again, since its tags may have been edited meanwhile, but
        // keeps what it shows until then. The color stays until the next one is known, since going
        // through the app's own between two covers would flash.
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

    /** Once each time they are opened, when they are known: not for every song that plays. */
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
