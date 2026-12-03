/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.component

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.BlurDefaults

/**
 * A floating toolbar for the actions a screen offers on its content, shown over its list:
 * Material's vibrant floating toolbar, with the screen's primary action as a button beside it.
 *
 * Instead of a shadow, the toolbar is lifted off the list by a blur halo, which the caller must
 * draw (`Modifier.blurHalo` with [FloatingActionToolbarDefaults.HaloShape]). Only the caller knows
 * what lies beneath the toolbar and whether it is inside an animation the halo must stay out of. On
 * devices that cannot draw the halo, the toolbar keeps Material's default shadows.
 *
 * @param primaryAction content of the primary action button, typically an icon.
 */
@Composable
fun FloatingActionToolbar(
    onPrimaryAction: () -> Unit,
    primaryAction: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit,
) {
    val flat = BlurDefaults.isHaloAvailable
    val colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors()
    HorizontalFloatingToolbar(
        expanded = true,
        modifier = modifier,
        colors = colors,
        expandedShadowElevation =
            if (flat) 0.dp else FloatingToolbarDefaults.ContainerExpandedElevationWithFab,
        floatingActionButton = {
            if (flat) {
                FloatingActionButton(
                    onClick = onPrimaryAction,
                    modifier = Modifier.fillMaxSize(),
                    containerColor = colors.fabContainerColor,
                    contentColor = colors.fabContentColor,
                    elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
                    content = primaryAction,
                )
            } else {
                FloatingToolbarDefaults.VibrantFloatingActionButton(
                    onClick = onPrimaryAction,
                    content = primaryAction,
                )
            }
        },
        content = actions,
    )
}

object FloatingActionToolbarDefaults {
    /** The outline of the toolbar and its button together, for the halo around the pair. */
    val HaloShape: Shape = CircleShape
}
