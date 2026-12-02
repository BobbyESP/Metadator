/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.preview

import androidx.compose.runtime.Composable
import com.bobbyesp.metadator.core.designsystem.theme.MetadatorTheme
import com.bobbyesp.metadator.core.domain.lyrics.TrackLyrics
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.ThemeMode
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import com.bobbyesp.metadator.lyrics.api.TimedLine
import com.bobbyesp.metadator.lyrics.api.TimedWord
import com.bobbyesp.metadator.player.api.PlaybackState
import com.bobbyesp.metadator.player.api.PlayerController
import com.bobbyesp.metadator.player.api.RepeatMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun PreviewShell(dark: Boolean, content: @Composable () -> Unit) {
    MetadatorTheme(
        settings =
            UserSettings(
                themeMode = if (dark) ThemeMode.Dark else ThemeMode.Light,
                useDynamicColor = false,
            ),
        content = content,
    )
}

internal const val PREVIEW_POSITION_MS = 14_800L
internal const val PREVIEW_LINE_BY_LINE_MS = 19_400L
internal const val PREVIEW_INTERLUDE_MS = 24_200L

internal val SampleTrack =
    Track(
        id = TrackId(1L),
        ref = ContentRef("content://media/external/audio/media/1"),
        title = "Midnight Glass",
        artist = "Sora & The Waves",
        album = "Quiet Horizons",
        albumArtist = "Sora & The Waves",
        albumId = 10L,
        durationMs = 218_000L,
        trackNumber = 3,
        discNumber = 1,
        year = 2026,
        genre = "Ambient Pop",
        mimeType = "audio/flac",
        sizeBytes = 32_000_000L,
        displayName = "03 - Midnight Glass.flac",
        folder = "Music/Quiet Horizons",
        dateAddedEpochSeconds = 1_700_000_000L,
        dateModifiedEpochSeconds = 1_700_000_000L,
        artworkRef = null,
    )

internal val SamplePlayback =
    PlaybackState(
        queue = listOf(SampleTrack),
        currentIndex = 0,
        isPlaying = true,
        positionMs = PREVIEW_POSITION_MS,
        durationMs = SampleTrack.durationMs,
    )

internal val SampleLyrics =
    TrackLyrics.Available(
        SongLyrics.Synced(
            lines =
                listOf(
                    TimedLine(
                        startMs = 5_000L,
                        endMs = 9_200L,
                        text = "Soft light drifting across the glass",
                    ),
                    TimedLine(
                        startMs = 9_400L,
                        endMs = 13_100L,
                        text = "Every quiet echo fades to blue",
                    ),
                    TimedLine(
                        startMs = 13_300L,
                        endMs = 17_800L,
                        text = "Hold the night until the morning shines",
                        words =
                            listOf(
                                TimedWord(13_300L, 13_900L, 0, 4),
                                TimedWord(13_900L, 14_300L, 5, 8),
                                TimedWord(14_300L, 15_100L, 9, 14),
                                TimedWord(15_100L, 15_700L, 15, 20),
                                TimedWord(15_700L, 16_200L, 21, 24),
                                TimedWord(16_200L, 17_000L, 25, 32),
                                TimedWord(17_000L, 17_800L, 33, 39),
                            ),
                    ),
                    TimedLine(
                        startMs = 18_000L,
                        endMs = 22_000L,
                        text = "Floating slow beneath a silver tide",
                    ),
                    TimedLine(
                        startMs = 28_000L,
                        endMs = 32_500L,
                        text = "Breathing out the noise we left behind",
                    ),
                    TimedLine(
                        startMs = 32_800L,
                        endMs = 37_200L,
                        text = "Nothing left to chase, we stay right here",
                    ),
                )
        )
    )

internal object PreviewPlayerController : PlayerController {
    override val state: StateFlow<PlaybackState> = MutableStateFlow(SamplePlayback)

    override fun play(tracks: List<Track>, startIndex: Int, shuffle: Boolean) = Unit

    override fun togglePlayPause() = Unit

    override fun seekTo(positionMs: Long) = Unit

    override fun skipToNext() = Unit

    override fun skipToPrevious() = Unit

    override fun skipToQueueItem(index: Int) = Unit

    override fun setShuffle(enabled: Boolean) = Unit

    override fun setRepeatMode(mode: RepeatMode) = Unit

    override fun stop() = Unit
}
