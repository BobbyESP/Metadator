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
 * The song above centered full-screen lyrics, in
 * [com.bobbyesp.metadator.core.model.ImmersiveLyricsInfo.Top]. It has no cover of its own: the song
 * column's travels into the room kept for it here, and the name arrives once it has landed. Tapping
 * it leaves full screen.
 *
 * @param presence how far into full screen the player is, read while drawing
 * @param namePresence how much of the name is there, read while drawing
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
