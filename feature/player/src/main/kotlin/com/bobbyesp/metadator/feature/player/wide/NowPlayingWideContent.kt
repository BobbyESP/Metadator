/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.wide

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalLayoutDirection
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.blur.dissolved
import com.bobbyesp.metadator.core.designsystem.blur.rememberBlurSource
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.lyrics.TrackLyrics
import com.bobbyesp.metadator.core.model.ImmersiveLyricsInfo
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.feature.player.backdrop.PlayerBackdrop
import com.bobbyesp.metadator.feature.player.immersive.ImmersiveSystemBars
import com.bobbyesp.metadator.feature.player.immersive.wakeOnPointerActivity
import com.bobbyesp.metadator.feature.player.immersive.wakeOnTapWhenImmersive
import com.bobbyesp.metadator.feature.player.lyrics.rememberHasSyncedLines
import com.bobbyesp.metadator.player.api.PlaybackState
import com.bobbyesp.metadator.player.api.PlayerController

/**
 * Full-screen player for landscape and tablet windows, pairing the track column with either lyrics
 * or the queue.
 *
 * While synced lyrics play, controls and system bars auto-hide after inactivity (or manually) so
 * lyrics take over. [immersiveLyricsInfo] controls whether track info stays beside the lyrics
 * ([ImmersiveLyricsInfo.Side]), moves to a top header ([ImmersiveLyricsInfo.Top]), or hides
 * completely ([ImmersiveLyricsInfo.Hidden]).
 *
 * @param compact whether the controls do not fit under the cover and float over the lyrics instead
 * @param settled whether the sheet is at rest, open. Only then is anything frosted or can the
 *   controls hide, since while the sheet moves its content is drawn in the transition's overlay.
 * @param immersiveExitSignal changed by the sheet when Back should leave full screen
 * @param onImmersiveChanged told whether the controls are hidden
 * @param ownContentPresence how much of what only this has is there, as in the stacked player
 */
@Composable
internal fun NowPlayingWideContent(
    track: Track,
    playback: PlaybackState,
    positionMs: () -> Long,
    player: PlayerController,
    lyrics: TrackLyrics?,
    compact: Boolean,
    settled: Boolean,
    onClose: () -> Unit,
    onEdit: (String) -> Unit,
    onEditLyrics: (String) -> Unit = onEdit,
    modifier: Modifier = Modifier,
    topBarModifier: Modifier = Modifier,
    artworkShape: Shape = MaterialTheme.shapes.extraLarge,
    artworkModifier: Modifier = Modifier,
    playButtonModifier: Modifier = Modifier,
    ownContentPresence: () -> Float = { 1f },
    immersiveExitSignal: Int = 0,
    onImmersiveChanged: (Boolean) -> Unit = {},
    immersiveLyricsInfo: ImmersiveLyricsInfo = ImmersiveLyricsInfo.Side,
    onImmersiveLyricsInfoChange: (ImmersiveLyricsInfo) -> Unit = {},
    initialImmersive: Boolean = false,
) {
    val source = rememberBlurSource()
    val hasSyncedLyrics = rememberHasSyncedLines(lyrics)
    val state =
        rememberWidePlayerState(
            settled = settled,
            hasSyncedLyrics = hasSyncedLyrics,
            isPlaying = playback.isPlaying,
            initialImmersive = initialImmersive,
            immersiveExitSignal = immersiveExitSignal,
            onImmersiveChanged = onImmersiveChanged,
        )
    val canEnterFullscreen = settled && state.pane == SidePane.Lyrics && hasSyncedLyrics
    val info = immersiveLyricsInfo
    val headerShown by remember(state) { computedStateOf { state.progress.value > HEADER_GONE } }
    val slots = remember { HeaderSlotHolder() }
    val onEditTrack = { onEdit(track.ref.uri) }
    val onEditTrackLyrics = { onEditLyrics(track.ref.uri) }

    ImmersiveSystemBars(immersive = state.isImmersive)
    val insets = rememberFrozenSafeDrawingPadding(frozen = state.isImmersive)
    val direction = LocalLayoutDirection.current

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(
            Modifier.fillMaxSize()
                .wakeOnPointerActivity(controller = state.immersive, enabled = settled)
                // While the user has scrolled away from the active line, let taps interact with
                // the lyrics.
                .wakeOnTapWhenImmersive(
                    controller = state.immersive,
                    enabled = settled && state.lyricsFollowing,
                )
        ) {
            PlayerBackdrop(
                track = track,
                isPlaying = playback.isPlaying,
                immersive = state.isImmersive,
                modifier = Modifier.matchParentSize().blurSource(source, zIndex = 0f),
            )
            WideTwoPaneLayout(
                state = state,
                info = info,
                compact = compact,
                slots = slots,
                modifier =
                    Modifier.fillMaxSize()
                        .dissolved(ownContentPresence)
                        .padding(
                            start = insets.calculateStartPadding(direction) + Spacing.extraLarge,
                            end = insets.calculateEndPadding(direction) + Spacing.extraLarge,
                            top = insets.calculateTopPadding(),
                            bottom = insets.calculateBottomPadding(),
                        ),
                songPane = {
                    SongColumn(
                        track = track,
                        playback = playback,
                        positionMs = positionMs,
                        player = player,
                        state = state,
                        info = info,
                        slots = slots,
                        withControls = !compact,
                        onClose = onClose,
                        onEdit = onEditTrack,
                        modifier =
                            Modifier.fillMaxSize()
                                .then(
                                    if (info == ImmersiveLyricsInfo.Hidden) {
                                        Modifier.dissolved(state.chromePresence)
                                    } else {
                                        Modifier
                                    }
                                ),
                        topBarModifier = topBarModifier,
                        artworkShape = artworkShape,
                        artworkModifier = artworkModifier,
                        playButtonModifier = playButtonModifier,
                    )
                },
                sidePane = {
                    SidePanel(
                        state = state,
                        layout = info,
                        playback = playback,
                        positionMs = positionMs,
                        player = player,
                        lyrics = lyrics,
                        compact = compact,
                        settled = settled,
                        source = source,
                        canEnterFullscreen = canEnterFullscreen,
                        onLayoutChange = onImmersiveLyricsInfoChange,
                        onEdit = onEditTrack,
                        onEditLyrics = onEditTrackLyrics,
                        topBarModifier = topBarModifier,
                        playButtonModifier = playButtonModifier,
                        modifier = Modifier.fillMaxSize(),
                    )
                },
                header = {
                    if (info == ImmersiveLyricsInfo.Top && headerShown) {
                        ImmersiveTopHeader(
                            track = track,
                            presence = state.immersivePresence,
                            namePresence = state.headerNamePresence,
                            onExitFullscreen = state.immersive::wake,
                        )
                    }
                },
            )
        }
    }
}

private const val HEADER_GONE = 0.01f
