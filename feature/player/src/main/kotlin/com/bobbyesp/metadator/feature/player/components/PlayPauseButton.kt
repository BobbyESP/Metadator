/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.ui.R as CoreUiR

/**
 * Play and pause, in both players. It is a toggle so that its shape can show the state, round while
 * paused and squared off while playing. It stays in the primary color either way, since it is the
 * main thing to press in both states.
 *
 * Give it a size. Its container fills it and its icon is half as tall, so the bar's button and the
 * full player's are the same button when laid out in the same bounds, and one can take over from
 * the other anywhere on the way. Left to size itself it would be Material's 40 dp container inside
 * a 48 dp touch target, and jump to fill the target as soon as a transition laid it out.
 */
@Composable
internal fun PlayPauseButton(
    isPlaying: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource? = null,
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    FilledIconToggleButton(
        checked = isPlaying,
        onCheckedChange = { onToggle() },
        shapes = IconButtonDefaults.toggleableShapes(),
        modifier = modifier,
        colors =
            IconButtonDefaults.filledIconToggleButtonColors(
                containerColor = colors.primary,
                contentColor = colors.onPrimary,
                checkedContainerColor = colors.primary,
                checkedContentColor = colors.onPrimary,
            ),
        interactionSource = interactionSource,
    ) {
        AnimatedContent(
            targetState = isPlaying,
            transitionSpec = {
                (scaleIn(motion.fastSpatialSpec(), initialScale = 0.6f) +
                    fadeIn(motion.fastEffectsSpec())) togetherWith
                    (scaleOut(motion.fastEffectsSpec(), targetScale = 0.6f) +
                        fadeOut(motion.fastEffectsSpec()))
            },
            label = "PlayPause",
        ) { playing ->
            Icon(
                if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription =
                    stringResource(if (playing) CoreUiR.string.pause else CoreUiR.string.play),
                modifier =
                    Modifier.fillMaxHeight(ICON_FRACTION)
                        .aspectRatio(1f, matchHeightConstraintsFirst = true),
            )
        }
    }
}

internal object PlayPauseButtonDefaults {
    /** The button among other controls, filling its touch target. */
    val CompactSize: Dp = 48.dp
}

/** Matches Material's default proportion of a 24 dp icon inside a 48 dp touch target. */
private const val ICON_FRACTION = 0.5f
