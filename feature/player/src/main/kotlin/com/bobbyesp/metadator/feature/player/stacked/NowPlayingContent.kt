/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.stacked

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.blur.dissolved
import com.bobbyesp.metadator.core.designsystem.blur.rememberBlurSource
import com.bobbyesp.metadator.core.designsystem.component.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.component.sidesOf
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.lyrics.TrackLyrics
import com.bobbyesp.metadator.feature.player.R
import com.bobbyesp.metadator.feature.player.backdrop.PlayerBackdrop
import com.bobbyesp.metadator.feature.player.components.MorphingCornerShape
import com.bobbyesp.metadator.feature.player.components.SmallCoverCorner
import com.bobbyesp.metadator.feature.player.components.morphArrivingSpec
import com.bobbyesp.metadator.feature.player.components.morphLeavingSpec
import com.bobbyesp.metadator.feature.player.components.morphSpec
import com.bobbyesp.metadator.feature.player.immersive.rememberImmersiveController
import com.bobbyesp.metadator.feature.player.immersive.wakeOnPointerActivity
import com.bobbyesp.metadator.feature.player.lyrics.motion.activeSlotIndexAt
import com.bobbyesp.metadator.feature.player.lyrics.motion.buildLyricsTimeline
import com.bobbyesp.metadator.feature.player.lyrics.rememberHasSyncedLines
import com.bobbyesp.metadator.feature.player.lyrics.rememberPlaybackClock
import com.bobbyesp.metadator.feature.player.lyrics.syncedLines
import com.bobbyesp.metadator.player.api.PlaybackState
import com.bobbyesp.metadator.player.api.PlayerController

/**
 * The player, full screen, where the window is taller than it is wide: the song and its controls,
 * or its lyrics. It is the sheet's expanded content, and the sheet owns how it gets on and off the
 * screen; the modifiers are how the sheet ties the pieces it shares with the bar.
 *
 * @param sharedScope the sheet's, which the switch to the lyrics ties its pieces in too
 * @param playback what is playing, without its position, which is [positionMs]
 * @param settled whether the sheet is at rest, open: what waits for the pieces that travel to have
 *   arrived shows then
 * @param artworkStepBack what the cover does besides its tie, kept while the views swap
 * @param ownContentPresence how much of what only this has (all but the cover, the name and the
 *   play button) is there, from 0 to 1, read while drawing. The surface is not part of it, and is
 *   always solid.
 */
@Composable
internal fun NowPlayingContent(
    sharedScope: SharedTransitionScope,
    playback: PlaybackState,
    positionMs: () -> Long,
    player: PlayerController,
    settled: Boolean,
    onClose: () -> Unit,
    onEdit: (String) -> Unit,
    modifier: Modifier = Modifier,
    lyrics: TrackLyrics? = null,
    showLyrics: Boolean = false,
    onShowLyricsChange: (Boolean) -> Unit = {},
    topBarModifier: Modifier = Modifier,
    artworkShape: Shape = MaterialTheme.shapes.extraLarge,
    artworkModifier: Modifier = Modifier,
    artworkStepBack: Modifier = Modifier,
    playButtonModifier: Modifier = Modifier,
    ownContentPresence: () -> Float = { 1f },
) {
    val track = playback.current
    val showingLyrics = showLyrics && track != null
    val source = rememberBlurSource()
    var lyricsFollowing by remember { mutableStateOf(true) }
    val immersive =
        rememberImmersiveController(
            allowed = settled && showingLyrics && rememberHasSyncedLines(lyrics),
            canHide = playback.isPlaying && lyricsFollowing,
        )
    val lyricsShown = updateTransition(showingLyrics, label = "PortraitLyrics")
    val towardLyrics =
        lyricsShown.animateFloat(transitionSpec = { morphSpec() }, label = "CoverCorner") {
            if (it) 1f else 0f
        }
    val coverShape =
        remember(artworkShape, towardLyrics) {
            MorphingCornerShape(artworkShape, SmallCoverCorner) { towardLyrics.value }
        }
    val switching = lyricsShown.currentState != lyricsShown.targetState
    val frost = settled && !switching
    val slots = remember(lyrics) { lyrics.syncedLines?.lines?.let(::buildLyricsTimeline).orEmpty() }
    // Kept while the lyrics are read, for the line leaving the preview.
    val clock =
        if (lyrics != null && slots.isEmpty()) null else rememberPlaybackClock(playback, positionMs)
    val travellingLine =
        remember(switching, slots, clock) {
            if (!switching || clock == null) return@remember null
            val atMs = Snapshot.withoutReadObservation { clock.positionMs }
            slots.getOrNull(slots.activeSlotIndexAt(atMs).coerceAtLeast(0))?.key
        }
    val travelling = rememberUpdatedState(travellingLine)

    Surface(modifier = modifier, color = MaterialTheme.colorScheme.surface) {
        Box(
            Modifier.fillMaxSize()
                .wakeOnPointerActivity(controller = immersive, enabled = settled && showingLyrics)
        ) {
            PlayerBackdrop(
                track = track,
                isPlaying = playback.isPlaying,
                immersive = showingLyrics && immersive.isImmersive,
                modifier = Modifier.fillMaxSize().blurSource(source, zIndex = 0f),
            )
            Scaffold(
                modifier = Modifier.dissolved(ownContentPresence),
                containerColor = Color.Transparent,
                topBar = {
                    StackedTopBar(
                        lyricsShown = lyricsShown,
                        track = track,
                        onClose = onClose,
                        onShowLyricsChange = onShowLyricsChange,
                        modifier = topBarModifier,
                    )
                },
            ) { padding ->
                if (track == null) {
                    Column(
                        Modifier.fillMaxSize().padding(padding).padding(Spacing.extraLarge),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        PlaceholderCard(
                            title = stringResource(R.string.nothing_playing),
                            description = "",
                            icon = Icons.Rounded.PlayArrow,
                        )
                    }
                    return@Scaffold
                }
                val onEditTrack = { onEdit(track.ref.uri) }
                lyricsShown.AnimatedContent(
                    // What is tied travels on its own, over everything. The rest of the view
                    // leaving is gone before anything has gone far, and the rest of the one
                    // arriving shows as what travels lands, so nothing flies over what stays.
                    transitionSpec = {
                        fadeIn(morphArrivingSpec()) togetherWith
                            fadeOut(morphLeavingSpec()) using
                            null
                    },
                    modifier = Modifier.fillMaxSize().sidesOf(padding),
                ) { inLyrics ->
                    val morph =
                        remember(sharedScope, this, clock) {
                            LyricsMorph(sharedScope, this, travelling, clock)
                        }
                    if (inLyrics) {
                        StackedLyricsView(
                            morph = morph,
                            track = track,
                            lyrics = lyrics,
                            playback = playback,
                            positionMs = positionMs,
                            player = player,
                            immersive = immersive,
                            settled = settled,
                            frost = frost,
                            source = source,
                            onFollowingChanged = { lyricsFollowing = it },
                            onEdit = onEditTrack,
                            topPadding = padding.calculateTopPadding(),
                            bottomPadding = padding.calculateBottomPadding(),
                            artworkShape = coverShape,
                            modifier = Modifier.fillMaxSize(),
                            artworkModifier = artworkModifier,
                            artworkStepBack = artworkStepBack,
                            playButtonModifier = playButtonModifier,
                        )
                    } else {
                        StackedPlayerView(
                            morph = morph,
                            track = track,
                            playback = playback,
                            positionMs = positionMs,
                            player = player,
                            lyrics = lyrics,
                            onOpenLyrics = { onShowLyricsChange(true) },
                            onEdit = onEditTrack,
                            bottomPadding = padding.calculateBottomPadding(),
                            modifier =
                                Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
                            artworkShape = coverShape,
                            artworkModifier = artworkModifier,
                            artworkStepBack = artworkStepBack,
                            playButtonModifier = playButtonModifier,
                        )
                    }
                }
            }
        }
    }
}
