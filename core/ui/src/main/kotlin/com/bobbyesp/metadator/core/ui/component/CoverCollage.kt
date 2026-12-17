/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.ui.component

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * Up to four covers tiled inside one [shape]: one fills it, two split it in halves, three give one
 * half to the first, and four make a grid.
 */
@Composable
fun CoverCollage(
    covers: List<Any?>,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    context: Context = LocalContext.current,
) {
    val shown = covers.take(MaxTiles)
    Box(modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        when (shown.size) {
            0 -> Tile(null, Modifier.fillMaxSize(), context)
            1 -> Tile(shown[0], Modifier.fillMaxSize(), context)
            2 ->
                Row(Modifier.fillMaxSize(), Arrangement.spacedBy(Gap)) {
                    Tile(shown[0], Modifier.weight(1f).fillMaxHeight(), context)
                    Tile(shown[1], Modifier.weight(1f).fillMaxHeight(), context)
                }
            3 ->
                Row(Modifier.fillMaxSize(), Arrangement.spacedBy(Gap)) {
                    Tile(shown[0], Modifier.weight(1f).fillMaxHeight(), context)
                    Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(Gap)) {
                        Tile(shown[1], Modifier.weight(1f).fillMaxWidth(), context)
                        Tile(shown[2], Modifier.weight(1f).fillMaxWidth(), context)
                    }
                }
            else ->
                Column(Modifier.fillMaxSize(), Arrangement.spacedBy(Gap)) {
                    repeat(2) { row ->
                        Row(
                            Modifier.weight(1f).fillMaxWidth(),
                            Arrangement.spacedBy(Gap),
                        ) {
                            Tile(shown[row * 2], Modifier.weight(1f).fillMaxHeight(), context)
                            Tile(shown[row * 2 + 1], Modifier.weight(1f).fillMaxHeight(), context)
                        }
                    }
                }
        }
    }
}

@Composable
private fun Tile(model: Any?, modifier: Modifier, context: Context) {
    ArtworkImage(
        model = model,
        contentDescription = null,
        modifier = modifier,
        shape = RectangleShape,
        context = context,
    )
}

private const val MaxTiles = 4
private val Gap = 1.dp
