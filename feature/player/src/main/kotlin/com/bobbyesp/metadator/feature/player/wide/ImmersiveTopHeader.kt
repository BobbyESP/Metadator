/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.wide

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.dissolved
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.feature.player.components.CompactTrackName
import com.bobbyesp.metadator.feature.player.components.ExitFullscreenButton
import com.bobbyesp.metadator.feature.player.components.slidingPresence

/**
 * Header shown above centered full-screen lyrics in
 * [com.bobbyesp.metadator.core.model.ImmersiveLyricsInfo.Top]. Leaves a spacer for the cover from
 * [SongColumn] to travel into, then fades in the track name once the cover lands. Tapping exits
 * full screen.
 *
 * @param presence fullscreen transition progress, read during the draw phase
 * @param namePresence track-name visibility, read during the draw phase
 */
@Composable
internal fun ImmersiveTopHeader(
    track: Track,
    presence: () -> Float,
    namePresence: () -> Float,
    onExitFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .widthIn(max = ImmersiveReadingMaxWidth)
                .fillMaxWidth()
                .padding(horizontal = HeaderPaddingHorizontal, vertical = HeaderPaddingVertical)
                .clip(MaterialTheme.shapes.large)
                .clickable(interactionSource = null, indication = null, onClick = onExitFullscreen),
        horizontalArrangement = Arrangement.spacedBy(HeaderNameGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.size(HeaderArtworkSize))
        CompactTrackName(
            track,
            scrolling = true,
            modifier = Modifier.weight(1f).dissolved(namePresence),
        )
        ExitFullscreenButton(
            onExitFullscreen,
            Modifier.slidingPresence(
                presence,
                -with(LocalDensity.current) { Spacing.large.toPx() },
            ),
        )
    }
}

/** A comfortable width to read centered full-screen lyrics at, on a tablet or a desktop. */
internal val ImmersiveReadingMaxWidth = 780.dp

internal val HeaderPaddingHorizontal = Spacing.large
internal val HeaderPaddingVertical = Spacing.small
internal val HeaderArtworkSize = 44.dp
internal val HeaderNameGap = Spacing.medium

/** The room kept above centered lyrics for the header. */
internal val TopHeaderClearance = 64.dp
