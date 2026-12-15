/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.player.media3

import android.content.Context
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.player.api.AudioPreviewPlayer
import com.bobbyesp.metadator.player.api.AudioPreviewPlayerFactory
import com.bobbyesp.metadator.player.api.PlayerController
import com.bobbyesp.metadator.player.api.PreviewPlaybackState
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Factory building isolated local [Media3AudioPreviewPlayer] instances. */
class Media3AudioPreviewPlayerFactory(
    private val context: Context,
    private val mainPlayer: PlayerController,
) : AudioPreviewPlayerFactory {
    override fun create(): AudioPreviewPlayer =
        Media3AudioPreviewPlayer(context = context.applicationContext, mainPlayer = mainPlayer)
}

/** Local single-track Media3 [ExoPlayer] wrapper for low-latency lyrics syncing and previewing. */
@OptIn(UnstableApi::class)
class Media3AudioPreviewPlayer(
    private val context: Context,
    private val mainPlayer: PlayerController,
) : AudioPreviewPlayer {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PreviewPlaybackState())
    override val state: StateFlow<PreviewPlaybackState> = _state.asStateFlow()

    private var player: ExoPlayer? = null
    private var ticker: Job? = null
    private var loopRange: LongRange? = null
    private var released = false

    private val listener =
        object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                publish()
            }

            override fun onPlayerError(error: PlaybackException) {
                _state.value = _state.value.copy(error = error.message ?: "Playback error")
            }
        }

    private fun ensurePlayer(): ExoPlayer {
        player?.let {
            return it
        }
        val created =
            audioPlayerBuilder(context, audioProcessorChain = ::PreviewAudioProcessorChain)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    /* handleAudioFocus = */ true,
                )
                .setHandleAudioBecomingNoisy(true)
                .build()
                .also { it.addListener(listener) }
        player = created
        return created
    }

    override fun load(ref: ContentRef) {
        if (released) return
        val exo = ensurePlayer()
        exo.setMediaItem(MediaItem.fromUri(ref.uri.toUri()))
        exo.prepare()
        publish()
    }

    override fun play() {
        if (released) return
        if (mainPlayer.state.value.isPlaying) {
            mainPlayer.togglePlayPause()
        }
        val exo = ensurePlayer()
        if (exo.playbackState == Player.STATE_ENDED) {
            val start = loopRange?.first ?: 0L
            exo.seekTo(start)
        }
        exo.play()
        publish()
    }

    override fun pause() {
        if (released) return
        player?.pause()
        publish()
    }

    override fun togglePlayPause() {
        if (released) return
        val exo = player ?: return
        if (exo.isPlaying || exo.playWhenReady) pause() else play()
    }

    override fun seekTo(positionMs: Long) {
        if (released) return
        val exo = player ?: return
        val duration = exo.duration.takeIf { it > 0L }
        val clamped =
            if (duration != null) positionMs.coerceIn(0L, duration)
            else positionMs.coerceAtLeast(0L)
        exo.seekTo(clamped)
        _state.value = _state.value.copy(positionMs = clamped)
    }

    override fun seekBy(deltaMs: Long) {
        seekTo(exactPositionMs() + deltaMs)
    }

    override fun setSpeed(speed: Float) {
        if (released) return
        val clamped = speed.coerceIn(0.25f, 2f)
        ensurePlayer().setPlaybackSpeed(clamped)
        _state.value = _state.value.copy(speed = clamped)
    }

    override fun setLoopRange(range: LongRange?) {
        loopRange = range?.takeIf { it.first >= 0L && it.last > it.first }
        _state.value = _state.value.copy(loopRange = loopRange)
    }

    override fun exactPositionMs(): Long =
        if (released) 0L else (player?.currentPosition ?: 0L).coerceAtLeast(0L)

    override fun release() {
        if (released) return
        released = true
        ticker?.cancel()
        ticker = null
        scope.cancel()
        player?.removeListener(listener)
        player?.release()
        player = null
    }

    private fun publish() {
        val exo = player ?: return
        val playing = exo.playWhenReady && exo.playbackState != Player.STATE_ENDED
        val buffering = exo.playbackState == Player.STATE_BUFFERING
        val loaded =
            exo.playbackState == Player.STATE_READY ||
                exo.playbackState == Player.STATE_BUFFERING ||
                exo.playbackState == Player.STATE_ENDED
        _state.value =
            _state.value.copy(
                isLoaded = loaded,
                isPlaying = playing,
                isBuffering = buffering,
                positionMs = exo.currentPosition.coerceAtLeast(0L),
                durationMs = exo.duration.takeIf { it > 0L } ?: _state.value.durationMs,
                error = _state.value.error.takeIf { exo.playerError != null },
            )
        updateTicker(exo.isPlaying)
    }

    private fun updateTicker(playing: Boolean) {
        if (playing && ticker?.isActive != true) {
            ticker = scope.launch {
                while (isActive) {
                    delay(TICK_MS.milliseconds)
                    val exo = player ?: break
                    val pos = exo.currentPosition.coerceAtLeast(0L)
                    val range = loopRange
                    if (range != null && pos >= range.last) {
                        exo.seekTo(range.first)
                        _state.value = _state.value.copy(positionMs = range.first)
                    } else {
                        _state.value = _state.value.copy(positionMs = pos)
                    }
                }
            }
        } else if (!playing) {
            ticker?.cancel()
            ticker = null
        }
    }

    private companion object {
        const val TICK_MS = 40L
    }
}
