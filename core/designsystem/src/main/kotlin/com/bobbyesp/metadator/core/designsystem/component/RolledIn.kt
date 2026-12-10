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
 * Animation timings for elements replacing each other through focus. The outgoing element starts
 * slowly and accelerates as it leaves, while the incoming element starts once the exit is underway
 * and decelerates to a stop.
 *
 * Uses Material's emphasized accelerate and decelerate tweens instead of the theme's springs
 * because a spring cannot start slowly and end at peak velocity.
 */
object ThroughFocus {
    /** Timing for an outgoing element, accelerating from rest to peak velocity. */
    fun <T> leaving(delayMillis: Int = 0): FiniteAnimationSpec<T> =
        tween(LEAVE_MS, delayMillis = delayMillis, easing = EmphasizedAccelerate)

    /** Timing for an incoming element, delayed behind the outgoing one and decelerating to rest. */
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
 * Rolls content vertically into place like counter digits, sliding up from below while sharpening
 * into focus and rolling out over the top when replaced.
 *
 * Leaves transitions unclipped because outgoing content blurs and fades before overlapping its
 * neighbors.
 *
 * @param target Value to display, or `null` to display nothing.
 * @param modifier Modifier applied to the outer container.
 * @param delayMillis Extra stagger delay before this transition starts.
 * @param room Extra margin beyond bounds so effects like glows are not clipped while rolling.
 * @param content Composable content for a non-null [target].
 */
@Composable
fun <T : Any> RolledIn(
    target: T?,
    modifier: Modifier = Modifier,
    delayMillis: Int = 0,
    room: Dp = 0.dp,
    content: @Composable (T) -> Unit,
) {
    // Apply the caller's modifier on a wrapper rather than AnimatedContent so a fixed width does
    // not cause content exiting to null to slide sideways as well as up.
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        AnimatedContent(
            targetState = target,
            transitionSpec = {
                // Omit fade here because dissolved() already fades the content in and out.
                slideInVertically(ThroughFocus.arriving(delayMillis)) { it } togetherWith
                    slideOutVertically(ThroughFocus.leaving(delayMillis)) { -it } using
                    SizeTransform(clip = false)
            },
            contentAlignment = Alignment.CenterStart,
            label = "RolledIn",
        ) { shown ->
            // Each slot keeps a constant `shown` value, so skipping the animation for null is safe.
            if (shown != null) {
                // Match the slide timing so content sharpens exactly as it settles.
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
                // Read inside the draw-phase effect so focus animation skips recomposition.
                val presence = remember(focus) { { focus.value } }
                Box(Modifier.withRoom({ room }) { dissolved(presence) }) { content(shown) }
            }
        }
    }
}
