/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.wide

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.dissolved
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.ImmersiveLyricsInfo
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.player.components.Cover
import com.bobbyesp.metadator.feature.player.components.FullPresence
import com.bobbyesp.metadator.feature.player.components.MorphingCornerShape
import com.bobbyesp.metadator.feature.player.components.SecondaryControls
import com.bobbyesp.metadator.feature.player.components.SeekBar
import com.bobbyesp.metadator.feature.player.components.SmallCoverCorner
import com.bobbyesp.metadator.feature.player.components.TrackName
import com.bobbyesp.metadator.feature.player.components.TrackNameDefaults
import com.bobbyesp.metadator.feature.player.components.TransportControls
import com.bobbyesp.metadator.feature.player.components.coverGlow
import com.bobbyesp.metadator.player.api.PlaybackState
import com.bobbyesp.metadator.player.api.PlayerController

/**
 * The song: its cover and its name, and under them its controls where they fit. On the way into
 * full screen the cover and the name stay, and go where [info] says ([songColumnPlacement]); the
 * rest goes. In [ImmersiveLyricsInfo.Hidden] all of it goes, which the caller does.
 *
 * @param withControls whether the controls fit under the cover
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SongColumn(
    track: Track,
    playback: PlaybackState,
    positionMs: () -> Long,
    player: PlayerController,
    state: WidePlayerState,
    info: ImmersiveLyricsInfo,
    slots: HeaderSlotHolder,
    withControls: Boolean,
    onClose: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier,
    topBarModifier: Modifier,
    artworkShape: Shape,
    artworkModifier: Modifier,
    playButtonModifier: Modifier,
) {
    val keepsSong = info != ImmersiveLyricsInfo.Hidden
    val chromePresence = if (keepsSong) state.chromePresence else FullPresence
    val top = info == ImmersiveLyricsInfo.Top
    val namePresence = if (top) state.songNamePresence else FullPresence
    val coverShape =
        remember(artworkShape, state, top) {
            if (top) MorphingCornerShape(artworkShape, SmallCoverCorner, state.immersivePresence)
            else artworkShape
        }
    val nameScale =
        TrackNameDefaults.barTitleStyle.fontSize.value / TrackNameDefaults.titleStyle.fontSize.value
    val interactive = !state.isImmersive

    Layout(
        modifier = modifier,
        content = {
            Row(
                Modifier.fillMaxWidth()
                    .then(topBarModifier)
                    .padding(vertical = Spacing.small)
                    .dissolved(chromePresence)
            ) {
                IconButton(
                    onClick = { if (interactive) onClose() },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.KeyboardArrowDown, stringResource(CoreUiR.string.close))
                }
            }
            Cover(
                track = track,
                shape = coverShape,
                sharedModifier = artworkModifier,
                modifier = Modifier.fillMaxSize().coverGlow(coverShape, playback.isPlaying),
            )
            TrackName(
                track = track,
                modifier = Modifier.dissolved(namePresence),
            )
            if (withControls) {
                Column(
                    modifier = Modifier.dissolved(chromePresence),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.large),
                ) {
                    SeekBar(
                        playback = playback,
                        positionMs = positionMs,
                        onSeek = player::seekTo,
                        interactive = interactive,
                    )
                    TransportControls(playback, player, playButtonModifier)
                    SecondaryControls(playback, player, onEdit)
                }
            }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val p = state.fraction

        val topPlaceable = measurables[0].measure(Constraints(maxWidth = width, maxHeight = height))
        val innerWidth =
            songColumnInnerWidth(
                width = width,
                maxWidth = SongColumnMaxWidth.roundToPx(),
                sideMaxWidth = SideColumnMaxWidth.roundToPx(),
                info = info,
                p = p,
            )
        val inner = Constraints(maxWidth = innerWidth, maxHeight = height)
        val textPlaceable = measurables[2].measure(inner)
        val controlsPlaceable = measurables.getOrNull(3)?.measure(inner)

        val placement =
            songColumnPlacement(
                m =
                    SongColumnMetrics(
                        width = width,
                        height = height,
                        topBarHeight = topPlaceable.height,
                        textWidth = textPlaceable.width,
                        textHeight = textPlaceable.height,
                        controlsWidth = controlsPlaceable?.width ?: 0,
                        controlsHeight = controlsPlaceable?.height ?: 0,
                        gap = Spacing.large.roundToPx(),
                        bottomPad = Spacing.extraLarge.roundToPx(),
                        verticalBreath = Spacing.extraLarge.roundToPx(),
                        maxWidth = SongColumnMaxWidth.roundToPx(),
                        sideMaxWidth = SideColumnMaxWidth.roundToPx(),
                        topBarSlide = Spacing.large.roundToPx(),
                        controlsSlide = Spacing.huge.roundToPx(),
                    ),
                info = info,
                p = p,
                slot = slots.slot,
                nameScale = nameScale,
            )
        val coverPlaceable =
            measurables[1].measure(Constraints.fixed(placement.coverSide, placement.coverSide))
        val nameOrigin = TransformOrigin(if (layoutDirection == LayoutDirection.Rtl) 1f else 0f, 0f)

        layout(width, height) {
            topPlaceable.placeRelative(0, placement.topBarY)
            coverPlaceable.placeRelative(placement.coverX, placement.coverY)
            if (placement.textScale == 1f) {
                textPlaceable.placeRelative(placement.textX, placement.textY)
            } else {
                textPlaceable.placeRelativeWithLayer(placement.textX, placement.textY) {
                    scaleX = placement.textScale
                    scaleY = placement.textScale
                    transformOrigin = nameOrigin
                }
            }
            controlsPlaceable?.placeRelative(placement.controlsX, placement.controlsY)
        }
    }
}

private val SongColumnMaxWidth = 440.dp
private val SideColumnMaxWidth = 360.dp
