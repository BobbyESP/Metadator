/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.render

import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.util.lerp

internal class LineBloomCache {
    val bounds = RectCache()
    val glow = GlowLayers()
}

/**
 * Draws a whole-line synced lyric with intensity [focus] (0 to 1), lighting and glowing the entire
 * line together in an expanded layer so the blur is not clipped at the edges.
 */
internal fun DrawScope.drawLineBloom(
    layout: TextLayoutResult,
    paints: BloomPaints,
    cache: LineBloomCache,
    focus: Float,
    restAlpha: Float,
    palette: LyricsPalette,
) {
    val outerBlurPx = OuterGlowBlur.toPx()
    val outerAlpha =
        (if (palette.dark) DARK_OUTER_LINE_GLOW_ALPHA else LIGHT_OUTER_LINE_GLOW_ALPHA) * focus
    val innerAlpha =
        (if (palette.dark) DARK_INNER_LINE_GLOW_ALPHA else LIGHT_INNER_LINE_GLOW_ALPHA) * focus

    if (outerAlpha > MIN_GLOW_ALPHA || innerAlpha > MIN_GLOW_ALPHA) {
        val pad = outerBlurPx * BLOOM_BOUNDS_PAD_MULTIPLIER
        val bounds = cache.bounds.get(-pad, -pad, size.width + pad, size.height + pad)
        drawIntoCanvas { canvas ->
            canvas.saveLayer(bounds, paints.bloomLayer)
            try {
                cache.glow.draw(
                    scope = this,
                    layout = layout,
                    palette = palette,
                    outerAlpha = outerAlpha,
                    innerAlpha = innerAlpha,
                    outerBlurPx = outerBlurPx,
                    innerBlurPx = InnerGlowBlur.toPx(),
                )
            } finally {
                canvas.restore()
            }
        }
    }

    val text = palette.text
    val color = lerp(text, palette.lit, focus).copy(alpha = text.alpha * lerp(restAlpha, 1f, focus))
    drawText(layout, color = color, shadow = Shadow.None)
}

private const val DARK_OUTER_LINE_GLOW_ALPHA = 0.56f
private const val LIGHT_OUTER_LINE_GLOW_ALPHA = 0.24f
private const val DARK_INNER_LINE_GLOW_ALPHA = 0.42f
private const val LIGHT_INNER_LINE_GLOW_ALPHA = 0.18f
