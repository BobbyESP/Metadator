/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import com.bobbyesp.metadator.core.designsystem.blur.dissolved
import com.bobbyesp.metadator.feature.player.R

/**
 * Comes and goes through focus by [presence], from 0 to 1, and slides [awayOffsetPx] towards the
 * edge it hides behind as it goes, so the controls leave the way they would be put away.
 *
 * @param presence read while drawing
 * @param awayOffsetPx where it is when gone, negative above its place
 */
@Composable
internal fun Modifier.slidingPresence(presence: () -> Float, awayOffsetPx: Float): Modifier =
    dissolved(presence).graphicsLayer {
        translationY = awayOffsetPx * (1f - presence().coerceIn(0f, 1f))
    }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ExitFullscreenButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes(), modifier = modifier) {
        Icon(
            Icons.Rounded.FullscreenExit,
            contentDescription = stringResource(R.string.exit_fullscreen),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
