/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.analytics

import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.UserProperty
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.player.api.PlaybackState
import com.bobbyesp.metadator.player.api.PlayerController
import com.bobbyesp.metadator.player.api.RepeatMode
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow

class FakeAnalytics(override val isAvailable: Boolean = true) : Analytics {
    val events = mutableListOf<AnalyticsEvent>()
    val properties = mutableListOf<UserProperty>()
    val enabled = mutableListOf<Boolean>()

    override fun setEnabled(enabled: Boolean) {
        this.enabled += enabled
    }

    override fun log(event: AnalyticsEvent) {
        events += event
    }

    override fun set(property: UserProperty) {
        properties += property
    }

    inline fun <reified T : AnalyticsEvent> all(): List<T> = events.filterIsInstance<T>()
}

class FakeUsageStore(var saves: Int = 0, var profiled: Long = 0) : UsageStore {
    var failing = false

    override suspend fun countSave(known: Int): Int {
        if (failing) throw IOException("disk full")
        saves = maxOf(saves, known) + 1
        return saves
    }

    override suspend fun profiledAt() = profiled

    override suspend fun setProfiledAt(epochMillis: Long) {
        profiled = epochMillis
    }
}

class FakePlayer : PlayerController {
    override val state = MutableStateFlow(PlaybackState())

    override fun play(tracks: List<Track>, startIndex: Int, shuffle: Boolean) {
        state.value = PlaybackState(tracks, startIndex, isPlaying = true, shuffle = shuffle)
    }

    override fun togglePlayPause() {
        state.value = state.value.copy(isPlaying = !state.value.isPlaying)
    }

    override fun seekTo(positionMs: Long) {
        state.value = state.value.copy(positionMs = positionMs)
    }

    override fun skipToNext() = skipToQueueItem(state.value.currentIndex + 1)

    override fun skipToPrevious() = skipToQueueItem(state.value.currentIndex - 1)

    override fun skipToQueueItem(index: Int) {
        state.value = state.value.copy(currentIndex = index)
    }

    override fun setShuffle(enabled: Boolean) = Unit

    override fun setRepeatMode(mode: RepeatMode) = Unit

    override fun stop() {
        state.value = PlaybackState()
    }
}

internal fun track(id: Long, name: String = "song.mp3", genre: String? = "Pop", year: Int? = 2000) =
    Track(
        id = TrackId(id),
        ref = ContentRef("content://$id"),
        title = "Song $id",
        artist = "Artist",
        album = "Album",
        albumArtist = "Artist",
        albumId = 1,
        durationMs = 1000,
        trackNumber = 1,
        discNumber = null,
        year = year,
        genre = genre,
        mimeType = null,
        sizeBytes = 10,
        displayName = name,
        folder = "Music/",
        dateAddedEpochSeconds = 1,
        dateModifiedEpochSeconds = 1,
        artworkRef = null,
    )
