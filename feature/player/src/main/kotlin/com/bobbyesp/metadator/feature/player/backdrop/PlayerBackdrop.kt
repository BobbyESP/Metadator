/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.backdrop

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalInspectionMode
import com.bobbyesp.metadator.core.designsystem.theme.LocalDarkTheme
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.ui.component.artworkModel
import com.bobbyesp.metadator.core.ui.component.rememberArtworkWash
import com.bobbyesp.metadator.feature.player.components.artworkCacheKey

/**
 * Draws the full player's animated backdrop using colors sampled from the track cover under a
 * surface veil that keeps lyrics readable, blending smoothly between tracks.
 *
 * Uses a single shader pass on Android 13+ and large radial gradients on earlier versions and in
 * previews. Neither approach has hard edges, so the expanding sheet never clips a visible seam.
 *
 * @param isPlaying whether the colors drift; pausing eases them to a stop
 * @param immersive whether controls are hidden, thinning the veil so the backdrop stands out more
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

    val wash =
        if (track != null) {
            rememberArtworkWash(track.artworkModel(), track.artworkCacheKey)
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
    val target =
        remember(wash, fallbackPalette, dark) {
            (wash?.extractPalette() ?: fallbackPalette).tonedForBackdrop(dark)
        }

    val colorSpec = motion.slowEffectsSpec<Color>()
    val c0 = animateColorAsState(target.c0, colorSpec, label = "BackdropC0")
    val c1 = animateColorAsState(target.c1, colorSpec, label = "BackdropC1")
    val c2 = animateColorAsState(target.c2, colorSpec, label = "BackdropC2")
    val c3 = animateColorAsState(target.c3, colorSpec, label = "BackdropC3")
    val palette = remember(c0, c1, c2, c3) { AnimatedBackdropPalette(c0, c1, c2, c3) }
    val drift = rememberBackdropDrift(isPlaying = isPlaying && track != null)
    val immersiveFraction =
        animateFloatAsState(
            targetValue = if (immersive) 1f else 0f,
            animationSpec = motion.slowEffectsSpec(),
            label = "BackdropImmersive",
        )
    val veil =
        remember(colors.surface, dark, immersiveFraction) {
            BackdropVeil(surface = colors.surface, dark = dark, immersive = immersiveFraction)
        }

    if (!LocalInspectionMode.current && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        LiquidMeshBackdrop(palette, veil, drift, modifier)
    } else {
        RadialOrbsBackdrop(palette, veil, drift, modifier)
    }
}

/** Animated backdrop colors read during the draw phase. */
internal class AnimatedBackdropPalette(
    val c0: State<Color>,
    val c1: State<Color>,
    val c2: State<Color>,
    val c3: State<Color>,
)
