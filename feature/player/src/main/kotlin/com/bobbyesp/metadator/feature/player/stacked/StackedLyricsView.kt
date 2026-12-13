/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.stacked

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.lyrics.TrackLyrics
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.feature.player.components.CompactTrackName
import com.bobbyesp.metadator.feature.player.components.FloatingControls
import com.bobbyesp.metadator.feature.player.components.FloatingControlsClearance
import com.bobbyesp.metadator.feature.player.components.TrackArtwork
import com.bobbyesp.metadator.feature.player.components.morphLeavingSpec
import com.bobbyesp.metadator.feature.player.components.morphSettledSpec
import com.bobbyesp.metadator.feature.player.components.slidingPresence
import com.bobbyesp.metadator.feature.player.immersive.ImmersiveController
import com.bobbyesp.metadator.feature.player.immersive.wakeOnTapWhenImmersive
import com.bobbyesp.metadator.feature.player.lyrics.LyricsDisplayMode
import com.bobbyesp.metadator.feature.player.lyrics.LyricsPane
import com.bobbyesp.metadator.player.api.PlaybackState
import com.bobbyesp.metadator.player.api.PlayerController

/**
 * The lyrics over the whole screen, with the controls floating at the bottom and the song in the
 * bar above. While the lyrics play on their own the controls go after a while, and come back on a
 * touch.
 *
 * @param morph this view's side of the switch from the song
 * @param frost whether floating chrome may be frosted (disabled while the sheet or view morphs)
 * @param topPadding the bar's room, which the song is drawn in, under the bar
 */
@Composable
internal fun StackedLyricsView(
    morph: LyricsMorph,
    track: Track,
    lyrics: TrackLyrics?,
    playback: PlaybackState,
    positionMs: () -> Long,
    player: PlayerController,
    immersive: ImmersiveController,
    settled: Boolean,
    frost: Boolean,
    source: BlurSource,
    onFollowingChanged: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onEditLyrics: () -> Unit = onEdit,
    topPadding: Dp,
    bottomPadding: Dp,
    artworkShape: Shape,
    modifier: Modifier,
    artworkModifier: Modifier,
    artworkStepBack: Modifier,
    playButtonModifier: Modifier,
) {
    val hidden =
        animateFloatAsState(
            targetValue = if (immersive.isImmersive) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.slowSpatialSpec(),
            label = "PortraitLyricsChrome",
        )
    val presence = remember(hidden) { { 1f - hidden.value } }
    val controlsShown by remember(hidden) { computedStateOf { hidden.value < CONTROLS_GONE } }
    val slidePx = with(LocalDensity.current) { Spacing.huge.toPx() }
    // Only share the play button if the floating controls were visible when the switch started;
    // otherwise the button would fly up from the hidden offscreen position.
    val buttonTied = remember(morph.scope.transition.targetState) { hidden.value == 0f }

    var following by remember { mutableStateOf(true) }
    // While the user has scrolled away from the active line, let taps interact with the lyrics.
    Box(modifier.wakeOnTapWhenImmersive(controller = immersive, enabled = settled && following)) {
        LyricsPane(
            lyrics = lyrics,
            playback = playback,
            positionMs = positionMs,
            onSeek = player::seekTo,
            onEdit = onEdit,
            onEditLyrics = onEditLyrics,
            displayMode = LyricsDisplayMode.Standard,
            bottomClearance = FloatingControlsClearance + bottomPadding,
            blurSource = source,
            settled = frost,
            allowLineClick = !immersive.isImmersive,
            onFollowingChanged = {
                following = it
                onFollowingChanged(it)
            },
            onBackgroundTap = immersive::wake,
            sharedClock = morph.clock,
            slotModifier = { slot, active -> Modifier.morphLine(morph, slot, active) },
            modifier =
                Modifier.fillMaxSize()
                    .padding(top = topPadding)
                    .padding(horizontal = Spacing.small),
        )
        LyricsHeader(
            morph = morph,
            track = track,
            artworkShape = artworkShape,
            artworkModifier = artworkModifier,
            artworkStepBack = artworkStepBack,
            modifier = Modifier.padding(top = (topPadding - TopBarHeight).coerceAtLeast(0.dp)),
        )
        FloatingControls(
            playback = playback,
            positionMs = positionMs,
            player = player,
            source = source,
            frost = frost && controlsShown,
            playButtonModifier =
                Modifier.then(
                        if (buttonTied) Modifier.morphElement(morph, MorphPart.PlayButton)
                        else Modifier
                    )
                    .sheetPiece(morph, playButtonModifier),
            showSecondary = false,
            interactive = !immersive.isImmersive,
            modifier =
                Modifier.align(Alignment.BottomCenter)
                    .padding(horizontal = Spacing.large, vertical = Spacing.medium)
                    .padding(bottom = bottomPadding)
                    .slidingPresence(presence, slidePx),
        )
    }
}

/**
 * The song, small, where the bar's title is; the bar lays the tap that goes back over it. The cover
 * is the song view's, moved up; the name only comes in beside it, since one that moved up too would
 * pass through the cover on its way.
 */
@Composable
internal fun LyricsHeader(
    morph: LyricsMorph,
    track: Track,
    artworkShape: Shape,
    modifier: Modifier,
    artworkModifier: Modifier,
    artworkStepBack: Modifier,
) {
    val nameShown =
        morph.scope.transition.animateFloat(
            transitionSpec = {
                if (targetState == EnterExitState.Visible) morphSettledSpec()
                else morphLeavingSpec()
            },
            label = "LyricsHeaderName",
        ) {
            if (it == EnterExitState.Visible) 1f else 0f
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(TopBarHeight)
                .padding(start = TopBarTitleStart, end = TopBarTitleEnd),
        horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Propagate the animating shared-element bounds to the cover so it resizes continuously
        // instead of staying at its resting size inside a corner of the bounds.
        Box(Modifier.morphElement(morph, MorphPart.Artwork), propagateMinConstraints = true) {
            TrackArtwork(
                track = track,
                shape = artworkShape,
                modifier =
                    Modifier.size(HeaderArtworkSize)
                        .sheetPiece(morph, artworkModifier, artworkStepBack),
            )
        }
        CompactTrackName(
            track = track,
            modifier = Modifier.weight(1f).graphicsLayer { alpha = nameShown.value },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
private val TopBarHeight: Dp = TopAppBarDefaults.TopAppBarExpandedHeight

private val HeaderArtworkSize = 40.dp

private const val CONTROLS_GONE = 0.99f
