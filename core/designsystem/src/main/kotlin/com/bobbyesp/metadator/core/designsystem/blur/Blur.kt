/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
@file:OptIn(ExperimentalHazeApi::class)

package com.bobbyesp.metadator.core.designsystem.blur

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.blur.BlurRadiusSpec
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeInputSharing
import dev.chrisbanes.haze.HazeProgressive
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

/** The edge of a [fadingFrost] where what passes beneath is sharp again. */
enum class ClearEdge {
    Top,
    Bottom,
}

/**
 * A frost effect whose blur and tint thin out toward [clearEdge] over the last [fade], letting
 * scrolling content soften gradually under a bar instead of clipping sharply at its edge.
 *
 * Active only when [BlurDefaults.isHaloAvailable] is true, because Haze can vary blur radius in a
 * single pass on Android 13+ whereas older versions would require multiple blur bands. Elsewhere
 * this is a no-op. Static content redraws nothing; it only costs work while underlying content
 * moves.
 *
 * @param amount Frost intensity read during the draw phase. Pass 0 when nothing lies beneath to
 *   blur.
 */
@Composable
fun Modifier.fadingFrost(
    source: BlurSource,
    containerColor: Color,
    clearEdge: ClearEdge,
    fade: Dp,
    containerOpacity: Float? = null,
    amount: () -> Float = FullAmount,
): Modifier {
    if (!BlurDefaults.isHaloAvailable) return this
    val fadePx = with(LocalDensity.current) { fade.toPx() }
    val geometry = remember { FadingFrostGeometry() }
    val progressive = remember(geometry) { HazeProgressive.forShader { geometry.shader(it) } }
    val style =
        remember(containerColor, containerOpacity, amount, progressive) {
            frostStyle(
                containerColor,
                BlurDefaults.SurfaceRadius,
                containerOpacity,
                amount,
                progressive,
            )
        }
    return layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            geometry.update(
                nodeHeight = placeable.height.toFloat(),
                fadePx = fadePx,
                fromTop = clearEdge == ClearEdge.Top,
            )
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }
        .hazeBlur(input = HazeInput.Sources(source.state), style = style)
}

/**
 * Holds [fadingFrost] dimensions updated in layout and read by the progressive AGSL shader in draw,
 * avoiding a Frame-1 `onSizeChanged` recomposition while keeping a C1-smooth clear edge.
 */
private class FadingFrostGeometry {
    private var nodeHeight = 1f
    private var fadePx = 1f
    private var fromTop = 1f
    private var shader: RuntimeShader? = null

    fun update(nodeHeight: Float, fadePx: Float, fromTop: Boolean) {
        this.nodeHeight = nodeHeight.coerceAtLeast(1f)
        this.fadePx = fadePx.coerceAtLeast(1f)
        this.fromTop = if (fromTop) 1f else 0f
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun shader(size: Size): RuntimeShader {
        // Guarded by BlurDefaults.isHaloAvailable, which requires Android 13+.
        @Suppress("NewApi")
        val shader =
            shader
                ?: RuntimeShader(FadingFrostShaderSource).also {
                    shader = it
                }
        val scale = size.height / nodeHeight
        val fadeSpan = (fadePx * scale).coerceIn(1f, size.height.coerceAtLeast(1f))
        shader.setFloatUniform("height", size.height.coerceAtLeast(1f))
        shader.setFloatUniform("fadeSpan", fadeSpan)
        shader.setFloatUniform("fromTop", fromTop)
        return shader
    }
}

/**
 * Smoothstep vertical fade inset 12% from the clear edge so both intensity and slope are strictly 0
 * before the Haze layer boundary, preventing a faint horizontal cutoff line.
 */
private const val FadingFrostShaderSource =
    """
uniform float height;
uniform float fadeSpan;
uniform float fromTop;

half4 main(float2 position) {
    float dist = fromTop > 0.5 ? position.y : (height - position.y);
    float raw = clamp(dist / fadeSpan, 0.0, 1.0);
    float t = clamp((raw - 0.12) / 0.88, 0.0, 1.0);
    float intensity = smoothstep(0.0, 1.0, t);
    return half4(0.0, 0.0, 0.0, intensity);
}
"""

private fun frostStyle(
    containerColor: Color,
    radius: Dp,
    containerOpacity: Float?,
    amount: () -> Float,
    progressive: HazeProgressive? = null,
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
        progressive?.let { progressive(it) }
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
    val blurring by remember(radius) { computedStateOf { radius() > 0.dp } }
    if (!blurring) return this
    val treatment = if (bounded) BlurredEdgeTreatment.Rectangle else BlurredEdgeTreatment.Unbounded
    return blur {
        val r = radius()
        // Quantize to 0.5 dp steps so continuous drags do not reallocate RenderEffects every pixel.
        val stepped = if (r > 0.dp) ((r.value * 2f).roundToInt() / 2f).dp else 0.dp
        blurRadiusSpec = BlurRadiusSpec.uniform(stepped)
        edgeTreatment = treatment
    }
}
