/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.sheet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.player.api.PlaybackState
import com.bobbyesp.metadator.player.api.PlayerController

/**
 * What is playing, split by how often it changes. [state] is everything but the position, which the
 * player reports twice a second, so it changes only when the song, the queue or the mode does. The
 * position is read through [positionMs] and [progress], while drawing.
 */
@Stable
internal class PlayerPlayback(
    val state: State<PlaybackState>,
    val positionMs: () -> Long,
    val progress: () -> Float,
) {
    val current: Track?
        get() = state.value.current

    val isPlaying: Boolean
        get() = state.value.isPlaying

    val isActive: Boolean
        get() = state.value.isActive
}

@Composable
internal fun rememberPlayerPlayback(player: PlayerController): PlayerPlayback {
    val reported = player.state.collectAsStateWithLifecycle()
    return remember(reported) {
        val withoutPosition = derivedStateOf { reported.value.copy(positionMs = 0) }
        PlayerPlayback(
            state = withoutPosition,
            positionMs = { reported.value.positionMs },
            progress = { reported.value.progress },
        )
    }
}
