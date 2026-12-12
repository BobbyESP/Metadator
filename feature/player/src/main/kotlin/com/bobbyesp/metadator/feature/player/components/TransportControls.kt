/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.player.R
import com.bobbyesp.metadator.player.api.PlaybackState
import com.bobbyesp.metadator.player.api.PlayerController
import com.bobbyesp.metadator.player.api.RepeatMode

/**
 * Previous, play and next as one button group, so that pressing one squeezes its neighbors.
 *
 * @param playButtonModifier what ties the play button to the other player's, applied once it has
 *   its size
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TransportControls(
    playback: PlaybackState,
    player: PlayerController,
    playButtonModifier: Modifier,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < MinTransportGroupWidth) return@BoxWithConstraints
        ButtonGroup(
            overflowIndicator = {},
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            customItem(
                buttonGroupContent = {
                    val interactions = remember { MutableInteractionSource() }
                    FilledTonalIconButton(
                        onClick = player::skipToPrevious,
                        shapes = IconButtonDefaults.shapes(),
                        interactionSource = interactions,
                        modifier =
                            Modifier.weight(1f).height(TransportHeight).animateWidth(interactions),
                    ) {
                        Icon(
                            Icons.Rounded.SkipPrevious,
                            stringResource(R.string.previous),
                            Modifier.size(TransportIconSize),
                        )
                    }
                },
                menuContent = {},
            )
            customItem(
                buttonGroupContent = {
                    val interactions = remember { MutableInteractionSource() }
                    PlayPauseButton(
                        isPlaying = playback.isPlaying,
                        onToggle = player::togglePlayPause,
                        interactionSource = interactions,
                        modifier =
                            Modifier.weight(1.5f)
                                .height(TransportHeight)
                                .animateWidth(interactions)
                                .then(playButtonModifier),
                    )
                },
                menuContent = {},
            )
            customItem(
                buttonGroupContent = {
                    val interactions = remember { MutableInteractionSource() }
                    FilledTonalIconButton(
                        onClick = player::skipToNext,
                        enabled = playback.hasNext,
                        shapes = IconButtonDefaults.shapes(),
                        interactionSource = interactions,
                        modifier =
                            Modifier.weight(1f).height(TransportHeight).animateWidth(interactions),
                    ) {
                        Icon(
                            Icons.Rounded.SkipNext,
                            stringResource(R.string.next),
                            Modifier.size(TransportIconSize),
                        )
                    }
                },
                menuContent = {},
            )
        }
    }
}

/** What changes how the queue plays, and the way out to the editor. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SecondaryControls(
    playback: PlaybackState,
    player: PlayerController,
    onEdit: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShuffleButton(playback, player)
        FilledTonalButton(onClick = onEdit, shapes = ButtonDefaults.shapes()) {
            Icon(Icons.Rounded.Edit, null, Modifier.size(ButtonDefaults.IconSize))
            Text(
                stringResource(CoreUiR.string.edit_tags),
                Modifier.padding(start = ButtonDefaults.IconSpacing),
            )
        }
        RepeatButton(playback, player)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ShuffleButton(playback: PlaybackState, player: PlayerController) {
    FilledTonalIconToggleButton(
        checked = playback.shuffle,
        onCheckedChange = player::setShuffle,
        shapes = IconButtonDefaults.toggleableShapes(),
    ) {
        Icon(Icons.Rounded.Shuffle, stringResource(CoreUiR.string.shuffle))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RepeatButton(playback: PlaybackState, player: PlayerController) {
    FilledTonalIconToggleButton(
        checked = playback.repeatMode != RepeatMode.Off,
        onCheckedChange = { player.setRepeatMode(playback.repeatMode.next()) },
        shapes = IconButtonDefaults.toggleableShapes(),
    ) {
        Icon(
            if (playback.repeatMode == RepeatMode.One) Icons.Rounded.RepeatOne
            else Icons.Rounded.Repeat,
            stringResource(
                when (playback.repeatMode) {
                    RepeatMode.Off -> R.string.repeat_off
                    RepeatMode.All -> R.string.repeat_all
                    RepeatMode.One -> R.string.repeat_one
                }
            ),
        )
    }
}

private val TransportHeight = 80.dp
private val TransportIconSize = 32.dp
private val MinTransportGroupWidth = 48.dp
