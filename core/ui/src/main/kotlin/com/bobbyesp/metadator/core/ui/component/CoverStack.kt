/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Displays up to [MaxCovers] selection covers as a fanned stack with the first cover on top, so
 * large selections draw in constant time.
 *
 * @param covers Distinct display models for [ArtworkImage], ordered most representative first.
 */
@Composable
fun CoverStack(covers: List<Any?>, modifier: Modifier = Modifier, size: Dp = 200.dp) {
    val shown = covers.take(MaxCovers).ifEmpty { listOf(null) }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        // Draw back to front so index 0 sits on top.
        shown.indices.reversed().forEach { depth ->
            val fan = FanAngles[shown.size - 1][depth]
            ArtworkImage(
                model = shown[depth],
                contentDescription = null,
                shape = MaterialTheme.shapes.extraLarge,
                modifier =
                    Modifier.fillMaxSize()
                        .padding(if (shown.size == 1) 0.dp else size * Inset)
                        .graphicsLayer {
                            rotationZ = fan
                            translationX = fan * size.toPx() * Drift
                            val shrink = 1f - depth * Shrink
                            scaleX = shrink
                            scaleY = shrink
                        },
            )
        }
    }
}

private const val MaxCovers = 3
private const val Inset = 0.06f
private const val Drift = 0.006f
private const val Shrink = 0.05f

// Fan rotation angles indexed by stack size, ordered front to back.
private val FanAngles = listOf(listOf(0f), listOf(-4f, 6f), listOf(-3f, 7f, -9f))
