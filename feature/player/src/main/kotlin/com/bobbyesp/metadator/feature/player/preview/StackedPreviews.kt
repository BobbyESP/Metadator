/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.preview

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import com.bobbyesp.metadator.feature.player.stacked.NowPlayingContent

@Preview(name = "Portrait Word-by-Word Dark", device = Devices.PHONE, showBackground = true)
@Composable
private fun PortraitLyricsPreview() {
    StackedPreviewShell(dark = true) {
        NowPlayingContent(
            sharedScope = this,
            playback = SamplePlayback,
            positionMs = { PREVIEW_POSITION_MS },
            player = PreviewPlayerController,
            settled = true,
            lyrics = SampleLyrics,
            showLyrics = true,
            onClose = {},
            onEdit = {},
        )
    }
}

@Preview(name = "Portrait Word-by-Word Light", device = Devices.PHONE, showBackground = true)
@Composable
private fun PortraitLyricsLightPreview() {
    StackedPreviewShell(dark = false) {
        NowPlayingContent(
            sharedScope = this,
            playback = SamplePlayback,
            positionMs = { PREVIEW_POSITION_MS },
            player = PreviewPlayerController,
            settled = true,
            lyrics = SampleLyrics,
            showLyrics = true,
            onClose = {},
            onEdit = {},
        )
    }
}

@Preview(name = "Portrait Line-by-Line Dark", device = Devices.PHONE, showBackground = true)
@Composable
private fun PortraitLineByLineLyricsPreview() {
    StackedPreviewShell(dark = true) {
        NowPlayingContent(
            sharedScope = this,
            playback = SamplePlayback.copy(positionMs = PREVIEW_LINE_BY_LINE_MS),
            positionMs = { PREVIEW_LINE_BY_LINE_MS },
            player = PreviewPlayerController,
            settled = true,
            lyrics = SampleLyrics,
            showLyrics = true,
            onClose = {},
            onEdit = {},
        )
    }
}

@Preview(name = "Portrait Song With Lyrics Preview", device = Devices.PHONE, showBackground = true)
@Composable
private fun PortraitSongPreview() {
    StackedPreviewShell(dark = true) {
        NowPlayingContent(
            sharedScope = this,
            playback = SamplePlayback,
            positionMs = { PREVIEW_POSITION_MS },
            player = PreviewPlayerController,
            settled = true,
            lyrics = SampleLyrics,
            onClose = {},
            onEdit = {},
        )
    }
}

/** The stacked player ties its pieces in the sheet's scope, which a preview stands in for. */
@Composable
private fun StackedPreviewShell(
    dark: Boolean,
    content: @Composable SharedTransitionScope.() -> Unit,
) {
    PreviewShell(dark) { SharedTransitionLayout { content() } }
}
