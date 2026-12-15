/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics

import androidx.compose.runtime.Stable
import androidx.compose.ui.text.TextMeasurer
import com.bobbyesp.metadator.feature.player.lyrics.following.PlaybackClock
import com.bobbyesp.metadator.feature.player.lyrics.motion.LyricWaveCoordinator
import com.bobbyesp.metadator.feature.player.lyrics.render.LyricsPalette

/**
 * Shared draw-phase inputs read by every lyrics row. Both the full pane and the preview construct
 * one, though the preview omits the wave coordinator and edge fading.
 *
 * @param textScale how much larger or smaller than measured the lines are drawn, which lets the
 *   wide player change their size with its layout without measuring them again
 * @param edgeFactor how close row `index` is to the top or bottom of the pane, from 0 to 1
 */
@Stable
internal class LyricsFrame(
    val clock: PlaybackClock,
    val palette: LyricsPalette,
    val style: LyricsStyle,
    val measurer: TextMeasurer,
    val wave: LyricWaveCoordinator? = null,
    val textScale: () -> Float = { 1f },
    val edgeFactor: (index: Int) -> Float = { 0f },
) {
    fun waveOffset(index: Int): Float = wave?.offsetFor(index) ?: 0f
}
