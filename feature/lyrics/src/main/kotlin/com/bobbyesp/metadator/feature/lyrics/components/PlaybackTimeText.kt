/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.DpSize

/**
 * A playback time that follows the audio every frame. It reads [positionMs] only while drawing and
 * keeps the size of the widest time, so a running clock never recomposes or relayouts anything.
 */
@Composable
internal fun PlaybackTimeText(
    positionMs: () -> Long,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val resolved = remember(style, color) { style.merge(TabularNumbers).copy(color = color) }
    val reserve = remember(measurer, resolved) { measurer.measure(TimeReserve, resolved).size }
    val size = with(LocalDensity.current) { DpSize(reserve.width.toDp(), reserve.height.toDp()) }
    Spacer(
        modifier.size(size).drawBehind {
            drawText(measurer.measure(formatCentiseconds(positionMs()), resolved))
        }
    )
}
