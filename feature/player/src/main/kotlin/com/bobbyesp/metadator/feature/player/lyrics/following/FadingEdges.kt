/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.following

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer

/** Lets what scrolls fade out at the top and bottom instead of being cut off. */
internal fun Modifier.fadingEdges(): Modifier = graphicsLayer {
    compositingStrategy = CompositingStrategy.Offscreen
}
    .drawWithCache {
        val fade =
            Brush.verticalGradient(
                0f to Color.Transparent,
                EDGE_FADE to Color.Black,
                1f - EDGE_FADE to Color.Black,
                1f to Color.Transparent,
            )
        onDrawWithContent {
            drawContent()
            drawRect(fade, blendMode = BlendMode.DstIn)
        }
    }

/**
 * Returns how far row [index]'s center lies inside the top or bottom faded band (0 to 1). Looks up
 * the item directly by offset from the first visible item instead of scanning, since it runs during
 * the draw phase for every line.
 */
internal fun LazyListState.edgeFactorOf(index: Int): Float {
    val info = layoutInfo
    val visible = info.visibleItemsInfo
    val firstIndex = visible.firstOrNull()?.index ?: return 0f
    val item = visible.getOrNull(index - firstIndex) ?: return 0f
    if (item.index != index) return 0f
    val span = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
    if (span <= 1f) return 0f
    val center = (item.offset + item.size * 0.5f) - info.viewportStartOffset
    val distFromEdge = minOf(center, span - center)
    return (1f - distFromEdge / (span * EDGE_FADE)).coerceIn(0f, 1f)
}

/** How much of the pane, at its top and bottom, fades out. */
private const val EDGE_FADE = 0.14f
