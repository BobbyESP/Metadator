/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.navigation.motion

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MotionScheme
import androidx.compose.ui.unit.IntOffset
import androidx.navigationevent.NavigationEvent

/** Every transition between destinations, in one place. Screens contribute nothing. */
object NavigationMotion {
    private const val BEHIND_SCALE = 0.94f
    private const val HELD_SCALE = 0.9f
    private const val GESTURE_MS = 250
    private val Peek = CubicBezierEasing(0f, 0f, 0f, 1f)
    private val Leave = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    /**
     * Forward transition where the new screen springs in from the end as the old screen steps back.
     */
    fun AnimatedContentTransitionScope<*>.forward(motion: MotionScheme): ContentTransform {
        val travel = motion.defaultSpatialSpec<IntOffset>().toThePixel()
        val arriving =
            slideIntoContainer(SlideDirection.Start, travel) + fadeIn(motion.fastEffectsSpec())
        val steppingBack =
            slideOutOfContainer(SlideDirection.Start, travel) { it / 4 } +
                scaleOut(motion.defaultSpatialSpec(), targetScale = BEHIND_SCALE) +
                fadeOut(motion.defaultEffectsSpec())
        return arriving togetherWith steppingBack
    }

    /**
     * Backward transition where the current screen exits to the end as the previous screen steps
     * up.
     */
    fun AnimatedContentTransitionScope<*>.backward(motion: MotionScheme): ContentTransform {
        val travel = motion.defaultSpatialSpec<IntOffset>().toThePixel()
        val steppingUp =
            slideIntoContainer(SlideDirection.End, travel) { it / 4 } +
                scaleIn(motion.defaultSpatialSpec(), initialScale = BEHIND_SCALE) +
                fadeIn(motion.fastEffectsSpec())
        val leaving = slideOutOfContainer(SlideDirection.End, travel)
        return steppingUp togetherWith leaving
    }

    /**
     * Predictive back gesture transition that shrinks the current screen under the finger to reveal
     * the screen behind, then slides it out in the swipe direction.
     *
     * Uses equal-duration tweens instead of theme springs because `NavDisplay` seeks this
     * transition by gesture progress, and springs would advance on separate timelines under the
     * same gesture.
     */
    fun predictiveBack(@NavigationEvent.SwipeEdge swipeEdge: Int): ContentTransform {
        val direction = if (swipeEdge == NavigationEvent.EDGE_RIGHT) -1 else 1
        return (scaleIn(tween(GESTURE_MS, easing = Peek), initialScale = BEHIND_SCALE) +
            fadeIn(tween(GESTURE_MS / 3, easing = LinearEasing))) togetherWith
            (scaleOut(tween(GESTURE_MS, easing = Peek), targetScale = HELD_SCALE) +
                slideOutHorizontally(tween(GESTURE_MS, easing = Leave)) { direction * it })
    }

    /**
     * Adds a 1-pixel visibility threshold so position springs finish promptly instead of keeping
     * both screens composed while settling sub-pixel deltas.
     */
    private fun FiniteAnimationSpec<IntOffset>.toThePixel(): FiniteAnimationSpec<IntOffset> =
        if (this is SpringSpec) spring(dampingRatio, stiffness, IntOffset.VisibilityThreshold)
        else this
}
