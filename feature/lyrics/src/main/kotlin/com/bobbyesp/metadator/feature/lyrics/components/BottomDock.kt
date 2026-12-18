/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import com.bobbyesp.metadator.core.designsystem.blur.BlurDefaults
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.blurHalo
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.ui.snackbar.bottomControl

/**
 * Docks floating controls at the bottom above the navigation bar and reports their full height,
 * margins included, so scrolling content behind keeps its last item clear.
 */
@Composable
internal fun BottomDock(
    onHeightChange: (Dp) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = dockModifier(onHeightChange, modifier),
        verticalArrangement = Arrangement.spacedBy(Spacing.small),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

/**
 * Two-bar [BottomDock] that draws both blur halos behind both opaque bars so the lower toolbar halo
 * never bleeds across the player surface above it.
 */
@Composable
internal fun BottomDock(
    onHeightChange: (Dp) -> Unit,
    blurSource: BlurSource?,
    topShape: Shape,
    bottomShape: Shape,
    top: @Composable () -> Unit,
    bottom: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val gapPx = with(density) { Spacing.small.roundToPx() }
    val showHalos = blurSource != null && BlurDefaults.isHaloAvailable
    Layout(
        content = {
            if (showHalos) {
                Box(Modifier.blurHalo(blurSource, topShape))
                Box(Modifier.blurHalo(blurSource, bottomShape))
            }
            Box { top() }
            Box { bottom() }
        },
        modifier = dockModifier(onHeightChange, modifier),
    ) { measurables, constraints ->
        val topMeasurable = measurables[if (showHalos) 2 else 0]
        val bottomMeasurable = measurables[if (showHalos) 3 else 1]
        val itemConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val topPlaceable = topMeasurable.measure(itemConstraints)
        val bottomPlaceable = bottomMeasurable.measure(itemConstraints)
        val topHalo =
            if (showHalos) {
                measurables[0].measure(Constraints.fixed(topPlaceable.width, topPlaceable.height))
            } else null
        val bottomHalo =
            if (showHalos) {
                measurables[1].measure(
                    Constraints.fixed(bottomPlaceable.width, bottomPlaceable.height)
                )
            } else null
        val width =
            maxOf(topPlaceable.width, bottomPlaceable.width)
                .coerceIn(constraints.minWidth, constraints.maxWidth)
        val height =
            (topPlaceable.height + gapPx + bottomPlaceable.height).coerceIn(
                constraints.minHeight,
                constraints.maxHeight,
            )
        val topX = (width - topPlaceable.width) / 2
        val bottomX = (width - bottomPlaceable.width) / 2
        val bottomY = topPlaceable.height + gapPx
        layout(width, height) {
            topHalo?.place(topX, 0)
            bottomHalo?.place(bottomX, bottomY)
            topPlaceable.place(topX, 0)
            bottomPlaceable.place(bottomX, bottomY)
        }
    }
}

@Composable
private fun dockModifier(onHeightChange: (Dp) -> Unit, modifier: Modifier): Modifier {
    val density = LocalDensity.current
    return modifier
        .readableWidth()
        .onSizeChanged { onHeightChange(with(density) { it.height.toDp() }) }
        .navigationBarsPadding()
        .padding(
            start = Spacing.screen,
            end = Spacing.screen,
            top = Spacing.small,
            bottom = Spacing.large,
        )
        .bottomControl()
}
