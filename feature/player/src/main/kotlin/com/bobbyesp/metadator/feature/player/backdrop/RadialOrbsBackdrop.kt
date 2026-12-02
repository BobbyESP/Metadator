/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.backdrop

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import kotlin.math.cos
import kotlin.math.sin

/**
 * The backdrop without a shader, for Android 8 to 12 and for previews: four radial gradients,
 * larger than the screen and fading to nothing, so none of them shows an edge.
 */
@Composable
internal fun RadialOrbsBackdrop(
    palette: AnimatedBackdropPalette,
    veil: BackdropVeil,
    drift: BackdropDrift,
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
                drawRect(lerp(palette.c0.value, palette.c3.value, 0.5f))
                drawOrb(
                    palette.c0.value.copy(alpha = 0.85f),
                    Offset(
                        w * (0.25f + 0.18f * sin(t * 0.23f)),
                        h * (0.24f + 0.16f * cos(t * 0.19f)),
                    ),
                    orbRadius,
                )
                drawOrb(
                    palette.c1.value.copy(alpha = 0.82f),
                    Offset(
                        w * (0.76f + 0.16f * cos(t * 0.17f)),
                        h * (0.28f + 0.18f * sin(t * 0.21f)),
                    ),
                    orbRadius,
                )
                drawOrb(
                    palette.c2.value.copy(alpha = 0.80f),
                    Offset(
                        w * (0.28f + 0.17f * cos(t * 0.15f)),
                        h * (0.76f + 0.15f * sin(t * 0.24f)),
                    ),
                    orbRadius,
                )
                drawOrb(
                    palette.c3.value.copy(alpha = 0.78f),
                    Offset(
                        w * (0.74f + 0.16f * sin(t * 0.20f)),
                        h * (0.74f + 0.16f * cos(t * 0.16f)),
                    ),
                    orbRadius,
                )
                drawRect(veil.surface, alpha = veil.alpha())
                if (veil.dark) {
                    drawRect(vignette, alpha = veil.vignetteAlpha() / DARK_VIGNETTE_ALPHA)
                }
            }
        }
    )
}

private fun DrawScope.drawOrb(color: Color, center: Offset, radius: Float) {
    drawCircle(
        brush = Brush.radialGradient(listOf(color, Color.Transparent), center, radius),
        radius = radius,
        center = center,
    )
}
