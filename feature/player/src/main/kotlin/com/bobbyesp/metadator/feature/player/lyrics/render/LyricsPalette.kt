/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.render

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.bobbyesp.metadator.core.designsystem.theme.LocalDarkTheme

/**
 * The colors lyrics are drawn in.
 *
 * @param text a line at rest
 * @param lit what has been sung. Near white on a dark backdrop, so the letters stay readable over
 *   the accent glow around them; the accent itself on a light one, where white would not show.
 * @param coreGlow the tight glow right behind the letters
 * @param outerGlow the wide glow around them
 */
@Immutable
internal class LyricsPalette(
    val text: Color,
    val lit: Color,
    val coreGlow: Color,
    val outerGlow: Color,
    val dark: Boolean,
)

@Composable
internal fun rememberLyricsPalette(): LyricsPalette {
    val colors = MaterialTheme.colorScheme
    val dark = LocalDarkTheme.current
    return remember(colors.onSurface, colors.primary, dark) {
        LyricsPalette(
            text = colors.onSurface,
            lit = if (dark) lerp(Color.White, colors.primary, 0.10f) else colors.primary,
            coreGlow = if (dark) Color.White else colors.primary,
            outerGlow = colors.primary,
            dark = dark,
        )
    }
}
