/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.sheet

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp

/**
 * What the bar and the full player tie together, as the modifier each puts on its own piece, so
 * that the two read as one thing that grows. Built once for each of the two, from its side. See
 * [com.bobbyesp.metadator.feature.player.PlayerSheet] for how it fits together.
 *
 * Each of [artwork] and [playButton] goes on exactly one element of a content, in every layout, or
 * on none for as long as the stacked player swaps its views.
 */
@Stable
internal class SheetPieces(
    /** The surface. Its bounds are what animates, and both contents are clipped to it. */
    val container: Modifier,
    /** The surface's shape, its corner following the transition. */
    val shape: Shape,
    /** The cover, one picture of which only one is drawn. */
    val artwork: Modifier,
    /** What [artwork] does besides the tie: the full player's cover stepping back while paused. */
    val artworkStepBack: Modifier,
    val artworkShape: Shape,
    /** The play button, laid out again in the changing bounds so it grows as one button. */
    val playButton: Modifier,
    /** For what is on the bar, laid out as a bar the whole way. */
    val barContent: Modifier,
    /** For what is on the full player, laid out once where it will be at rest. */
    val screenContent: Modifier,
)

/**
 * The pieces of one of the two contents, the bar's if [isBar], tied to the other's through [scope].
 *
 * What is inside either surface ignores the surface's changing bounds (`skipToLookaheadSize`, and
 * for the screen `skipToLookaheadPosition` too): it is laid out once, as it will be at rest, and
 * the container clips it. Laid out again on every frame in bounds that change, the shared elements
 * in it would start the transition with a jump.
 *
 * @param pausedCoverScale how far the cover steps back while the music is paused, read while
 *   drawing
 */
@Composable
internal fun SharedTransitionScope.rememberSheetPieces(
    scope: AnimatedVisibilityScope,
    isBar: Boolean,
    sheet: PlayerSheetState,
    pausedCoverScale: State<Float>,
): SheetPieces {
    val arriving = scope.transition.targetState == EnterExitState.Visible

    val corner =
        scope.transition.animateDp(
            transitionSpec = {
                val becomingBar = (targetState == EnterExitState.Visible) == isBar
                tween(TIMELINE_MS, easing = if (becomingBar) RoundEarly else StraightenLate)
            },
            label = "Corner",
        ) {
            if ((it == EnterExitState.Visible) == isBar) BarCorner else 0.dp
        }
    val artworkCorner =
        scope.transition.animateDp(transitionSpec = { timeline() }, label = "Artwork") {
            if ((it == EnterExitState.Visible) == isBar) BarArtworkCorner else ScreenArtworkCorner
        }
    val shape = remember(corner) { AnimatedCornerShape(corner) }
    val artworkShape = remember(artworkCorner) { AnimatedCornerShape(artworkCorner) }
    val overlayClip = remember(shape) { OverlayClip(shape) }

    val container =
        Modifier.sharedBounds(
            sharedContentState = rememberSharedContentState(SheetKey.Container),
            animatedVisibilityScope = scope,
            enter =
                fadeIn(
                    tween(
                        durationMillis = TIMELINE_MS / 2,
                        delayMillis = if (isBar) TIMELINE_MS / 2 else 0,
                        easing = LinearEasing,
                    )
                ),
            exit = ExitTransition.None,
            boundsTransform = { _, _ -> timeline() },
            zIndexInOverlay = if (arriving) 1f else 0f,
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
            clipInOverlayDuringTransition = overlayClip,
        )

    // Only the full player's cover steps back while paused, but both covers scale by as much as
    // the sheet is open: one of the two is drawn from the first frame, and if only the screen's
    // stepped back the cover would jump to its size there.
    val stepBack = Modifier.graphicsLayer {
        val scale = lerp(1f, pausedCoverScale.value, sheet.fraction)
        scaleX = scale
        scaleY = scale
    }
    val artwork =
        Modifier.sharedElement(
                sharedContentState = rememberSharedContentState(SheetKey.Artwork),
                animatedVisibilityScope = scope,
                boundsTransform = { _, _ -> timeline() },
                zIndexInOverlay = ABOVE_CONTAINER,
            )
            .then(stepBack)

    return SheetPieces(
        container = container,
        shape = shape,
        artwork = artwork,
        artworkStepBack = stepBack,
        artworkShape = artworkShape,
        playButton =
            Modifier.sharedElement(
                sharedContentState = rememberSharedContentState(SheetKey.PlayButton),
                animatedVisibilityScope = scope,
                boundsTransform = { _, _ -> timeline() },
                zIndexInOverlay = ABOVE_CONTAINER,
            ),
        barContent = Modifier.skipToLookaheadSize(),
        screenContent =
            Modifier.skipToLookaheadSize()
                .skipToLookaheadPosition()
                .nestedScroll(sheet.nestedScrollConnection),
    )
}

/**
 * How much of their glow the sheet's covers have: all of it for the playing song's with the sheet
 * open, and none in the bar.
 */
@Composable
internal fun rememberCoverGlow(sheet: PlayerSheetState, isPlaying: Boolean): () -> Float {
    val playing =
        animateFloatAsState(
            targetValue = if (isPlaying) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
            label = "CoverGlow",
        )
    return remember(sheet, playing) { { playing.value * sheet.fraction } }
}

private enum class SheetKey {
    Container,
    Artwork,
    PlayButton,
}
