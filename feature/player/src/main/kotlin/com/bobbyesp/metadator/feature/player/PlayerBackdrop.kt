/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.util.lerp
import com.bobbyesp.metadator.core.designsystem.theme.LocalDarkTheme
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.ui.component.rememberArtworkWash
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * What the full player is drawn on, in every layout: a calm, seamless liquid-mesh wash of the
 * cover's colors under an adaptive surface veil, so the screen breathes with the song without hard
 * edges, banding, or contrast loss. Changing songs smoothly morphs the mesh colors in place.
 *
 * On Android 13+ (API 33+) this renders in a single GPU AGSL shader pass with organic domain-warped
 * color fields and subtle dithering; on earlier versions and Compose previews it draws oversized,
 * edge-free radial color orbs. Nothing uses rectangular image rotation, so there are never rotating
 * corners at any aspect ratio, and no Haze blur is needed.
 *
 * @param isPlaying while playing, the mesh flows calmly; pausing brings it smoothly to rest
 * @param immersive when the player chrome hides for fullscreen lyrics, the veil opens slightly so
 *   the living colors carry more depth behind the lyrics
 */
@Composable
internal fun PlayerBackdrop(
    track: Track?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    immersive: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val dark = LocalDarkTheme.current
    val motion = MaterialTheme.motionScheme
    val inspection = LocalInspectionMode.current

    val wash =
        if (track?.artworkRef != null) {
            rememberArtworkWash(track.artworkRef?.uri, track.artworkCacheKey)
        } else {
            null
        }
    val fallbackPalette =
        remember(
            colors.primaryContainer,
            colors.tertiaryContainer,
            colors.secondaryContainer,
            colors.surface,
        ) {
            BackdropPalette(
                c0 = colors.primaryContainer,
                c1 = colors.tertiaryContainer,
                c2 = colors.secondaryContainer,
                c3 = lerp(colors.primaryContainer, colors.surface, 0.45f),
            )
        }
    val targetPalette =
        remember(wash, fallbackPalette, dark) {
            (wash?.extractPalette() ?: fallbackPalette).tonedForBackdrop(dark)
        }

    val colorSpec = motion.slowEffectsSpec<Color>()
    val c0 = animateColorAsState(targetPalette.c0, colorSpec, label = "BackdropC0")
    val c1 = animateColorAsState(targetPalette.c1, colorSpec, label = "BackdropC1")
    val c2 = animateColorAsState(targetPalette.c2, colorSpec, label = "BackdropC2")
    val c3 = animateColorAsState(targetPalette.c3, colorSpec, label = "BackdropC3")

    val drift = rememberBackdropDrift(isPlaying = isPlaying && track != null)
    val immersiveFraction =
        animateFloatAsState(
            targetValue = if (immersive) 1f else 0f,
            animationSpec = motion.slowEffectsSpec(),
            label = "BackdropImmersive",
        )

    if (!inspection && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        LiquidMeshShaderBackdrop(
            c0 = c0,
            c1 = c1,
            c2 = c2,
            c3 = c3,
            surface = colors.surface,
            dark = dark,
            drift = drift,
            immersiveFraction = immersiveFraction,
            modifier = modifier,
        )
    } else {
        RadialOrbsBackdrop(
            c0 = c0,
            c1 = c1,
            c2 = c2,
            c3 = c3,
            surface = colors.surface,
            dark = dark,
            drift = drift,
            immersiveFraction = immersiveFraction,
            modifier = modifier,
        )
    }
}

/**
 * Single-pass AGSL liquid-mesh backdrop (API 33+). Four aspect-corrected Gaussian color fields
 * drift smoothly through subtle domain warping, composited with the adaptive surface veil, radial
 * vignette, and micro-dithering in one draw call with zero rectangular edges.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun LiquidMeshShaderBackdrop(
    c0: State<Color>,
    c1: State<Color>,
    c2: State<Color>,
    c3: State<Color>,
    surface: Color,
    dark: Boolean,
    drift: BackdropDrift,
    immersiveFraction: State<Float>,
    modifier: Modifier,
) {
    val shader = remember { RuntimeShader(LiquidMeshShaderSource) }
    val brush = remember(shader) { ShaderBrush(shader) }

    Box(
        modifier.clipToBounds().drawWithCache {
            shader.setFloatUniform(
                "u_resolution",
                size.width.coerceAtLeast(1f),
                size.height.coerceAtLeast(1f),
            )
            onDrawBehind {
                val fraction = immersiveFraction.value.coerceIn(0f, 1f)
                val veilAlpha =
                    if (dark) lerp(DARK_VEIL, DARK_IMMERSIVE_VEIL, fraction)
                    else lerp(LIGHT_VEIL, LIGHT_IMMERSIVE_VEIL, fraction)
                val vignetteAlpha =
                    if (dark) lerp(DARK_REST_VIGNETTE_ALPHA, DARK_VIGNETTE_ALPHA, fraction) else 0f

                shader.setFloatUniform("u_time", drift.timeSeconds)
                shader.setColorUniform("u_c0", c0.value)
                shader.setColorUniform("u_c1", c1.value)
                shader.setColorUniform("u_c2", c2.value)
                shader.setColorUniform("u_c3", c3.value)
                shader.setColorUniform("u_surface", surface)
                shader.setFloatUniform("u_veil", veilAlpha)
                shader.setFloatUniform("u_vignette", vignetteAlpha)
                drawRect(brush)
            }
        }
    )
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun RuntimeShader.setColorUniform(name: String, color: Color) {
    setFloatUniform(name, color.red, color.green, color.blue)
}

/**
 * Edge-free radial-orb fallback for Android 8–12 and Compose previews. Oversized circular gradients
 * fade completely to transparent so no hard boundary ever appears at any aspect ratio.
 */
@Composable
private fun RadialOrbsBackdrop(
    c0: State<Color>,
    c1: State<Color>,
    c2: State<Color>,
    c3: State<Color>,
    surface: Color,
    dark: Boolean,
    drift: BackdropDrift,
    immersiveFraction: State<Float>,
    modifier: Modifier,
) {
    Box(
        modifier.clipToBounds().drawWithCache {
            val w = size.width
            val h = size.height
            val maxDim = size.maxDimension.coerceAtLeast(1f)
            val orbRadius = maxDim * 0.78f
            val vignette =
                Brush.radialGradient(
                    0f to Color.Transparent,
                    0.6f to Color.Transparent,
                    1f to Color.Black.copy(alpha = DARK_VIGNETTE_ALPHA),
                    radius = maxDim * 0.8f,
                )
            onDrawBehind {
                val t = drift.timeSeconds
                val fraction = immersiveFraction.value.coerceIn(0f, 1f)
                drawRect(lerp(c0.value, c3.value, 0.5f))

                val p0 =
                    Offset(
                        w * (0.25f + 0.18f * sin(t * 0.23f)),
                        h * (0.24f + 0.16f * cos(t * 0.19f)),
                    )
                val p1 =
                    Offset(
                        w * (0.76f + 0.16f * cos(t * 0.17f)),
                        h * (0.28f + 0.18f * sin(t * 0.21f)),
                    )
                val p2 =
                    Offset(
                        w * (0.28f + 0.17f * cos(t * 0.15f)),
                        h * (0.76f + 0.15f * sin(t * 0.24f)),
                    )
                val p3 =
                    Offset(
                        w * (0.74f + 0.16f * sin(t * 0.20f)),
                        h * (0.74f + 0.16f * cos(t * 0.16f)),
                    )

                drawCircle(
                    brush =
                        Brush.radialGradient(
                            listOf(c0.value.copy(alpha = 0.85f), Color.Transparent),
                            p0,
                            orbRadius,
                        ),
                    radius = orbRadius,
                    center = p0,
                )
                drawCircle(
                    brush =
                        Brush.radialGradient(
                            listOf(c1.value.copy(alpha = 0.82f), Color.Transparent),
                            p1,
                            orbRadius,
                        ),
                    radius = orbRadius,
                    center = p1,
                )
                drawCircle(
                    brush =
                        Brush.radialGradient(
                            listOf(c2.value.copy(alpha = 0.80f), Color.Transparent),
                            p2,
                            orbRadius,
                        ),
                    radius = orbRadius,
                    center = p2,
                )
                drawCircle(
                    brush =
                        Brush.radialGradient(
                            listOf(c3.value.copy(alpha = 0.78f), Color.Transparent),
                            p3,
                            orbRadius,
                        ),
                    radius = orbRadius,
                    center = p3,
                )

                val veilAlpha =
                    if (dark) lerp(DARK_VEIL, DARK_IMMERSIVE_VEIL, fraction)
                    else lerp(LIGHT_VEIL, LIGHT_IMMERSIVE_VEIL, fraction)
                drawRect(surface, alpha = veilAlpha)
                if (dark) {
                    val vignetteAlpha =
                        lerp(DARK_REST_VIGNETTE_ALPHA, DARK_VIGNETTE_ALPHA, fraction)
                    drawRect(vignette, alpha = vignetteAlpha / DARK_VIGNETTE_ALPHA)
                }
            }
        }
    )
}

private data class BackdropPalette(val c0: Color, val c1: Color, val c2: Color, val c3: Color)

/**
 * Samples four well-separated spots from the already-averaged [ImageBitmap] wash. Because the wash
 * is only 128 px wide and pre-blurred, reading four pixels is instantaneous and never picks noise.
 */
private fun ImageBitmap.extractPalette(): BackdropPalette {
    val w = width.coerceAtLeast(1)
    val h = height.coerceAtLeast(1)
    val pixel = IntArray(1)

    fun sample(fx: Float, fy: Float): Color {
        val x = (w * fx).toInt().coerceIn(0, w - 1)
        val y = (h * fy).toInt().coerceIn(0, h - 1)
        readPixels(buffer = pixel, startX = x, startY = y, width = 1, height = 1)
        return Color(pixel[0])
    }

    return BackdropPalette(
        c0 = sample(0.24f, 0.24f),
        c1 = sample(0.76f, 0.26f),
        c2 = sample(0.26f, 0.76f),
        c3 = sample(0.76f, 0.74f),
    )
}

/**
 * Prevents bright or white album covers from washing out luminous dark-mode lyrics while keeping
 * rich colors saturated. Light mode keeps the raw sampled palette untouched.
 */
private fun BackdropPalette.tonedForBackdrop(dark: Boolean): BackdropPalette {
    if (!dark) return this
    return BackdropPalette(
        c0 = c0.tonedForDarkBackdrop(),
        c1 = c1.tonedForDarkBackdrop(),
        c2 = c2.tonedForDarkBackdrop(),
        c3 = c3.tonedForDarkBackdrop(),
    )
}

private fun Color.tonedForDarkBackdrop(): Color {
    val lum = luminance()
    if (lum <= DARK_MAX_LUMINANCE) return this
    // Scale RGB channels uniformly so hue and saturation stay intact while bright covers settle
    // smoothly below a dark-mode ceiling without a step discontinuity at the threshold.
    val scale = (DARK_MAX_LUMINANCE / lum).pow(DARK_ATTENUATION_EXPONENT)
    return copy(
        red = (red * scale).coerceIn(0f, 1f),
        green = (green * scale).coerceIn(0f, 1f),
        blue = (blue * scale).coerceIn(0f, 1f),
    )
}

/**
 * Meditative time counter for the ambient mesh, advancing smoothly while music plays and coasting
 * gently to a halt when paused so frames are never requested while idle.
 */
@Stable
private class BackdropDrift {
    var timeSeconds by mutableFloatStateOf(INITIAL_TIME_SECONDS)
        private set

    private var speed = 0f

    /** Advances by [elapsedMs] toward [targetSpeed] (0 or 1); returns false once fully at rest. */
    fun step(elapsedMs: Float, targetSpeed: Float): Boolean {
        val clampedMs = elapsedMs.coerceIn(0f, MAX_FRAME_STEP_MS)
        val rampMs = if (targetSpeed > speed) SPEED_UP_MS else SLOW_DOWN_MS
        val step = clampedMs / rampMs
        speed =
            if (targetSpeed > speed) (speed + step).coerceAtMost(targetSpeed)
            else (speed - step).coerceAtLeast(targetSpeed)
        if (speed <= 0f && targetSpeed <= 0f) return false
        timeSeconds = (timeSeconds + (clampedMs * speed) / 1_000f) % WRAP_SECONDS
        return true
    }
}

@Composable
private fun rememberBackdropDrift(isPlaying: Boolean): BackdropDrift {
    val drift = remember { BackdropDrift() }
    val inspection = LocalInspectionMode.current
    LaunchedEffect(drift, isPlaying, inspection) {
        if (inspection) return@LaunchedEffect
        val target = if (isPlaying) 1f else 0f
        var lastNanos = withFrameNanos { it }
        while (true) {
            val nowNanos = withFrameNanos { it }
            val elapsedMs = ((nowNanos - lastNanos) / NANOS_PER_MS).toFloat()
            lastNanos = nowNanos
            if (!drift.step(elapsedMs, target)) break
        }
    }
    return drift
}

/**
 * Seamless domain-warped 4-field liquid mesh shader. Works identically on portrait phones, tablets,
 * and wide windows with zero rectangular boundaries and micro-dithering to eliminate dark banding.
 */
private const val LiquidMeshShaderSource =
    """
uniform float2 u_resolution;
uniform float u_time;
uniform float3 u_c0;
uniform float3 u_c1;
uniform float3 u_c2;
uniform float3 u_c3;
uniform float3 u_surface;
uniform float u_veil;
uniform float u_vignette;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / u_resolution;
    float aspect = u_resolution.x / max(u_resolution.y, 1.0);

    // Gentle organic domain warp so color pockets flow like liquid silk.
    float t = u_time * 0.22;
    float2 warped = uv;
    warped.x += 0.08 * sin(uv.y * 3.1 + t * 1.15) + 0.05 * cos(uv.x * 2.4 - t * 0.85);
    warped.y += 0.08 * cos(uv.x * 2.9 - t * 0.95) + 0.05 * sin(uv.y * 2.2 + t * 1.05);

    // Four slowly orbiting centers in normalized space.
    float2 p0 = float2(0.24 + 0.20 * sin(t * 0.91),        0.22 + 0.18 * cos(t * 0.73));
    float2 p1 = float2(0.78 + 0.18 * cos(t * 0.67 + 1.2),  0.26 + 0.20 * sin(t * 0.83 + 0.4));
    float2 p2 = float2(0.26 + 0.19 * cos(t * 0.79 + 2.5),  0.78 + 0.18 * sin(t * 0.61 + 1.1));
    float2 p3 = float2(0.76 + 0.20 * sin(t * 0.63 + 3.7),  0.76 + 0.19 * cos(t * 0.89 + 2.0));

    // Aspect-corrected distances keep every lobe smoothly rounded on tall phones and wide tablets.
    float2 scale = aspect > 1.0 ? float2(aspect * 0.65, 1.0) : float2(1.0, (1.0 / aspect) * 0.65);
    float d0 = length((warped - p0) * scale);
    float d1 = length((warped - p1) * scale);
    float d2 = length((warped - p2) * scale);
    float d3 = length((warped - p3) * scale);

    float w0 = exp(-2.3 * d0 * d0);
    float w1 = exp(-2.3 * d1 * d1);
    float w2 = exp(-2.3 * d2 * d2);
    float w3 = exp(-2.3 * d3 * d3);
    float wSum = w0 + w1 + w2 + w3 + 0.0001;

    float3 mesh = (u_c0 * w0 + u_c1 * w1 + u_c2 * w2 + u_c3 * w3) / wSum;

    // Adaptive surface veil for effortless lyric contrast in both light and dark themes.
    float3 col = mix(mesh, u_surface, u_veil);

    // Soft outer radial vignette in dark mode.
    float2 centered = (uv - 0.5) * 2.0;
    float vig = smoothstep(0.55, 1.45, length(centered));
    col = mix(col, float3(0.0), vig * u_vignette);

    // Interleaved gradient micro-dither (+/- 0.5/255) removes 8-bit gradient banding.
    float dither = fract(52.9829189 * fract(dot(fragCoord, float2(0.06711056, 0.00583715)))) - 0.5;
    col = clamp(col + dither / 255.0, 0.0, 1.0);

    return half4(half3(col), 1.0);
}
"""

private const val NANOS_PER_MS = 1_000_000.0
private const val MAX_FRAME_STEP_MS = 64f
private const val SPEED_UP_MS = 900f
private const val SLOW_DOWN_MS = 1_200f
private const val INITIAL_TIME_SECONDS = 4.2f

/** Large multiple of 2*pi so wrapping never causes any visible discontinuity. */
private const val WRAP_SECONDS = (2.0 * PI * 1_000.0).toFloat()

private const val DARK_VEIL = 0.46f
private const val DARK_IMMERSIVE_VEIL = 0.36f
private const val LIGHT_VEIL = 0.72f
private const val LIGHT_IMMERSIVE_VEIL = 0.66f
private const val DARK_REST_VIGNETTE_ALPHA = 0.18f
private const val DARK_VIGNETTE_ALPHA = 0.32f
private const val DARK_MAX_LUMINANCE = 0.55f
private const val DARK_ATTENUATION_EXPONENT = 0.68f
