/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.blur

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import kotlin.math.roundToInt

/**
 * Lifts this element off the content beneath it with a soft blur halo instead of a dark shadow.
 * Content around the element blurs most strongly at its edge and returns to full sharpness [spread]
 * away.
 *
 * The halo follows [shape] with a true variable blur radius rather than alpha-blending a blurred
 * copy over sharp content, avoiding double-image artifacts. It blurs what [source] records, so
 * [source] must not contain this element.
 *
 * Draws behind the element and outside its bounds without affecting layout size. Inside a popup
 * whose window clips tightly to its content, pass [reserveSpace] = `true` so the halo claims layout
 * room and the popup host can offset for it.
 *
 * Active only when [BlurDefaults.isHaloAvailable] is true (Android 13+ at [BlurLevel.Full]);
 * elsewhere this is a no-op and callers should keep their elevation shadow.
 *
 * Keep this modifier outside enter and exit animations and animate [strength] instead, because
 * scaling or fading a layer containing the halo would spring and clip it to the element's bounds.
 *
 * @param strength Halo intensity from 0 (hidden, still keeping layout room) to 1, read in the draw
 *   phase so animations do not recompose. Scales blur radius and opacity together so surrounding
 *   content blurs progressively rather than fading in at full radius.
 */
@Composable
fun Modifier.blurHalo(
    source: BlurSource,
    shape: Shape,
    spread: Dp = BlurDefaults.HaloSpread,
    strength: () -> Float = { 1f },
    reserveSpace: Boolean = false,
): Modifier {
    if (!BlurDefaults.isHaloAvailable) return this

    val density = LocalDensity.current
    val spreadPx = with(density) { spread.roundToPx() }
    val dropPx = with(density) { BlurDefaults.haloDrop(spread).roundToPx() }
    // Reserve spread, downward drop, and outer edge padding so the downsampled halo reaches 0
    // before the layer boundary and never leaves a hairline clip seam.
    val marginPx = with(density) { BlurDefaults.haloMargin(spread).roundToPx() }
    val geometry = remember { HaloGeometry() }
    val progressive =
        remember(geometry) { HazeProgressive.forShader { geometry.progressiveShader(it) } }
    val mask =
        remember(geometry) {
            object : ShaderBrush() {
                override fun createShader(size: Size): Shader = geometry.maskShader(size)
            }
        }
    val surface = MaterialTheme.colorScheme.surface
    val style =
        remember(surface, progressive, mask, strength) {
            haloStyle(surface, progressive, mask, strength)
        }

    return this.layout { measurable, constraints ->
            val grow = 2 * marginPx
            val placeable =
                measurable.measure(
                    if (reserveSpace) constraints else constraints.offset(grow, grow)
                )
            val element =
                Size(
                    (placeable.width - grow).toFloat(),
                    (placeable.height - grow).toFloat(),
                )
            geometry.update(
                nodeWidth = placeable.width.toFloat(),
                margin = marginPx.toFloat(),
                spread = spreadPx.toFloat(),
                drop = dropPx.toFloat(),
                outline = shape.createOutline(element, layoutDirection, this),
            )
            if (reserveSpace) {
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            } else {
                layout(placeable.width - grow, placeable.height - grow) {
                    placeable.place(-marginPx, -marginPx)
                }
            }
        }
        .hazeBlur(input = HazeInput.Sources(source.state), style = style, expandLayerBounds = false)
        .layout { measurable, constraints ->
            val grow = 2 * marginPx
            val placeable = measurable.measure(constraints.offset(-grow, -grow))
            layout(placeable.width + grow, placeable.height + grow) {
                placeable.place(marginPx, marginPx)
            }
        }
}

/**
 * Stores halo geometry written during layout and read by the shader during the draw phase, avoiding
 * recomposition when the element moves or resizes.
 */
private class HaloGeometry {
    private var nodeWidth = 1f
    private var margin = 0f
    private var spread = 0f
    private var drop = 0f

    // Corner radii clockwise from top-left, in layout pixels.
    private val radii = FloatArray(4)

    private var progressiveShader: RuntimeShader? = null
    private var maskShader: RuntimeShader? = null

    fun update(nodeWidth: Float, margin: Float, spread: Float, drop: Float, outline: Outline) {
        this.nodeWidth = nodeWidth.coerceAtLeast(1f)
        this.margin = margin
        this.spread = spread
        this.drop = drop
        when (outline) {
            is Outline.Rounded -> {
                val rect = outline.roundRect
                radii[0] = rect.topLeftCornerRadius.x
                radii[1] = rect.topRightCornerRadius.x
                radii[2] = rect.bottomRightCornerRadius.x
                radii[3] = rect.bottomLeftCornerRadius.x
            }
            // Rectangles and arbitrary paths fall back to square bounds because the SDF only
            // handles rounded rects.
            else -> radii.fill(0f)
        }
    }

    /** Scales uniforms to the blur surface size requested by Haze. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun progressiveShader(size: Size): RuntimeShader {
        // Guarded by BlurDefaults.isHaloAvailable, which requires Android 13+.
        @Suppress("NewApi")
        val shader =
            progressiveShader
                ?: RuntimeShader(HaloProgressiveShaderSource).also { progressiveShader = it }
        return configure(shader, size)
    }

    /** Scales uniforms for the alpha mask that dissolves the outer halo edge to 0. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun maskShader(size: Size): RuntimeShader {
        // Guarded by BlurDefaults.isHaloAvailable, which requires Android 13+.
        @Suppress("NewApi")
        val shader = maskShader ?: RuntimeShader(HaloMaskShaderSource).also { maskShader = it }
        return configure(shader, size)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun configure(shader: RuntimeShader, size: Size): RuntimeShader {
        val scale = size.width / nodeWidth
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("margin", margin * scale)
        shader.setFloatUniform("spread", (spread * scale).coerceAtLeast(1f))
        shader.setFloatUniform("drop", drop * scale)
        shader.setFloatUniform(
            "radii",
            radii[0] * scale,
            radii[1] * scale,
            radii[2] * scale,
            radii[3] * scale,
        )
        return shader
    }
}

private const val HaloSdfPrologue =
    """
uniform float2 size;
uniform float margin;
uniform float spread;
uniform float drop;
uniform float4 radii;

float haloProgress(float2 position) {
    float2 center = size * 0.5;
    float2 halfExtent = max(center - margin, float2(0.0));
    float2 fromCenter = position - center - float2(0.0, drop);

    float radius = fromCenter.x < 0.0
        ? (fromCenter.y < 0.0 ? radii.x : radii.w)
        : (fromCenter.y < 0.0 ? radii.y : radii.z);
    radius = min(radius, min(halfExtent.x, halfExtent.y));

    float2 q = abs(fromCenter) - halfExtent + radius;
    float distance = min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0))) - radius;
    return clamp(distance / spread, 0.0, 1.0);
}
"""

/**
 * Computes per-pixel halo blur intensity from the signed distance to the element's rounded
 * rectangle (inset by `margin`). Keeps a soft non-zero floor so Haze's progressive shader never
 * crosses its abrupt r=1 to r=0 discretization cliff; [HaloMaskShaderSource] fades the outer tail
 * smoothly to transparent.
 */
private const val HaloProgressiveShaderSource =
    HaloSdfPrologue +
        """
half4 main(float2 position) {
    float t = haloProgress(position);
    float expDecay = (exp(-3.0 * t) - 0.049787) / (1.0 - 0.049787);
    float intensity = mix(0.12, 1.0, clamp(expDecay, 0.0, 1.0));
    return half4(0.0, 0.0, 0.0, intensity);
}
"""

/**
 * Alpha mask that fades the halo layer to 0 before `spread`, preventing Haze's downsampled buffer
 * from drawing a rectangular resolution seam around the floating element.
 */
private const val HaloMaskShaderSource =
    HaloSdfPrologue +
        """
half4 main(float2 position) {
    float t = haloProgress(position);
    float alpha = smoothstep(0.96, 0.35, t);
    return half4(0.0, 0.0, 0.0, alpha);
}
"""

/**
 * Builds the halo's blur, grain, and faint surface veil, scaled by [strength].
 *
 * Opacity tracks [strength] continuously while blur radius steps in whole dps so an animating halo
 * does not rebuild the blur on every frame; the continuous opacity hides the integer radius steps.
 */
private fun haloStyle(
    surface: Color,
    progressive: HazeProgressive,
    mask: ShaderBrush,
    strength: () -> Float,
): HazeBlurStyle {
    val veil = listOf(HazeColorEffect.tint(surface.copy(alpha = BlurDefaults.HaloVeilOpacity)))
    return HazeBlurStyle {
        val amount = strength().coerceIn(0f, 1f)
        blurRadius((BlurDefaults.HaloRadius.value * amount).roundToInt().dp)
        noiseFactor(BlurDefaults.HaloNoiseFactor)
        backgroundColor(surface)
        colorEffects(veil)
        progressive(progressive)
        mask(mask)
        alpha(amount)
    }
}
