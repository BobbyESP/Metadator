/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.dissolved
import com.bobbyesp.metadator.core.designsystem.blur.withRoom

/**
 * Timing for one element replacing another by passing through focus. The outgoing element starts
 * slowly and accelerates as it leaves; the incoming one starts fast and decelerates to a stop, and
 * begins only once the outgoing one is underway.
 *
 * These are tweens, while the rest of the app animates with the theme's springs: a spring cannot
 * start slowly and end at its fastest, which is exactly how an element leaves. The curves are
 * Material's emphasized accelerate and emphasized decelerate.
 */
object ThroughFocus {
    /** Timing for the outgoing element: slow start, fastest at the end. */
    fun <T> leaving(delayMillis: Int = 0): FiniteAnimationSpec<T> =
        tween(LEAVE_MS, delayMillis = delayMillis, easing = EmphasizedAccelerate)

    /** Timing for the incoming element: fast start, slowing to a stop, after the outgoing one. */
    fun <T> arriving(delayMillis: Int = 0): FiniteAnimationSpec<T> =
        tween(ARRIVE_MS, delayMillis = ARRIVE_AFTER_MS + delayMillis, easing = EmphasizedDecelerate)

    /**
     * Timing for one image coming into focus over another that stays still underneath, so there is
     * no outgoing motion to wait for.
     */
    fun <T> replacing(): FiniteAnimationSpec<T> = tween(ARRIVE_MS, easing = EmphasizedDecelerate)

    /**
     * Timing for one image blending into another. It eases in and out, so the two are seen mixed
     * for most of the transition instead of one taking over at once.
     */
    fun <T> merging(): FiniteAnimationSpec<T> = tween(MERGE_MS, easing = Standard)

    private val Standard = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
    private val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    private const val LEAVE_MS = 280
    private const val ARRIVE_MS = 440
    private const val ARRIVE_AFTER_MS = 160
    private const val MERGE_MS = 500
}

/**
 * Content that rolls into place like the digits of a counter: it slides up from below its slot,
 * blurred by the motion, and comes into focus as it stops. It leaves the same way, rolling out over
 * the top, and a new value rolls the previous one out.
 *
 * Nothing is clipped along the way: by the time the content passes over its neighbors, it is
 * blurred and faint enough not to get in their way.
 *
 * @param target the value to show, or `null` to show nothing.
 * @param modifier the modifier to apply to this layout.
 * @param delayMillis extra delay before this one moves, to stagger several placed in a row.
 * @param room how far [content] draws beyond its bounds, so effects such as a glow are not cut off
 *   while it rolls.
 * @param content the content to show for a given value.
 */
@Composable
fun <T : Any> RolledIn(
    target: T?,
    modifier: Modifier = Modifier,
    delayMillis: Int = 0,
    room: Dp = 0.dp,
    content: @Composable (T) -> Unit,
) {
    // The caller's modifier goes on a wrapper, not on AnimatedContent. A fixed width there would
    // make content leaving for `null` slide sideways as well as up.
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        AnimatedContent(
            targetState = target,
            transitionSpec = {
                // No fade here since the focus effect below already fades the content in and out.
                slideInVertically(ThroughFocus.arriving(delayMillis)) { it } togetherWith
                    slideOutVertically(ThroughFocus.leaving(delayMillis)) { -it } using
                    SizeTransform(clip = false)
            },
            contentAlignment = Alignment.CenterStart,
            label = "RolledIn",
        ) { shown ->
            // `shown` never changes within one slot, so this branch is stable. An empty slot
            // skips the focus animation entirely.
            if (shown != null) {
                // Same timing as the slide, so the content sharpens exactly as it settles.
                val focus =
                    transition.animateFloat(
                        transitionSpec = {
                            if (targetState == EnterExitState.Visible)
                                ThroughFocus.arriving(delayMillis)
                            else ThroughFocus.leaving(delayMillis)
                        },
                        label = "Focus",
                    ) {
                        if (it == EnterExitState.Visible) 1f else 0f
                    }
                // Read only inside the effect, so focus changes skip recomposition.
                val presence = remember(focus) { { focus.value } }
                Box(Modifier.withRoom({ room }) { dissolved(presence) }) { content(shown) }
            }
        }
    }
}
