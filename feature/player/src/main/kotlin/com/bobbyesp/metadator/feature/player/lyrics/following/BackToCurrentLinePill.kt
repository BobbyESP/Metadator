/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.following

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VerticalAlignCenter
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.frosted
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.feature.player.R

/**
 * Takes the lyrics back to the line being sung after the user has scrolled away. Frosted over the
 * lyrics when there is a [blurSource] to frost with, a tonal button otherwise.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BackToCurrentLinePill(blurSource: BlurSource?, onClick: () -> Unit) {
    val label = stringResource(R.string.back_to_current_line)
    if (blurSource == null) {
        FilledTonalButton(onClick = onClick, shapes = ButtonDefaults.shapes()) {
            Icon(
                Icons.Rounded.VerticalAlignCenter,
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
            Text(label, modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
        }
        return
    }
    val content = MaterialTheme.colorScheme.onSurface
    Row(
        modifier =
            Modifier.frosted(
                    source = blurSource,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = CircleShape,
                    containerOpacity = FROST_OPACITY,
                )
                .clip(CircleShape)
                .clickable(onClick = onClick)
                .padding(horizontal = Spacing.large, vertical = Spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ButtonDefaults.IconSpacing),
    ) {
        Icon(
            Icons.Rounded.VerticalAlignCenter,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(ButtonDefaults.IconSize),
        )
        Text(label, style = MaterialTheme.typography.labelLargeEmphasized, color = content)
    }
}

private const val FROST_OPACITY = 0.64f
