/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.session

import com.bobbyesp.metadator.core.domain.lyrics.editor.LyricsSync
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Preview
import com.bobbyesp.metadator.feature.lyrics.state.PreviewTransport
import com.bobbyesp.metadator.player.api.AudioPreviewPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The lyrics editor's own player, which plays the song while its lyrics are timed. */
internal class PreviewSession(private val player: AudioPreviewPlayer, scope: CoroutineScope) {

    val transport: Flow<PreviewTransport> =
        player.state
            .map {
                PreviewTransport(
                    isLoaded = it.isLoaded,
                    isPlaying = it.isPlaying,
                    isBuffering = it.isBuffering,
                    durationMs = it.durationMs,
                    speed = it.speed,
                    loopRange = it.loopRange,
                )
            }
            .distinctUntilChanged()

    val positionMs: StateFlow<Long> =
        player.state
            .map { it.positionMs }
            .stateIn(scope, SharingStarted.Eagerly, player.state.value.positionMs)

    /** Read from the player itself, since a tap must be timed more finely than state updates. */
    fun nowMs(): Long = player.exactPositionMs()

    fun load(ref: ContentRef) = player.load(ref)

    fun play() = player.play()

    fun handle(intent: Preview) =
        when (intent) {
            Preview.PlayPause -> player.togglePlayPause()
            is Preview.SeekTo -> player.seekTo(intent.positionMs)
            is Preview.SeekBy -> player.seekBy(intent.deltaMs)
            is Preview.SetSpeed -> player.setSpeed(intent.speed)
        }

    fun stepBack() = player.seekBy(-LyricsSync.STEP_BACK_MS)

    fun setLoop(range: LongRange?) = player.setLoopRange(range)

    fun release() = player.release()
}
