/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.stacked

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.lyrics.TrackLyrics
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.feature.player.R
import com.bobbyesp.metadator.feature.player.components.Cover
import com.bobbyesp.metadator.feature.player.components.CoverGlowTop
import com.bobbyesp.metadator.feature.player.components.SecondaryControls
import com.bobbyesp.metadator.feature.player.components.SeekBar
import com.bobbyesp.metadator.feature.player.components.TrackName
import com.bobbyesp.metadator.feature.player.components.TransportControls
import com.bobbyesp.metadator.feature.player.components.hasUpNext
import com.bobbyesp.metadator.feature.player.components.upNextItems
import com.bobbyesp.metadator.player.api.PlaybackState
import com.bobbyesp.metadator.player.api.PlayerController

/**
 * The song and its controls, with what plays next under them. It scrolls under the bar, which is
 * see-through over the backdrop.
 *
 * @param morph this view's side of the switch to the lyrics
 * @param bottomPadding the system bars' room, which the list scrolls into
 */
@Composable
internal fun StackedPlayerView(
    morph: LyricsMorph,
    track: Track,
    playback: PlaybackState,
    positionMs: () -> Long,
    player: PlayerController,
    lyrics: TrackLyrics?,
    onOpenLyrics: () -> Unit,
    onEdit: () -> Unit,
    bottomPadding: Dp,
    artworkShape: Shape,
    modifier: Modifier,
    artworkModifier: Modifier,
    artworkStepBack: Modifier,
    playButtonModifier: Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding =
            PaddingValues(
                start = Spacing.extraLarge,
                // Reserve top padding so the LazyColumn viewport does not clip the cover's glow.
                top = CoverGlowTop,
                end = Spacing.extraLarge,
                bottom = Spacing.huge + bottomPadding,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        item(key = "player", contentType = "player") {
            Column(
                modifier = Modifier.widthIn(max = ColumnMaxWidth).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.large),
            ) {
                // Propagate the animating shared-element bounds to the cover so it resizes
                // continuously instead of staying at its resting size inside a corner of the
                // bounds.
                Box(
                    Modifier.morphElement(morph, MorphPart.Artwork),
                    propagateMinConstraints = true,
                ) {
                    Cover(
                        track = track,
                        shape = artworkShape,
                        sharedModifier =
                            Modifier.sheetPiece(morph, artworkModifier, artworkStepBack),
                    )
                }
                // Group title and preview without extra spacing so the preview's top padding
                // collapses with it.
                Column {
                    TrackName(track = track)
                    LyricsPreviewSlot(
                        lyrics = lyrics,
                        clock = morph.clock,
                        onOpen = onOpenLyrics,
                        held = morph.travellingLine,
                        slotModifier = { slot, shown -> Modifier.morphLine(morph, slot, shown) },
                        modifier = Modifier.padding(top = Spacing.large),
                    )
                }
                SeekBar(playback, positionMs, onSeek = player::seekTo)
                TransportControls(
                    playback,
                    player,
                    Modifier.morphElement(morph, MorphPart.PlayButton)
                        .sheetPiece(morph, playButtonModifier),
                )
                SecondaryControls(playback, player, onEdit)
            }
        }
        if (playback.hasUpNext) {
            item(key = "up-next", contentType = "up-next") {
                Text(
                    stringResource(R.string.up_next),
                    style = MaterialTheme.typography.titleMedium,
                    modifier =
                        Modifier.widthIn(max = ColumnMaxWidth)
                            .fillMaxWidth()
                            .padding(top = Spacing.extraLarge, bottom = Spacing.small),
                )
            }
            upNextItems(playback, player, Modifier.widthIn(max = ColumnMaxWidth))
        }
    }
}

private val ColumnMaxWidth = 480.dp
