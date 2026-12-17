/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.library

import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.library.api.AudioLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn

/**
 * Shares one upstream [AudioLibrary.observeTracks] subscription across concurrent screens (such as
 * the library root and a collection page) while releasing the upstream observer and replay buffer
 * as soon as the last subscriber leaves.
 *
 * Conflation sits before [shareIn] so newer full-library snapshots supersede older ones and a slow
 * subscriber cannot stall other screens. Upstream errors are boxed in [Result] inside [shareIn] so
 * they never fail [scope]; each downstream collector receives the failure through
 * [Result.getOrThrow] and unsubscribes, which immediately clears the replay cache so a later retry
 * starts a fresh upstream subscription.
 */
class SharedAudioLibrary(
    private val source: AudioLibrary,
    scope: CoroutineScope,
) : AudioLibrary by source {
    private val sharedTracks = flow {
        emitAll(source.observeTracks())
    }
        .map { Result.success(it) }
        .catch { error ->
            if (error is OutOfMemoryError) throw error
            emit(Result.failure(error))
        }
        .conflate()
        .shareIn(
            scope = scope,
            started =
                SharingStarted.WhileSubscribed(
                    stopTimeoutMillis = 0,
                    replayExpirationMillis = 0,
                ),
            replay = 1,
        )

    override fun observeTracks(): Flow<List<Track>> = sharedTracks.map { it.getOrThrow() }
}
