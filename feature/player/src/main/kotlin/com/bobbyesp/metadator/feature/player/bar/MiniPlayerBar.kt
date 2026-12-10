/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.bar

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.dissolved
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.feature.player.R
import com.bobbyesp.metadator.feature.player.components.CompactTrackName
import com.bobbyesp.metadator.feature.player.components.PlayPauseButton
import com.bobbyesp.metadator.feature.player.components.PlayPauseButtonDefaults
import com.bobbyesp.metadator.feature.player.components.TrackArtwork
import com.bobbyesp.metadator.player.api.PlaybackState
import com.bobbyesp.metadator.player.api.PlayerController

/**
 * The player as a bar showing what is playing, with play and next. The sheet owns how it appears,
 * opens and is dragged, and the modifiers are how it ties the pieces the bar shares with the full
 * player.
 *
 * @param progress the position in the song, read while drawing
 * @param shadowElevation none where the sheet lifts the bar with a blur halo
 * @param modifier for the bar's surface
 * @param contentModifier for what is on the surface, as a whole
 * @param ownContentPresence how much of what only the bar has (all but the cover and the play
 *   button) is there, from 0 to 1, read while drawing so that the transition recomposes nothing
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MiniPlayerBar(
    track: Track,
    playback: PlaybackState,
    progress: () -> Float,
    player: PlayerController,
    onOpen: () -> Unit,
    shape: Shape,
    artworkShape: Shape,
    shadowElevation: Dp,
    modifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier,
    artworkModifier: Modifier = Modifier,
    playButtonModifier: Modifier = Modifier,
    ownContentPresence: () -> Float = { 1f },
) {
    val openLabel = stringResource(R.string.open_player)
    Surface(
        onClick = onOpen,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = shadowElevation,
        modifier =
            Modifier.fillMaxWidth().then(modifier).semantics {
                onClick(label = openLabel) {
                    onOpen()
                    true
                }
            },
    ) {
        Column(contentModifier) {
            Row(
                modifier =
                    Modifier.padding(
                        start = Spacing.medium,
                        top = Spacing.medium,
                        end = Spacing.medium,
                        bottom = Spacing.small,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrackArtwork(track, artworkShape, Modifier.size(48.dp).then(artworkModifier))
                CompactTrackName(
                    track,
                    modifier =
                        Modifier.weight(1f)
                            .padding(horizontal = Spacing.large)
                            .dissolved(ownContentPresence),
                )
                PlayPauseButton(
                    isPlaying = playback.isPlaying,
                    onToggle = player::togglePlayPause,
                    // Apply the shared-element modifier first so it controls the button's size
                    // while expanding.
                    modifier = playButtonModifier.size(PlayPauseButtonDefaults.CompactSize),
                )
                IconButton(
                    onClick = player::skipToNext,
                    enabled = playback.hasNext,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.dissolved(ownContentPresence),
                ) {
                    Icon(Icons.Rounded.SkipNext, stringResource(R.string.next))
                }
            }
            val isPlaying = playback.isPlaying
            LinearWavyProgressIndicator(
                progress = progress,
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(horizontal = Spacing.medium)
                        .padding(bottom = Spacing.medium)
                        .dissolved(ownContentPresence),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                stopSize = 0.dp,
                amplitude = { if (isPlaying) 1f else 0f },
            )
        }
    }
}
