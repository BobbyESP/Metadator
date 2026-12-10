/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.backdrop

import android.graphics.Bitmap
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.util.lerp
import kotlin.math.pow

internal data class BackdropPalette(val c0: Color, val c1: Color, val c2: Color, val c3: Color)

/**
 * Four colors from well apart on the cover's wash. The wash is already small and blurred, so four
 * pixels are enough and never land on noise.
 */
internal fun ImageBitmap.extractPalette(): BackdropPalette {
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
 * In the dark theme, darkens bright colors so a white cover does not wash out the lyrics over it.
 * The light theme keeps the cover's colors as they are.
 */
internal fun BackdropPalette.tonedForBackdrop(dark: Boolean): BackdropPalette {
    if (!dark) return this
    return BackdropPalette(
        c0 = c0.tonedForDarkBackdrop(),
        c1 = c1.tonedForDarkBackdrop(),
        c2 = c2.tonedForDarkBackdrop(),
        c3 = c3.tonedForDarkBackdrop(),
    )
}

/**
 * Applies the same dark-theme luminance attenuation as [BackdropPalette.tonedForBackdrop] to the
 * full wash bitmap so wash-based elements match the backdrop. Processed per pixel because the
 * nonlinear luminance curve cannot be expressed with a color matrix.
 */
internal fun ImageBitmap.tonedForBackdrop(dark: Boolean): ImageBitmap {
    if (!dark) return this
    val pixels = IntArray(width * height)
    readPixels(pixels)
    for (i in pixels.indices) pixels[i] = Color(pixels[i]).tonedForDarkBackdrop().toArgb()
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
}

private fun Color.tonedForDarkBackdrop(): Color {
    val lum = luminance()
    if (lum <= DARK_MAX_LUMINANCE) return this
    // Use a smooth curve instead of a hard clamp so covers just above and below the threshold stay
    // visually distinct.
    val scale = (DARK_MAX_LUMINANCE / lum).pow(DARK_ATTENUATION_EXPONENT)
    return copy(
        red = (red * scale).coerceIn(0f, 1f),
        green = (green * scale).coerceIn(0f, 1f),
        blue = (blue * scale).coerceIn(0f, 1f),
    )
}

/**
 * The veil of the surface color over the colors, and in the dark theme a vignette at the edges.
 * Both open up a little while the controls are hidden.
 */
internal class BackdropVeil(val surface: Color, val dark: Boolean, val immersive: State<Float>) {
    fun alpha(): Float {
        val fraction = immersive.value.coerceIn(0f, 1f)
        return if (dark) lerp(DARK_VEIL, DARK_IMMERSIVE_VEIL, fraction)
        else lerp(LIGHT_VEIL, LIGHT_IMMERSIVE_VEIL, fraction)
    }

    fun vignetteAlpha(): Float =
        if (dark)
            lerp(DARK_REST_VIGNETTE_ALPHA, DARK_VIGNETTE_ALPHA, immersive.value.coerceIn(0f, 1f))
        else 0f
}

internal const val DARK_VIGNETTE_ALPHA = 0.32f

private const val DARK_VEIL = 0.46f
private const val DARK_IMMERSIVE_VEIL = 0.36f
private const val LIGHT_VEIL = 0.72f
private const val LIGHT_IMMERSIVE_VEIL = 0.66f
private const val DARK_REST_VIGNETTE_ALPHA = 0.18f
private const val DARK_MAX_LUMINANCE = 0.55f
private const val DARK_ATTENUATION_EXPONENT = 0.68f
