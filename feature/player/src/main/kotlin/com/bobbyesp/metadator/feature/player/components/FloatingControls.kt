/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.frosted
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.feature.player.R
import com.bobbyesp.metadator.player.api.PlaybackState
import com.bobbyesp.metadator.player.api.PlayerController

/**
 * The controls as one bar floating over the lyrics, frosted so that what is beneath shows through
 * it, blurred. Used where there is no room for them under the cover.
 *
 * @param frost whether to frost it now; otherwise it is its container color, solid
 * @param showSecondary whether shuffle and repeat fit
 * @param interactive false while hidden, so that taps reach nothing that is fading
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FloatingControls(
    playback: PlaybackState,
    positionMs: () -> Long,
    player: PlayerController,
    source: BlurSource,
    frost: Boolean,
    playButtonModifier: Modifier,
    modifier: Modifier = Modifier,
    showSecondary: Boolean = true,
    interactive: Boolean = true,
) {
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    val shape = MaterialTheme.shapes.extraLarge
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .then(
                    if (frost)
                        Modifier.frosted(
                            source,
                            containerColor = container,
                            shape = shape,
                            containerOpacity = FROST_OPACITY,
                        )
                    else Modifier.clip(shape).background(container)
                )
                .padding(horizontal = Spacing.small, vertical = Spacing.extraSmall),
        horizontalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = { if (interactive) player.skipToPrevious() },
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.previous))
        }
        PlayPauseButton(
            isPlaying = playback.isPlaying,
            onToggle = { if (interactive) player.togglePlayPause() },
            // Apply the shared-element modifier first so it controls the button's size while
            // transitioning.
            modifier = playButtonModifier.size(PlayPauseButtonDefaults.CompactSize),
        )
        IconButton(
            onClick = { if (interactive) player.skipToNext() },
            enabled = playback.hasNext,
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(Icons.Rounded.SkipNext, stringResource(R.string.next))
        }
        SeekBar(
            playback = playback,
            positionMs = positionMs,
            onSeek = player::seekTo,
            modifier = Modifier.weight(1f).padding(horizontal = Spacing.small),
            showTimes = false,
            interactive = interactive,
        )
        if (showSecondary) {
            ShuffleButton(playback, player)
            RepeatButton(playback, player)
        }
    }
}

/** The room the floating controls take at the bottom of what scrolls beneath them. */
internal val FloatingControlsClearance = 80.dp

/**
 * How much of the container covers what it floats over. Less than a bar's default, or the frost is
 * too faint to tell from a solid bar over a backdrop this smooth.
 */
private const val FROST_OPACITY = 0.6f
