/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp

/*
 * Renders lyric glow by redrawing the text faintly with a blurred shadow into an offscreen layer.
 * These caches reuse paints, bounds, and shadows across frames since glowing lines redraw every
 * frame.
 */

/**
 * The layer the glow is drawn into. On a dark backdrop it screens, which only ever lightens; on a
 * light one screening would wash the glow out, so it is drawn over.
 */
internal class BloomPaints(dark: Boolean) {
    val bloomLayer = Paint().apply { blendMode = if (dark) BlendMode.Screen else BlendMode.SrcOver }
}

internal class RectCache {
    private var left = Float.NaN
    private var top = Float.NaN
    private var right = Float.NaN
    private var bottom = Float.NaN
    private var cached = Rect.Zero

    fun get(left: Float, top: Float, right: Float, bottom: Float): Rect {
        if (left != this.left || top != this.top || right != this.right || bottom != this.bottom) {
            this.left = left
            this.top = top
            this.right = right
            this.bottom = bottom
            cached = Rect(left, top, right, bottom)
        }
        return cached
    }
}

private class ShadowCache {
    private var color = Color.Unspecified
    private var alpha = Float.NaN
    private var blur = Float.NaN
    private var cached = Shadow.None

    fun get(color: Color, alpha: Float, blurPx: Float): Shadow {
        if (color != this.color || alpha != this.alpha || blurPx != blur) {
            this.color = color
            this.alpha = alpha
            blur = blurPx
            cached = Shadow(color.copy(alpha = alpha), Offset.Zero, blurPx)
        }
        return cached
    }
}

/** Draws the wide accent glow and tighter bright core glow behind active lyric text. */
internal class GlowLayers {
    private val outer = ShadowCache()
    private val inner = ShadowCache()

    fun draw(
        scope: DrawScope,
        layout: TextLayoutResult,
        palette: LyricsPalette,
        outerAlpha: Float,
        innerAlpha: Float,
        outerBlurPx: Float,
        innerBlurPx: Float,
        topLeft: Offset = Offset.Zero,
    ) =
        with(scope) {
            val outerShadow = outer.get(palette.outerGlow, outerAlpha, outerBlurPx)
            val innerShadow = inner.get(palette.coreGlow, innerAlpha, innerBlurPx)
            if (outerAlpha > MIN_GLOW_ALPHA) {
                drawText(
                    layout,
                    color = palette.outerGlow.copy(alpha = outerAlpha * BLOOM_FILL_RATIO),
                    topLeft = topLeft,
                    shadow = outerShadow,
                )
            }
            if (innerAlpha > MIN_GLOW_ALPHA) {
                drawText(
                    layout,
                    color = palette.coreGlow.copy(alpha = innerAlpha * INNER_BLOOM_FILL_RATIO),
                    topLeft = topLeft,
                    shadow = innerShadow,
                )
            }
        }
}

/** Below this a glow is not drawn at all. */
internal const val MIN_GLOW_ALPHA = 0.005f

/** How far past the text the glow's layer reaches, in outer blur radii, so it is never cut. */
internal const val BLOOM_BOUNDS_PAD_MULTIPLIER = 1.25f

internal val OuterGlowBlur = 18.dp
internal val InnerGlowBlur = 5.dp

/** Maximum distance a line's glow extends past its text bounds, including word rise. */
internal val GlowReach
    get() = OuterGlowBlur * BLOOM_BOUNDS_PAD_MULTIPLIER + WordRise

private const val BLOOM_FILL_RATIO = 0.20f
private const val INNER_BLOOM_FILL_RATIO = 0.28f
