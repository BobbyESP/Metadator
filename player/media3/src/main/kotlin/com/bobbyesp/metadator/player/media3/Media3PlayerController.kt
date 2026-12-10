/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.player.media3

import android.content.ComponentName
import android.content.Context
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.player.api.PlaybackState
import com.bobbyesp.metadator.player.api.PlayerController
import com.bobbyesp.metadator.player.api.RepeatMode
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Client-side [PlayerController] that connects a [MediaController] to [PlaybackService] on first
 * use. Commands issued before the connection completes are queued so the initial play action is
 * never lost.
 *
 * Must be called on the main thread, like every Media3 controller.
 */
class Media3PlayerController(
    private val context: Context,
    private val scope: CoroutineScope,
) : PlayerController {

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var connecting = false
    private val pending = ArrayDeque<(MediaController) -> Unit>()
    private var tracks: Map<String, Track> = emptyMap()
    private var queue: List<Track> = emptyList()
    private var ticker: Job? = null

    private val listener =
        object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.contains(Player.EVENT_TIMELINE_CHANGED)) readQueue(player)
                publish()
            }

            override fun onPlayerError(error: PlaybackException) {
                _state.value = _state.value.copy(error = error.message)
            }
        }

    private fun withController(action: (MediaController) -> Unit) {
        controller?.let {
            action(it)
            return
        }
        pending.addLast(action)
        if (connecting) return
        connecting = true
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            {
                connecting = false
                val connected = runCatching { future.get() }.getOrNull() ?: return@addListener
                controller = connected
                connected.addListener(listener)
                while (pending.isNotEmpty()) pending.removeFirst()(connected)
                readQueue(connected)
                publish()
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    override fun play(tracks: List<Track>, startIndex: Int, shuffle: Boolean) {
        if (tracks.isEmpty()) return
        this.tracks = tracks.associateBy { it.id.value.toString() }
        val first =
            if (shuffle) Random.nextInt(tracks.size) else startIndex.coerceIn(tracks.indices)
        withController { player ->
            // Reset shuffle first so enabling it below triggers the service to reshuffle the queue.
            player.shuffleModeEnabled = false
            player.setMediaItems(tracks.map { it.toMediaItem() }, first, 0L)
            player.shuffleModeEnabled = shuffle
            player.prepare()
            player.play()
        }
    }

    override fun togglePlayPause() = withController { player ->
        if (player.wantsToPlay) player.pause()
        else {
            if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition(0)
            player.play()
        }
    }

    override fun seekTo(positionMs: Long) = withController { it.seekTo(positionMs) }

    override fun skipToNext() = withController { it.seekToNext() }

    override fun skipToPrevious() = withController { it.seekToPrevious() }

    override fun skipToQueueItem(index: Int) = withController { it.seekToDefaultPosition(index) }

    override fun setShuffle(enabled: Boolean) = withController { it.shuffleModeEnabled = enabled }

    override fun setRepeatMode(mode: RepeatMode) = withController {
        it.repeatMode =
            when (mode) {
                RepeatMode.Off -> Player.REPEAT_MODE_OFF
                RepeatMode.All -> Player.REPEAT_MODE_ALL
                RepeatMode.One -> Player.REPEAT_MODE_ONE
            }
    }

    override fun stop() = withController { player ->
        player.stop()
        player.clearMediaItems()
    }

    /**
     * Whether it plays or is about to. [Player.isPlaying] drops while a song that was skipped to
     * buffers, which would show as a pause between two songs.
     */
    private val Player.wantsToPlay: Boolean
        @OptIn(UnstableApi::class) get() = !Util.shouldShowPlayButton(this)

    /** The service orders the queue (see [QueueShuffler]), so the queue is read from the player. */
    private fun readQueue(player: Player) {
        queue =
            List(player.mediaItemCount) { tracks[player.getMediaItemAt(it).mediaId] }
                .filterNotNull()
    }

    private fun publish() {
        val player = controller ?: return
        val index = if (player.mediaItemCount == 0) -1 else player.currentMediaItemIndex
        val current = queue.getOrNull(index)
        _state.value =
            PlaybackState(
                queue = queue,
                currentIndex = index,
                isPlaying = player.wantsToPlay,
                isBuffering = player.playbackState == Player.STATE_BUFFERING,
                positionMs = player.currentPosition.coerceAtLeast(0),
                durationMs = player.duration.takeIf { it > 0 } ?: current?.durationMs ?: 0L,
                shuffle = player.shuffleModeEnabled,
                repeatMode =
                    when (player.repeatMode) {
                        Player.REPEAT_MODE_ONE -> RepeatMode.One
                        Player.REPEAT_MODE_ALL -> RepeatMode.All
                        else -> RepeatMode.Off
                    },
                error = _state.value.error.takeIf { player.playerError != null },
            )
        updateTicker(player.isPlaying)
    }

    /** The position moves on its own while playing; nothing reports it, so it is polled. */
    private fun updateTicker(playing: Boolean) {
        if (playing && ticker?.isActive != true) {
            ticker = scope.launch {
                while (isActive) {
                    delay(TICK_MS.milliseconds)
                    controller?.let { player ->
                        _state.value =
                            _state.value.copy(positionMs = player.currentPosition.coerceAtLeast(0))
                    }
                }
            }
        } else if (!playing) {
            ticker?.cancel()
            ticker = null
        }
    }

    private fun Track.toMediaItem(): MediaItem =
        MediaItem.Builder()
            .setMediaId(id.value.toString())
            .setUri(ref.uri.toUri())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .setAlbumArtist(albumArtist)
                    .setArtworkUri(artworkRef?.uri?.toUri())
                    .build()
            )
            .build()

    private companion object {
        const val TICK_MS = 500L
    }
}
