/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.player.media3

import android.content.ComponentName
import android.content.Context
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.player.api.PlaybackState
import com.bobbyesp.metadator.player.api.PlayerController
import com.bobbyesp.metadator.player.api.RepeatMode
import com.google.common.util.concurrent.ListenableFuture
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Client-side [PlayerController] that connects a [MediaController] to [PlaybackService] on first
 * use. Commands issued before the connection completes are queued so the initial play action is
 * never lost.
 *
 * Releases the controller binding while the app is in the background so an idle [PlaybackService]
 * can shut down, and reconnects on foreground only when the service still holds an active queue.
 * Must be called on the main thread, like every Media3 controller.
 */
class Media3PlayerController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val resolveTracks: suspend (List<TrackId>) -> List<Track>,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    lifecycle: Lifecycle? = ProcessLifecycleOwner.get().lifecycle,
    private val hasActiveService: () -> Boolean = { PlaybackService.hasActiveQueue },
) : PlayerController {

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val pending = ArrayDeque<(MediaController) -> Unit>()
    private var tracks: Map<String, Track> = emptyMap()
    private val unresolvedIds = mutableSetOf<String>()
    private var queue: List<Track> = emptyList()
    private var ticker: Job? = null
    private var resolveJob: Job? = null
    private var resolvingIds: Set<TrackId> = emptySet()

    private var inForeground =
        lifecycle == null || lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    private var hasObservers = false

    private val lifecycleObserver =
        object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                inForeground = true
                if (controller?.isConnected == true) {
                    publish()
                } else if (controllerFuture == null) {
                    if (hasActiveService()) {
                        connect()
                    } else {
                        clearPlaybackState()
                    }
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                inForeground = false
                updateTicker(false)
                // Keep an in-flight connection with queued commands alive until they are delivered
                // so a play tap right before backgrounding is never lost.
                if (pending.isEmpty()) {
                    disconnect(clearState = false)
                }
            }
        }

    private val controllerListener =
        object : MediaController.Listener {
            override fun onDisconnected(controller: MediaController) {
                if (this@Media3PlayerController.controller === controller) {
                    disconnect(clearState = true)
                }
            }
        }

    private val listener =
        object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.contains(Player.EVENT_TIMELINE_CHANGED)) readQueue(player)
                publish()
            }

            override fun onPlayerError(error: PlaybackException) {
                _state.update { it.copy(error = error.message) }
            }
        }

    init {
        lifecycle?.let { target -> scope.launch { target.addObserver(lifecycleObserver) } }
        scope.launch {
            _state.subscriptionCount
                .map { it > 0 }
                .distinctUntilChanged()
                .collect { active ->
                    hasObservers = active
                    if (active) {
                        publish()
                    } else {
                        updateTicker(false)
                    }
                }
        }
    }

    private fun withController(action: (MediaController) -> Unit) {
        val active = controller
        if (active != null) {
            if (active.isConnected) {
                action(active)
                return
            }
            disconnect(clearState = false)
        }
        pending.addLast(action)
        connect()
    }

    private fun connect() {
        if (controller != null || controllerFuture != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future =
            MediaController.Builder(context, token).setListener(controllerListener).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                if (controllerFuture !== future) {
                    MediaController.releaseFuture(future)
                    return@addListener
                }
                val connected =
                    try {
                        future.get()
                    } catch (_: Exception) {
                        null
                    }
                if (connected == null || !connected.isConnected) {
                    controllerFuture = null
                    // Drop queued commands so a later reconnection does not replay stale actions.
                    pending.clear()
                    if (connected != null) MediaController.releaseFuture(future)
                    return@addListener
                }
                controller = connected
                connected.addListener(listener)
                while (pending.isNotEmpty() && controller === connected) {
                    pending.removeFirst()(connected)
                }
                if (controller !== connected) return@addListener
                if (!inForeground) {
                    disconnect(clearState = false)
                    return@addListener
                }
                readQueue(connected)
                publish()
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    private fun disconnect(clearState: Boolean) {
        cancelResolve()
        updateTicker(false)
        val active = controller
        val future = controllerFuture
        controller = null
        controllerFuture = null
        active?.removeListener(listener)
        if (future != null) {
            MediaController.releaseFuture(future)
        } else {
            active?.release()
        }
        if (clearState) {
            pending.clear()
            clearPlaybackState()
        }
    }

    private fun clearPlaybackState() {
        cancelResolve()
        tracks = emptyMap()
        unresolvedIds.clear()
        queue = emptyList()
        _state.value = PlaybackState()
    }

    private fun cancelResolve() {
        resolveJob?.cancel()
        resolveJob = null
        resolvingIds = emptySet()
    }

    override fun play(tracks: List<Track>, startIndex: Int, shuffle: Boolean) {
        if (tracks.isEmpty()) return
        cancelResolve()
        unresolvedIds.clear()
        this.tracks = tracks.associateBy { it.id.value.toString() }
        if (controller == null) pending.clear()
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

    override fun stop() {
        cancelResolve()
        tracks = emptyMap()
        unresolvedIds.clear()
        queue = emptyList()
        val active = controller?.takeIf { it.isConnected }
        if (active != null) {
            active.stop()
            active.clearMediaItems()
        } else if (controllerFuture != null) {
            pending.clear()
            pending.addLast { player ->
                player.stop()
                player.clearMediaItems()
            }
        } else {
            updateTicker(false)
            _state.value = PlaybackState()
        }
    }

    /**
     * Whether it plays or is about to. [Player.isPlaying] drops while a song that was skipped to
     * buffers, which would show as a pause between two songs.
     */
    private val Player.wantsToPlay: Boolean
        @OptIn(UnstableApi::class) get() = !Util.shouldShowPlayButton(this)

    /** The service orders the queue (see [QueueShuffler]), so the queue is read from the player. */
    private fun readQueue(player: Player) {
        val count = player.mediaItemCount
        if (count == 0) {
            cancelResolve()
            queue = emptyList()
            return
        }

        val items = List(count) { player.getMediaItemAt(it) }
        queue = buildQueue(items)

        val missingIds =
            items
                .asSequence()
                .map { it.mediaId }
                .distinct()
                .filter { it !in tracks && it !in unresolvedIds }
                .mapNotNull { it.toLongOrNull()?.let(::TrackId) }
                .toList()
        if (missingIds.isEmpty()) {
            cancelResolve()
            return
        }

        val requested = missingIds.toSet()
        if (resolveJob?.isActive == true && resolvingIds == requested) return

        cancelResolve()
        resolvingIds = requested
        resolveJob = scope.launch {
            try {
                val fetched =
                    try {
                        withContext(ioDispatcher) { resolveTracks(missingIds) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        return@launch
                    }

                val byId = fetched.associateBy { it.id.value.toString() }
                tracks = tracks + byId
                for (id in missingIds) {
                    val key = id.value.toString()
                    if (key !in byId) unresolvedIds += key
                }

                val activePlayer = controller?.takeIf { it.isConnected } ?: return@launch
                queue =
                    buildQueue(
                        List(activePlayer.mediaItemCount) { activePlayer.getMediaItemAt(it) }
                    )
                publish()
            } finally {
                if (resolvingIds == requested) {
                    resolvingIds = emptySet()
                }
            }
        }
    }

    private fun buildQueue(items: List<MediaItem>): List<Track> = items.mapNotNull { item ->
        tracks[item.mediaId] ?: item.toFallbackTrack()
    }

    private fun publish() {
        val player = controller?.takeIf { it.isConnected } ?: return
        if (player.mediaItemCount != queue.size) readQueue(player)
        val index = if (player.mediaItemCount == 0) -1 else player.currentMediaItemIndex
        val current = queue.getOrNull(index)
        val playerError = player.playerError
        _state.update { currentState ->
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
                error = playerError?.message ?: currentState.error.takeIf { playerError != null },
            )
        }
        updateTicker(player.isPlaying)
    }

    /** The position moves on its own while playing; nothing reports it, so it is polled. */
    private fun updateTicker(playing: Boolean) {
        val shouldTick = playing && inForeground && hasObservers
        if (shouldTick && ticker?.isActive != true) {
            ticker = scope.launch {
                while (isActive) {
                    delay(TICK_MS.milliseconds)
                    val pos =
                        controller?.takeIf { it.isConnected }?.currentPosition?.coerceAtLeast(0)
                            ?: break
                    _state.update { it.copy(positionMs = pos) }
                }
            }
        } else if (!shouldTick) {
            ticker?.cancel()
            ticker = null
        }
    }

    @OptIn(UnstableApi::class)
    private fun Track.toMediaItem(): MediaItem {
        val uri = ref.uri.toUri()
        return MediaItem.Builder()
            .setMediaId(id.value.toString())
            .setUri(uri)
            // RequestMetadata survives MediaSession IPC while localConfiguration is stripped, so a
            // reconnecting controller can still build a fallback track before the library loads.
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .setAlbumArtist(albumArtist)
                    .setArtworkUri(artworkRef?.uri?.toUri())
                    .apply { if (durationMs > 0L) setDurationMs(durationMs) }
                    .build()
            )
            .build()
    }

    @OptIn(UnstableApi::class)
    private fun MediaItem.toFallbackTrack(): Track? {
        val idLong = mediaId.toLongOrNull() ?: return null
        val uriString =
            localConfiguration?.uri?.toString()
                ?: requestMetadata.mediaUri?.toString()
                ?: return null
        val title = mediaMetadata.title?.toString().orEmpty()
        return Track(
            id = TrackId(idLong),
            ref = ContentRef(uriString),
            title = title,
            artist = mediaMetadata.artist?.toString()?.ifBlank { null },
            album = mediaMetadata.albumTitle?.toString()?.ifBlank { null },
            albumArtist = mediaMetadata.albumArtist?.toString()?.ifBlank { null },
            albumId = 0L,
            durationMs = mediaMetadata.durationMs?.takeIf { it > 0L } ?: 0L,
            trackNumber = mediaMetadata.trackNumber,
            discNumber = mediaMetadata.discNumber,
            year = mediaMetadata.releaseYear ?: mediaMetadata.recordingYear,
            genre = mediaMetadata.genre?.toString()?.ifBlank { null },
            mimeType = null,
            sizeBytes = 0L,
            displayName = title,
            folder = null,
            dateAddedEpochSeconds = 0L,
            dateModifiedEpochSeconds = 0L,
            artworkRef = mediaMetadata.artworkUri?.toString()?.let(::ContentRef),
        )
    }

    private companion object {
        const val TICK_MS = 500L
    }
}
