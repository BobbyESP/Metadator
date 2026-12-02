/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.preview

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import com.bobbyesp.metadator.core.model.ImmersiveLyricsInfo
import com.bobbyesp.metadator.feature.player.wide.NowPlayingWideContent

@Preview(name = "Tablet Split Dark", device = Devices.TABLET, showBackground = true)
@Composable
private fun WideSplitLyricsDarkPreview() {
    PreviewShell(dark = true) {
        NowPlayingWideContent(
            track = SampleTrack,
            playback = SamplePlayback,
            positionMs = { PREVIEW_POSITION_MS },
            player = PreviewPlayerController,
            lyrics = SampleLyrics,
            compact = false,
            settled = true,
            onClose = {},
            onEdit = {},
        )
    }
}

@Preview(name = "Tablet Split Light", device = Devices.TABLET, showBackground = true)
@Composable
private fun WideSplitLyricsLightPreview() {
    PreviewShell(dark = false) {
        NowPlayingWideContent(
            track = SampleTrack,
            playback = SamplePlayback,
            positionMs = { PREVIEW_POSITION_MS },
            player = PreviewPlayerController,
            lyrics = SampleLyrics,
            compact = false,
            settled = true,
            onClose = {},
            onEdit = {},
        )
    }
}

@Preview(name = "Tablet Immersive Side", device = Devices.TABLET, showBackground = true)
@Composable
private fun WideImmersiveSidePreview() {
    PreviewShell(dark = true) {
        NowPlayingWideContent(
            track = SampleTrack,
            playback = SamplePlayback,
            positionMs = { PREVIEW_POSITION_MS },
            player = PreviewPlayerController,
            lyrics = SampleLyrics,
            compact = false,
            settled = true,
            immersiveLyricsInfo = ImmersiveLyricsInfo.Side,
            initialImmersive = true,
            onClose = {},
            onEdit = {},
        )
    }
}

@Preview(name = "Tablet Immersive Top Header", device = Devices.TABLET, showBackground = true)
@Composable
private fun WideImmersiveTopPreview() {
    PreviewShell(dark = true) {
        NowPlayingWideContent(
            track = SampleTrack,
            playback = SamplePlayback,
            positionMs = { PREVIEW_POSITION_MS },
            player = PreviewPlayerController,
            lyrics = SampleLyrics,
            compact = false,
            settled = true,
            immersiveLyricsInfo = ImmersiveLyricsInfo.Top,
            initialImmersive = true,
            onClose = {},
            onEdit = {},
        )
    }
}

@Preview(name = "Tablet Immersive Lyrics Only", device = Devices.TABLET, showBackground = true)
@Composable
private fun WideImmersiveLyricsPreview() {
    PreviewShell(dark = true) {
        NowPlayingWideContent(
            track = SampleTrack,
            playback = SamplePlayback,
            positionMs = { PREVIEW_POSITION_MS },
            player = PreviewPlayerController,
            lyrics = SampleLyrics,
            compact = false,
            settled = true,
            immersiveLyricsInfo = ImmersiveLyricsInfo.Hidden,
            initialImmersive = true,
            onClose = {},
            onEdit = {},
        )
    }
}

@Preview(
    name = "Phone Landscape Compact",
    widthDp = 840,
    heightDp = 390,
    showBackground = true,
)
@Composable
private fun WideCompactLyricsPreview() {
    PreviewShell(dark = true) {
        NowPlayingWideContent(
            track = SampleTrack,
            playback = SamplePlayback,
            positionMs = { PREVIEW_POSITION_MS },
            player = PreviewPlayerController,
            lyrics = SampleLyrics,
            compact = true,
            settled = true,
            onClose = {},
            onEdit = {},
        )
    }
}

@Preview(name = "Tablet Interlude Dots", device = Devices.TABLET, showBackground = true)
@Composable
private fun WideInterludePreview() {
    PreviewShell(dark = true) {
        NowPlayingWideContent(
            track = SampleTrack,
            playback = SamplePlayback.copy(positionMs = PREVIEW_INTERLUDE_MS),
            positionMs = { PREVIEW_INTERLUDE_MS },
            player = PreviewPlayerController,
            lyrics = SampleLyrics,
            compact = false,
            settled = true,
            onClose = {},
            onEdit = {},
        )
    }
}
