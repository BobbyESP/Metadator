/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.wide

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.ImmersiveLyricsInfo

/**
 * Holds the header's target slot for the cover and track name so [SongColumn] can place them there.
 * Written by [WideTwoPaneLayout] right before measuring [SongColumn] and read in the same pass;
 * kept as a plain field because the column already relayouts every frame during fullscreen
 * transitions.
 */
internal class HeaderSlotHolder {
    var slot: HeaderSlot? = null
}

/**
 * The song column and the side panel, split or on their way to full screen, with the header over
 * both in [ImmersiveLyricsInfo.Top]. The progress is read while laying out, so the way into full
 * screen recomposes nothing.
 *
 * @param header the header above full-screen lyrics, when it shows
 */
@Composable
internal fun WideTwoPaneLayout(
    state: WidePlayerState,
    info: ImmersiveLyricsInfo,
    compact: Boolean,
    slots: HeaderSlotHolder,
    modifier: Modifier,
    songPane: @Composable () -> Unit,
    sidePane: @Composable () -> Unit,
    header: @Composable () -> Unit,
) {
    Layout(
        content = {
            songPane()
            sidePane()
            header()
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val totalWidth = constraints.maxWidth
        val totalHeight = constraints.maxHeight
        val p = state.fraction
        val panes = panePlacement(totalWidth, Spacing.extraLarge.roundToPx(), info, compact, p)

        val headerPlaceable =
            measurables
                .getOrNull(2)
                ?.measure(Constraints(maxWidth = totalWidth, maxHeight = totalHeight))
        val headerX = headerPlaceable?.let { (totalWidth - it.width) / 2 } ?: 0
        slots.slot =
            if (headerPlaceable != null && info == ImmersiveLyricsInfo.Top) {
                headerSlot(
                    headerX = headerX,
                    headerY = 0,
                    headerHeight = headerPlaceable.height,
                    paddingStart = HeaderPaddingHorizontal.roundToPx(),
                    paddingVertical = HeaderPaddingVertical.roundToPx(),
                    thumbSize = HeaderArtworkSize.roundToPx(),
                    nameGap = HeaderNameGap.roundToPx(),
                )
            } else {
                null
            }

        val songPlaceable = measurables[0].measure(Constraints.fixed(panes.songWidth, totalHeight))
        val sidePlaceable = measurables[1].measure(Constraints.fixed(panes.sideWidth, totalHeight))

        // Raise the song column above the lyrics while the cover travels to the top header, then
        // drop it back behind at rest so the hidden column does not intercept touches.
        val songOnTop = info == ImmersiveLyricsInfo.Top && p > 0f && p < 1f
        layout(totalWidth, totalHeight) {
            songPlaceable.placeRelative(panes.songX, 0, zIndex = if (songOnTop) 1f else 0f)
            sidePlaceable.placeRelative(panes.sideX, 0)
            headerPlaceable?.placeRelative(headerX, 0, zIndex = 2f)
        }
    }
}
