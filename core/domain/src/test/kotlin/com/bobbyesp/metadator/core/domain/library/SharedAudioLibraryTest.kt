/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.library

import app.cash.turbine.test
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.library.api.AudioFolder
import com.bobbyesp.metadator.library.api.AudioLibrary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SharedAudioLibraryTest {
    private fun track(id: Long) =
        Track(
            id = TrackId(id),
            ref = ContentRef("content://$id"),
            title = "Song $id",
            artist = "Artist",
            album = "Album",
            albumArtist = "Artist",
            albumId = 1,
            durationMs = 1_000,
            trackNumber = id.toInt(),
            discNumber = null,
            year = 2020,
            genre = "Rock",
            mimeType = "audio/mpeg",
            sizeBytes = 10,
            displayName = "$id.mp3",
            folder = "Music/",
            dateAddedEpochSeconds = id,
            dateModifiedEpochSeconds = id,
            artworkRef = null,
        )

    private class CountingLibrary(private val flowFactory: () -> Flow<List<Track>>) : AudioLibrary {
        var subscriptions = 0
        var activeSubscriptions = 0

        override fun observeTracks(): Flow<List<Track>> =
            flowFactory()
                .onStart {
                    subscriptions++
                    activeSubscriptions++
                }
                .onCompletion { activeSubscriptions-- }

        override fun observeFolders(): Flow<List<AudioFolder>> = emptyFlow()

        override suspend fun track(id: TrackId): Track? = null

        override suspend fun findByRef(ref: ContentRef): Track? = null

        override suspend fun refresh() = Unit
    }

    @Test
    fun `concurrent subscribers share one upstream subscription and receive the same list`() =
        runTest {
            val upstream = MutableSharedFlow<List<Track>>(replay = 1)
            val source = CountingLibrary { upstream }
            val shared = SharedAudioLibrary(source, backgroundScope)
            val initial = listOf(track(1), track(2))

            val firstSeen = mutableListOf<List<Track>>()
            val secondSeen = mutableListOf<List<Track>>()

            val first = launch { shared.observeTracks().collect(firstSeen::add) }
            runCurrent()
            upstream.emit(initial)
            runCurrent()

            val second = launch { shared.observeTracks().collect(secondSeen::add) }
            runCurrent()

            assertEquals(1, source.subscriptions)
            assertEquals(1, source.activeSubscriptions)
            assertSame(initial, firstSeen.single())
            assertSame(initial, secondSeen.single())

            val updated = listOf(track(1), track(2), track(3))
            upstream.emit(updated)
            runCurrent()

            assertSame(updated, firstSeen.last())
            assertSame(updated, secondSeen.last())

            first.cancel()
            runCurrent()
            assertEquals(1, source.activeSubscriptions)

            second.cancel()
            runCurrent()
            assertEquals(0, source.activeSubscriptions)
        }

    @Test
    fun `upstream error is delivered to subscribers and clears so a later retry resubscribes`() =
        runTest {
            val song = track(1)
            var attempt = 0
            val source = CountingLibrary {
                attempt++
                if (attempt == 1) {
                    flow { error("resolver failed") }
                } else {
                    flow { emit(listOf(song)) }
                }
            }
            val shared = SharedAudioLibrary(source, backgroundScope)

            shared.observeTracks().test {
                val failure = awaitError()
                assertEquals("resolver failed", failure.message)
            }
            runCurrent()
            assertEquals(0, source.activeSubscriptions)

            shared.observeTracks().test {
                assertEquals(listOf(song), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
            runCurrent()
            assertEquals(2, source.subscriptions)
            assertEquals(0, source.activeSubscriptions)
        }

    @Test
    fun `re-subscribing after all subscribers leave starts a fresh upstream subscription`() =
        runTest {
            val song = track(1)
            val source = CountingLibrary { flow { emit(listOf(song)) } }
            val shared = SharedAudioLibrary(source, backgroundScope)

            shared.observeTracks().test {
                assertEquals(listOf(song), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
            runCurrent()
            assertEquals(0, source.activeSubscriptions)

            shared.observeTracks().test {
                assertEquals(listOf(song), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
            runCurrent()
            assertEquals(2, source.subscriptions)
            assertEquals(0, source.activeSubscriptions)
        }
}
