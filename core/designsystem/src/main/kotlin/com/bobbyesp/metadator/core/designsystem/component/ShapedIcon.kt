/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.PolygonShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.theme.ExpressiveShapes
import com.bobbyesp.metadator.core.designsystem.theme.rememberEntranceMorph

/**
 * Icon centered inside a Material cookie shape that morphs in from a circle when first shown, used
 * for empty states and notices. Stops animating once settled so long-lived empty panes do not keep
 * redrawing.
 *
 * @param icon Icon displayed in the center.
 * @param modifier Modifier applied to this layout.
 * @param size Width and height of the shape.
 * @param lobes Number of lobes around the cookie shape.
 * @param containerColor Background color of the shape.
 * @param contentColor Tint color of the icon.
 */
@Composable
fun ShapedIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 112.dp,
    lobes: Int = 9,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    val circle = remember { PolygonShape.circle() }
    val cookie = remember(lobes) { ExpressiveShapes.cookie(lobes) }
    val shape = rememberEntranceMorph(circle, cookie)

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Spacer(Modifier.matchParentSize().background(containerColor, shape))
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(0.43f),
            tint = contentColor,
        )
    }
}
