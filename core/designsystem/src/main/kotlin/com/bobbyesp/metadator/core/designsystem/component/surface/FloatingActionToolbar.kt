/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.component.surface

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
import com.bobbyesp.metadator.core.designsystem.component.MetadatorTooltip

/**
 * Material vibrant floating toolbar paired with a primary action button, floating over scrolling
 * content.
 *
 * On supported devices the toolbar is lifted by a blur halo instead of a shadow. Callers must apply
 * `Modifier.blurHalo` with [FloatingActionToolbarDefaults.HaloShape] because only the caller owns
 * the backdrop source and outer enter/exit animations. Falls back to Material's default shadows
 * where halos are unavailable.
 *
 * @param primaryAction Content of the primary action button, typically an icon.
 */
@Composable
fun FloatingActionToolbar(
    onPrimaryAction: () -> Unit,
    primaryAction: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    primaryTooltip: String? = null,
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
            val fab: @Composable () -> Unit = {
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
            }
            if (primaryTooltip != null) {
                MetadatorTooltip(label = primaryTooltip, content = fab)
            } else {
                fab()
            }
        },
        content = actions,
    )
}

object FloatingActionToolbarDefaults {
    /** The outline of the toolbar and its button together, for the halo around the pair. */
    val HaloShape: Shape = CircleShape
}
