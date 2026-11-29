/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.ui.component.rememberArtworkWash

/**
 * What the full player is drawn on, in every layout: the cover's colors, under a veil of the
 * surface color, so the screen takes the colors of the song without the text on it losing contrast.
 * A new song's colors fade in over the last one's.
 *
 * The cover is averaged down to a few pixels and smoothed back up ([rememberArtworkWash]), then
 * stretched with a cubic filter, which turns them into a smooth gradient. No blur is involved, so
 * it looks the same at every blur level and below Android 12, and costs the drawing of one small
 * picture. Being smooth, it is also what lets the surface grow out of the bar without showing where
 * it is cut: there is no detail in it for an edge to cut through.
 */
@Composable
internal fun PlayerBackdrop(track: Track?, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    if (track?.artworkRef == null) {
        Box(
            modifier.background(
                Brush.verticalGradient(listOf(colors.primaryContainer, colors.surface))
            )
        )
        return
    }
    Box(modifier.background(colors.surface)) {
        Crossfade(
            targetState = track,
            animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
            modifier = Modifier.matchParentSize(),
            label = "Backdrop",
        ) { shown ->
            val wash = rememberArtworkWash(shown.artworkRef?.uri, shown.artworkCacheKey)
            if (wash != null) {
                Image(
                    bitmap = wash,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High,
                )
            }
        }
        Box(Modifier.matchParentSize().background(colors.surface.copy(alpha = BACKDROP_VEIL)))
    }
}

private const val BACKDROP_VEIL = 0.72f
