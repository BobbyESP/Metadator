/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import com.bobbyesp.metadator.core.designsystem.blur.blurredEdges

/**
 * Lets what scrolls fade out at the top and bottom instead of being cut off, going out of focus as
 * it goes.
 */
@Composable
internal fun Modifier.fadingEdges(): Modifier =
    blurredEdges(EDGE_FADE)
        .graphicsLayer {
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

/** How much of the pane, at its top and bottom, fades out. */
private const val EDGE_FADE = 0.14f
