/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.player.api

import com.bobbyesp.metadator.core.model.ContentRef
import kotlinx.coroutines.flow.StateFlow

/**
 * Isolated single-track audio player for the lyrics syncer and preview. Pauses the main queue
 * politely without clearing it and exposes synchronous clock reads for zero-latency tap timing.
 */
interface AudioPreviewPlayer {
    val state: StateFlow<PreviewPlaybackState>

    fun load(ref: ContentRef)

    fun play()

    fun pause()

    fun togglePlayPause()

    fun seekTo(positionMs: Long)

    fun seekBy(deltaMs: Long)

    fun setSpeed(speed: Float)

    fun setLoopRange(range: LongRange?)

    /** Synchronous read of the audio clock in milliseconds for zero-latency sync taps. */
    fun exactPositionMs(): Long

    fun release()
}

/** Creates isolated [AudioPreviewPlayer] instances scoped to a screen or ViewModel. */
interface AudioPreviewPlayerFactory {
    fun create(): AudioPreviewPlayer
}

data class PreviewPlaybackState(
    val isLoaded: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1f,
    val loopRange: LongRange? = null,
    val error: String? = null,
) {
    val progress: Float
        get() = if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
}
