/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.player.media3

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.util.UnstableApi

/**
 * Plays the lyrics editor's slowed-down songs through [MusicTimeStretchProcessor] in place of
 * Media3's speech-tuned Sonic. Pitch always stays as recorded and silence is never skipped.
 */
@OptIn(UnstableApi::class)
internal class PreviewAudioProcessorChain : AudioProcessorChain {
    private val stretcher = MusicTimeStretchProcessor()
    private val processors = arrayOf<AudioProcessor>(stretcher)

    override fun getAudioProcessors(): Array<AudioProcessor> = processors

    override fun applyPlaybackParameters(
        playbackParameters: PlaybackParameters
    ): PlaybackParameters {
        stretcher.setSpeed(playbackParameters.speed)
        return PlaybackParameters(playbackParameters.speed, 1f)
    }

    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean = false

    override fun getMediaDuration(playoutDuration: Long): Long =
        stretcher.mediaDuration(playoutDuration)

    override fun getSkippedOutputFrameCount(): Long = 0L
}
