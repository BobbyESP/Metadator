/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.library

import app.cash.turbine.test
import com.bobbyesp.metadator.core.domain.FakeLibrary
import com.bobbyesp.metadator.core.domain.FakeSettings
import com.bobbyesp.metadator.core.domain.FakeTagFiles
import com.bobbyesp.metadator.core.domain.FakeTrackTagCache
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceLibraryTest {
    private fun track(id: Long, folder: String, name: String = "$id.flac", mime: String? = null) =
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
            year = null,
            genre = "Pop",
            mimeType = mime,
            sizeBytes = 10,
            displayName = name,
            folder = folder,
            dateAddedEpochSeconds = 1,
            dateModifiedEpochSeconds = 1,
            artworkRef = null,
        )

    private val kept = track(1, "Music/")
    private val left = track(2, "Recordings/")
    private val files =
        FakeTagFiles(
            listOf(kept, left).associate {
                it.ref to TagSnapshot(TagMap.of("DATE" to listOf("2020")), emptyList())
            }
        )

    @Test
    fun `a song left out keeps the tags read from its file`() = runTest {
        val settings = FakeSettings()
        val cache = FakeTrackTagCache()
        val library = deviceLibrary(FakeLibrary(listOf(kept, left)), settings, files, cache)

        library.observeTracks().test {
            while (awaitItem().any { it.year == null }) continue
            val reads = files.reads.size

            settings.update { it.copy(excludedFolders = setOf("Recordings")) }
            assertEquals(listOf(kept.id), awaitItem().map { it.id })
            assertEquals(setOf(kept.id, left.id), cache.entries.keys)

            settings.update { it.copy(excludedFolders = emptySet()) }
            val shown = awaitItem()
            assertEquals(listOf(kept.id, left.id), shown.map { it.id })
            assertTrue(shown.all { it.year == 2020 })
            expectNoEvents()
            assertEquals(reads, files.reads.size)
        }
    }

    @Test
    fun `a song gone from the device is forgotten`() = runTest {
        val source = FakeLibrary(listOf(kept, left))
        val cache = FakeTrackTagCache()
        val library = deviceLibrary(source, FakeSettings(), files, cache)

        library.observeTracks().test {
            while (awaitItem().any { it.year == null }) continue
            source.tracks.value = listOf(kept)
            assertEquals(listOf(kept.id), awaitItem().map { it.id })
        }
        assertEquals(setOf(kept.id), cache.entries.keys)
    }

    @Test
    fun `counting folders reads no file`() = runTest {
        val midi = track(3, "Ringtones/", name = "ring.mid", mime = "audio/midi")
        val source = FakeLibrary(listOf(kept, left, midi))
        val library = deviceLibrary(source, FakeSettings(), files, FakeTrackTagCache())

        library.observeFolders().test {
            assertEquals(setOf("Music/", "Recordings/"), awaitItem().map { it.path }.toSet())
        }
        assertEquals(0, source.trackCollections)
        assertTrue(files.reads.isEmpty())
    }
}
