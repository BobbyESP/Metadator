/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.library

import app.cash.turbine.test
import com.bobbyesp.metadator.core.domain.FakeLibrary
import com.bobbyesp.metadator.core.domain.FakeSettings
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.library.api.AudioFolder
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class UnsupportedFormatsTest {
    private fun track(id: Long, name: String, mime: String?, folder: String = "Music/") =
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
            year = 2000,
            genre = "Pop",
            mimeType = mime,
            sizeBytes = 10,
            displayName = name,
            folder = folder,
            dateAddedEpochSeconds = 1,
            dateModifiedEpochSeconds = 1,
            artworkRef = null,
        )

    private val song = track(1, "song.flac", "audio/flac")
    private val midi = track(2, "melody.mid", "audio/midi")
    private val mislabelled = track(3, "voice.m4a", "application/octet-stream")
    private val noMime = track(4, "noise.ogg", null)

    @Test
    fun `files the app cannot edit are left out until the user asks for them`() = runTest {
        val settings = FakeSettings()
        val library =
            ScopedAudioLibrary(FakeLibrary(listOf(song, midi, mislabelled, noMime)), settings)

        library.observeTracks().test {
            assertEquals(listOf(song, mislabelled, noMime), awaitItem())

            settings.update { it.copy(showUnsupportedFormats = true) }
            assertEquals(listOf(song, midi, mislabelled, noMime), awaitItem())

            settings.update { it.copy(showUnsupportedFormats = false) }
            assertEquals(listOf(song, mislabelled, noMime), awaitItem())
        }
    }

    @Test
    fun `a file the app cannot edit is still found by id or by file`() = runTest {
        val library = ScopedAudioLibrary(FakeLibrary(listOf(midi)), FakeSettings())

        assertEquals(midi, library.track(midi.id))
        assertEquals(midi, library.findByRef(midi.ref))
    }

    @Test
    fun `formats and folders narrow the library together`() = runTest {
        val left = track(5, "left.mp3", "audio/mpeg", folder = "Recordings/")
        val settings = FakeSettings(UserSettings(excludedFolders = setOf("Recordings")))
        val library = ScopedAudioLibrary(FakeLibrary(listOf(song, midi, left)), settings)

        library.observeTracks().test { assertEquals(listOf(song), awaitItem()) }
    }

    @Test
    fun `a folder of files the app cannot edit is not counted`() = runTest {
        val settings = FakeSettings()
        val library =
            ScopedAudioLibrary(
                FakeLibrary(listOf(song, midi, track(6, "ring.mid", "audio/midi", "Ringtones/"))),
                settings,
            )

        library.observeFolders().test {
            assertEquals(listOf(AudioFolder("Music/", 1, 1)), awaitItem())

            settings.update { it.copy(showUnsupportedFormats = true) }
            assertEquals(
                setOf(AudioFolder("Music/", 2, 1), AudioFolder("Ringtones/", 1, 0)),
                awaitItem().toSet(),
            )
        }
    }

    @Test
    fun `folders are counted without listing the songs`() = runTest {
        val source =
            FakeLibrary(listOf(song, midi, track(6, "ring.mid", "audio/midi", "Ringtones/")))
        val library = ScopedAudioLibrary(source, FakeSettings())

        library.observeFolders().test {
            assertEquals(listOf(AudioFolder("Music/", 1, 1)), awaitItem())
        }
        assertEquals(0, source.trackCollections)
    }
}
