/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.components

import androidx.compose.animation.core.AnimationVector
import androidx.compose.animation.core.AnimationVector4D
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.PathEasing
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.VectorizedDurationBasedAnimationSpec
import androidx.compose.animation.core.VectorizedFiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.sin

/*
 * The pace at which the song's cover moves between two places in the player: from the song to the
 * lyrics in the stacked player, and into full screen in the wide one. What travels moves at
 * Material's emphasized pace, quick off the mark and with a long, soft landing. What goes is gone in
 * the first moments, before anything has gone far, and what arrives shows as what travels lands, so
 * that nothing flies over what stays. What only comes back once all is in place, such as a title
 * beside the cover, waits for it.
 */

/** What travels, and what changes on the way with it, such as the cover's corners. */
internal fun <T> morphSpec(): FiniteAnimationSpec<T> = tween(MORPH_MS, easing = Emphasized)

internal fun <T> morphLeavingSpec(): FiniteAnimationSpec<T> =
    tween(LEAVE_MS, easing = FastOutLinearInEasing)

internal fun <T> morphArrivingSpec(): FiniteAnimationSpec<T> =
    tween(
        ARRIVE_MS,
        delayMillis = MORPH_MS - ARRIVE_MS - ARRIVE_EARLY_MS,
        easing = LinearOutSlowInEasing,
    )

internal fun <T> morphSettledSpec(): FiniteAnimationSpec<T> =
    tween(SETTLED_MS, delayMillis = MORPH_MS, easing = LinearOutSlowInEasing)

/** Bounds that travel along a slight arc, at the pace of [morphSpec]. */
internal fun coverArcSpec(): FiniteAnimationSpec<Rect> =
    SlightArc(MORPH_MS, Emphasized, CoverArcLift)

private val Emphasized =
    PathEasing(
        Path().apply {
            moveTo(0f, 0f)
            cubicTo(0.05f, 0f, 0.133333f, 0.06f, 0.166666f, 0.4f)
            cubicTo(0.208333f, 0.82f, 0.25f, 1f, 1f, 1f)
        }
    )

private const val MORPH_MS = 500
private const val LEAVE_MS = 120
private const val ARRIVE_MS = 260
private const val ARRIVE_EARLY_MS = 60
private const val SETTLED_MS = 200

/** How far the cover's path bows from a straight line, as a share of how far it goes. */
internal const val CoverArcLift = 0.1f

/**
 * How far a point [fraction] of the way along a path that goes [dx] by [dy] is off the straight
 * line, for a path that bows toward the top of the screen by [lift] of its length at its middle.
 * Unlike a quarter ellipse, the bow stays slight however far apart the two ends are.
 */
internal fun arcBow(dx: Float, dy: Float, fraction: Float, lift: Float): Offset {
    var nx = dy
    var ny = -dx
    if (ny > 0f) {
        nx = -nx
        ny = -ny
    }
    val bow = lift * sin(PI.toFloat() * fraction)
    return Offset(nx * bow, ny * bow)
}

/** Bounds that go from one place to the other along [arcBow], at the pace of [easing]. */
private class SlightArc(
    private val durationMillis: Int,
    private val easing: Easing,
    private val lift: Float,
) : FiniteAnimationSpec<Rect> {
    override fun <V : AnimationVector> vectorize(
        converter: TwoWayConverter<Rect, V>
    ): VectorizedFiniteAnimationSpec<V> = VectorizedSlightArc(durationMillis, easing, lift)
}

private class VectorizedSlightArc<V : AnimationVector>(
    override val durationMillis: Int,
    private val easing: Easing,
    private val lift: Float,
) : VectorizedDurationBasedAnimationSpec<V> {
    override val delayMillis: Int = 0

    override fun getValueFromNanos(
        playTimeNanos: Long,
        initialValue: V,
        targetValue: V,
        initialVelocity: V,
    ): V = valueAt(playTimeNanos, initialValue, targetValue)

    override fun getVelocityFromNanos(
        playTimeNanos: Long,
        initialValue: V,
        targetValue: V,
        initialVelocity: V,
    ): V {
        val before = valueAt(playTimeNanos - VELOCITY_STEP_NANOS, initialValue, targetValue)
        val after = valueAt(playTimeNanos, initialValue, targetValue)
        val perSecond = 1_000_000_000f / VELOCITY_STEP_NANOS
        @Suppress("UNCHECKED_CAST")
        return AnimationVector4D(
            (after.v1() - before.v1()) * perSecond,
            (after.v2() - before.v2()) * perSecond,
            (after.v3() - before.v3()) * perSecond,
            (after.v4() - before.v4()) * perSecond,
        )
            as V
    }

    private fun valueAt(playTimeNanos: Long, from: V, to: V): V {
        val t = (playTimeNanos / 1_000_000f / durationMillis).coerceIn(0f, 1f)
        val f = easing.transform(t)
        val bow =
            arcBow(
                dx = ((to.v1() + to.v3()) - (from.v1() + from.v3())) / 2f,
                dy = ((to.v2() + to.v4()) - (from.v2() + from.v4())) / 2f,
                fraction = f,
                lift = lift,
            )
        @Suppress("UNCHECKED_CAST")
        return AnimationVector4D(
            lerp(from.v1(), to.v1(), f) + bow.x,
            lerp(from.v2(), to.v2(), f) + bow.y,
            lerp(from.v3(), to.v3(), f) + bow.x,
            lerp(from.v4(), to.v4(), f) + bow.y,
        )
            as V
    }

    private fun V.v1() = (this as AnimationVector4D).v1

    private fun V.v2() = (this as AnimationVector4D).v2

    private fun V.v3() = (this as AnimationVector4D).v3

    private fun V.v4() = (this as AnimationVector4D).v4
}

private const val VELOCITY_STEP_NANOS = 1_000_000L

/** The cover's corners where it is small, beside the song's name over the lyrics. */
internal val SmallCoverCorner: Dp = 12.dp

/**
 * [base], with its corners going to [corner] as [fraction] goes to 1, read as it is drawn. The
 * cover's corners tighten as it shrinks, rather than turning it into a circle.
 */
@Stable
internal class MorphingCornerShape(
    private val base: Shape,
    private val corner: Dp,
    private val fraction: () -> Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val outline = base.createOutline(size, layoutDirection, density)
        val t = fraction().coerceIn(0f, 1f)
        if (t == 0f || outline !is Outline.Rounded) return outline
        val target = minOf(with(density) { corner.toPx() }, size.minDimension / 2f)
        val rect = outline.roundRect
        fun CornerRadius.toward() = CornerRadius(lerp(x, target, t), lerp(y, target, t))
        return Outline.Rounded(
            RoundRect(
                left = rect.left,
                top = rect.top,
                right = rect.right,
                bottom = rect.bottom,
                topLeftCornerRadius = rect.topLeftCornerRadius.toward(),
                topRightCornerRadius = rect.topRightCornerRadius.toward(),
                bottomRightCornerRadius = rect.bottomRightCornerRadius.toward(),
                bottomLeftCornerRadius = rect.bottomLeftCornerRadius.toward(),
            )
        )
    }
}
