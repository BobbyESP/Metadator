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
 * Opening the lyrics in the stacked player moves what both views show to where the other has it,
 * rather than fading one view into the other: the cover goes up into the bar, the play button down
 * into the floating controls, and the line being sung from the preview to its place in the list. Closing them brings everything back.
 *
 * These are tied in the sheet's own `SharedTransitionScope`, under keys of their own. The sheet's
 * ties are only on the view at rest (see [sheetPiece]): one inside another that moves would be
 * drawn where it ends instead of on the way.
 */

internal enum class MorphPart {
    Artwork,
    PlayButton,
}

private data class MorphLine(val slotKey: String)

/** One of the two views' side of the switch, in the sheet's scope. */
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
     * The key of the line that travels while the views swap, and null at rest. It is the one being
     * sung as the switch begins, kept for all of it: the next line, tied once the move is under
     * way, would only appear where it lands.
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
 * The cover and the play button: the same thing at another size, so only one is drawn. The cover,
 * the largest thing that moves, goes in a slight arc; the button, under the lyrics' line on its
 * way, straight.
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
 * The line being sung, or the dots of a break, between the preview and the list. It is set
 * differently in each, so both are drawn, each scaled to the moving bounds, and the one arriving
 * takes over in the first moments, while the line has hardly moved: two sets of the same words seen
 * apart for longer read as a double image.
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
