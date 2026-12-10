/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Three-bar equalizer indicator that animates while a track is playing and rests when paused,
 * showing active playback at a glance.
 *
 * @param playing Whether playback is active; when `false`, the bars settle to rest.
 * @param modifier Modifier applied to the indicator.
 * @param color Bar color, defaulting to [LocalContentColor].
 */
@Composable
fun PlayingBars(
    playing: Boolean,
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current,
) {
    val bars = remember { List(BarPeriods.size) { Animatable(RestingHeight) } }
    // Use an effects spec so settling bars never overshoot below RestingHeight.
    val settleSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    LaunchedEffect(playing) {
        for (index in bars.indices) {
            val bar = bars[index]
            launch {
                if (playing) {
                    // Distinct periods with no common beat keep the bars out of sync.
                    val dance = tween<Float>(BarPeriods[index], easing = FastOutSlowInEasing)
                    while (true) {
                        bar.animateTo(1f, dance)
                        bar.animateTo(RestingHeight, dance)
                    }
                } else {
                    bar.animateTo(RestingHeight, settleSpec)
                }
            }
        }
    }

    Spacer(
        modifier.size(20.dp).drawWithCache {
            val barWidth = size.width / (BarPeriods.size * 2 - 1)
            val cornerRadius = CornerRadius(barWidth / 2)
            // Read animated heights during the draw phase so frames redraw without recomposing.
            onDrawBehind {
                for (index in bars.indices) {
                    val barHeight = size.height * bars[index].value
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(barWidth * index * 2, size.height - barHeight),
                        size = Size(barWidth, barHeight),
                        cornerRadius = cornerRadius,
                    )
                }
            }
        }
    )
}

private val BarPeriods = intArrayOf(430, 610, 520)
private const val RestingHeight = 0.25f

@Preview(name = "Playing & Paused States")
@Composable
private fun PlayingBarsPreview() {
    Row(modifier = Modifier.padding(16.dp)) {
        PlayingBars(playing = true, color = MaterialTheme.colorScheme.primary)
        PlayingBars(
            playing = false,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}
