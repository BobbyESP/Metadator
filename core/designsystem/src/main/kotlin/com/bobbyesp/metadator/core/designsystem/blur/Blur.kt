/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
@file:OptIn(ExperimentalHazeApi::class)

package com.bobbyesp.metadator.core.designsystem.blur

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.blur.BlurRadiusSpec
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeInputSharing
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import kotlin.math.roundToInt

/*
 * App-wide blur API backed by Haze, keeping Haze internal to this module.
 *
 *   val behind = rememberBlurSource()
 *   List(Modifier.blurSource(behind))                                  // content passing beneath
 *   Bar(Modifier.frosted(behind, containerColor = surfaceContainer))   // floating surface over it
 *   Screen(Modifier.outOfFocus { radius })                             // content blurred in place
 *
 * Each modifier follows LocalBlurLevel automatically so callers never inspect device state.
 * Animated parameters (frost amount, blur radius) are lambdas read in the draw phase so animations
 * redraw without recomposing.
 */

/**
 * Content recorded with [blurSource] so a [frosted] surface or [blurHalo] can blur it. One instance
 * per screen is enough because every floating surface above it can share the same source.
 */
@Stable class BlurSource internal constructor(internal val state: HazeState)

/** A [BlurSource] for this composition. */
@Composable fun rememberBlurSource(): BlurSource = remember { BlurSource(HazeState()) }

/**
 * Records this content for floating surfaces above it. The recorded node must not contain those
 * surfaces.
 *
 * At [BlurLevel.Off] nothing is recorded and surfaces draw their container color alone. When
 * multiple surfaces blur the same source (such as a bar and a halo), it renders once and is shared.
 *
 * @param zIndex Stacking order among other sources sharing [source]. Higher values are recorded
 *   above lower ones, matching draw order.
 */
@Composable
fun Modifier.blurSource(source: BlurSource, zIndex: Float = 0f): Modifier {
    if (LocalBlurLevel.current == BlurLevel.Off) return this
    return hazeSource(source.state, zIndex = zIndex, inputSharing = HazeInputSharing.Auto)
}

/**
 * Frosts this surface by blurring what [source] records beneath it under a translucent
 * [containerColor]. Pass the color role the surface would use when solid so it preserves its place
 * in the color scheme. The surface's own container must be transparent and have no shadow, since
 * the frost provides visual separation.
 *
 * At [BlurLevel.Off] this draws [containerColor] nearly opaque as a solid fallback.
 *
 * Uses [HazeInput.Sources] instead of the window backdrop so blur works across windows (for
 * example, a popup menu frosting the list it opened over).
 *
 * @param shape Shape the frost is clipped to.
 * @param radius Blur radius for content beneath. Keep this fixed for the surface's lifetime because
 *   changing it rebuilds the blur.
 * @param containerOpacity Overrides the default tint opacity (see
 *   [BlurDefaults.LightContainerOpacity]) when a surface needs to show more of what is beneath.
 *   Lower values increase translucency at the expense of foreground contrast.
 * @param amount Frost intensity from 0 (transparent, showing underlying content sharply) to 1. Read
 *   during the draw phase so it can be animated without rebuilding the blur.
 */
@Composable
fun Modifier.frosted(
    source: BlurSource,
    containerColor: Color,
    shape: Shape = RectangleShape,
    radius: Dp = BlurDefaults.SurfaceRadius,
    containerOpacity: Float? = null,
    amount: () -> Float = FullAmount,
): Modifier {
    val style =
        remember(containerColor, radius, containerOpacity, amount) {
            frostStyle(containerColor, radius, containerOpacity, amount)
        }
    val clipped = if (shape === RectangleShape) this else clip(shape)
    if (LocalBlurLevel.current == BlurLevel.Off) {
        val solid = containerColor.copy(alpha = BlurDefaults.FallbackOpacity)
        return clipped.drawBehind { drawRect(solid, alpha = amount().coerceIn(0f, 1f)) }
    }
    return clipped.hazeBlur(input = HazeInput.Sources(source.state), style = style)
}

private val FullAmount = { 1f }

private fun frostStyle(
    containerColor: Color,
    radius: Dp,
    containerOpacity: Float?,
    amount: () -> Float,
): HazeBlurStyle {
    val opacity =
        containerOpacity?.coerceIn(0f, 1f)
            ?: if (containerColor.luminance() >= 0.5f) BlurDefaults.LightContainerOpacity
            else BlurDefaults.DarkContainerOpacity
    // Built once here instead of inside the style lambda, which Haze runs every frame while amount
    // animates.
    val tint = listOf(HazeColorEffect.tint(containerColor.copy(alpha = opacity)))
    val fallback = HazeColorEffect.tint(containerColor.copy(alpha = BlurDefaults.FallbackOpacity))
    return HazeBlurStyle {
        blurRadius(radius)
        noiseFactor(BlurDefaults.NoiseFactor)
        backgroundColor(containerColor)
        colorEffects(tint)
        fallbackColorEffect(fallback)
        alpha(amount())
    }
}

/**
 * Blurs this content by [radius], read during the draw phase so animations redraw without
 * recomposing. Whenever [radius] is zero or less (regardless of [bounded]), the blur modifier is
 * detached completely so the element avoids offscreen `RenderEffect` layer overhead, preserves
 * crisp subpixel text rendering, and does not clip outer glows (such as active lyric lines).
 *
 * Intended for whole screens, images, and defocused elements, and active only at [BlurLevel.Full].
 * Below that level—and below Android 12—content stays sharp, so pair it with a non-blur fallback
 * such as a scrim, solid surface, or stepped opacity.
 *
 * @param bounded Whether the blur stops at the element's edges (`true` for whole screens or cards;
 *   `false` for text lines or glows whose blur should spill softly past their bounds).
 */
@Composable
fun Modifier.outOfFocus(bounded: Boolean = true, radius: () -> Dp): Modifier {
    if (LocalBlurLevel.current != BlurLevel.Full) return this
    // Detach as soon as the quantized radius reaches 0 dp so sub-half-dp animation tails do not
    // keep an offscreen RenderEffect layer alive.
    val blurring by remember(radius) { computedStateOf { radius().value.roundToInt() > 0 } }
    if (!blurring) return this
    val treatment = if (bounded) BlurredEdgeTreatment.Rectangle else BlurredEdgeTreatment.Unbounded
    return blur {
        // Quantize to whole dp steps so continuous drags do not reallocate RenderEffects on every
        // pixel of movement.
        val stepped = radius().value.roundToInt().coerceAtLeast(0).dp
        blurRadiusSpec = BlurRadiusSpec.uniform(stepped)
        edgeTreatment = treatment
    }
}
