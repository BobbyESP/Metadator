/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.stacked

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import com.bobbyesp.metadator.feature.player.components.coverArcSpec
import com.bobbyesp.metadator.feature.player.components.morphSpec
import com.bobbyesp.metadator.feature.player.lyrics.PlaybackClock
import com.bobbyesp.metadator.feature.player.lyrics.motion.LyricSlot

/*
 * Opening lyrics in the stacked player morphs shared pieces instead of crossfading whole views:
 * the cover moves into the top header, the play button drops into the floating controls, and the
 * active lyric line travels from the preview into the lyrics list. Closing reverses the motion.
 *
 * All transitions share the sheet's `SharedTransitionScope` with dedicated keys. Sheet-level
 * shared modifiers stay active only on the resting view (see [sheetPiece]) because nesting an
 * active shared modifier inside a moving one snaps it straight to its destination.
 */

internal enum class MorphPart {
    Artwork,
    PlayButton,
}

private data class MorphLine(val slotKey: String)

/** One view's half of the stacked player-to-lyrics morph within the sheet's shared scope. */
@Stable
internal class LyricsMorph(
    val shared: SharedTransitionScope,
    val scope: AnimatedVisibilityScope,
    private val travelling: State<String?>,
    /**
     * The song's position, one for both views, when there are synced lyrics. With a clock each, the
     * view arriving would start from the player's last report, up to half a second behind, and the
     * two could tie different lines.
     */
    val clock: PlaybackClock?,
) {
    /**
     * Key of the lyric line traveling during a view swap, or null at rest. Latched to the line
     * active when the switch begins because binding a newly active line mid-transition would snap
     * it to its destination.
     */
    val travellingLine: String?
        get() = travelling.value

    /** Whether this view is the one shown, with nothing on its way in or out. */
    val atRest: Boolean
        get() =
            scope.transition.currentState == EnterExitState.Visible &&
                scope.transition.targetState == EnterExitState.Visible
}

/**
 * Shares the cover or play button between stacked views so only one instance draws. The cover
 * travels along a slight arc, while the play button moves straight beneath the lyrics.
 */
@Composable
internal fun Modifier.morphElement(morph: LyricsMorph, part: MorphPart): Modifier =
    with(morph.shared) {
        this@morphElement.sharedElement(
            sharedContentState = rememberSharedContentState(part),
            animatedVisibilityScope = morph.scope,
            boundsTransform = if (part == MorphPart.Artwork) ArcedBounds else StraightBounds,
        )
    }

/**
 * Shares the active lyric line (or interlude dots) between the preview and the full lyrics list.
 * Because the two views style the text differently, both scale to the animating bounds and swap
 * opacity within [LINE_SWAP_MS] before they travel far enough to read as a double image.
 */
@Composable
internal fun Modifier.morphLine(morph: LyricsMorph, slot: LyricSlot, active: Boolean): Modifier {
    val tied = morph.travellingLine?.let { it == slot.key } ?: active
    if (!tied) return this
    return with(morph.shared) {
        this@morphLine.sharedBounds(
            sharedContentState = rememberSharedContentState(MorphLine(slot.key)),
            animatedVisibilityScope = morph.scope,
            enter = fadeIn(tween(LINE_SWAP_MS, easing = LinearEasing)),
            exit = fadeOut(tween(LINE_SWAP_MS, easing = LinearEasing)),
            boundsTransform = StraightBounds,
            resizeMode =
                SharedTransitionScope.ResizeMode.scaleToBounds(
                    ContentScale.Fit,
                    Alignment.CenterStart,
                ),
        )
    }
}

/**
 * [piece], the sheet's tie, on the view at rest and on no other; [otherwise] meanwhile. While the
 * views swap neither has it, since a tie inside one that moves breaks the move, and two on one
 * content is what the sheet must never have.
 */
internal fun Modifier.sheetPiece(
    morph: LyricsMorph,
    piece: Modifier,
    otherwise: Modifier = Modifier,
): Modifier = then(if (morph.atRest) piece else otherwise)

private val StraightBounds = BoundsTransform { _, _ -> morphSpec() }

private val ArcedBounds = BoundsTransform { _, _ -> coverArcSpec() }

private const val LINE_SWAP_MS = 90
