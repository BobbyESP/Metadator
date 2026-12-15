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
 * one, though the preview omits the wave coordinator.
 *
 * @param textScale how much larger or smaller than measured the lines are drawn, which lets the
 *   wide player change their size with its layout without measuring them again
 */
@Stable
internal class LyricsFrame(
    val clock: PlaybackClock,
    val palette: LyricsPalette,
    val style: LyricsStyle,
    val measurer: TextMeasurer,
    val wave: LyricWaveCoordinator? = null,
    val textScale: () -> Float = { 1f },
) {
    fun waveOffset(index: Int): Float = wave?.offsetFor(index) ?: 0f
}
