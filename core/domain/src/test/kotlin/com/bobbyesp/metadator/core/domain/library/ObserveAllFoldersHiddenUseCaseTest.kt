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
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ObserveAllFoldersHiddenUseCaseTest {
    private fun track(id: Long, folder: String?) =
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
            mimeType = "audio/mpeg",
            sizeBytes = 10,
            displayName = "$id.mp3",
            folder = folder,
            dateAddedEpochSeconds = 1,
            dateModifiedEpochSeconds = 1,
            artworkRef = null,
        )

    @Test
    fun `every folder with songs is hidden`() = runTest {
        val library = FakeLibrary(listOf(track(1, "Music/Rock/"), track(2, "Recordings/")))
        val settings = FakeSettings(UserSettings(excludedFolders = setOf("Music", "Recordings")))

        ObserveAllFoldersHiddenUseCase(library, settings)().test { assertEquals(true, awaitItem()) }
    }

    @Test
    fun `a folder left in keeps the library from being hidden`() = runTest {
        val library = FakeLibrary(listOf(track(1, "Music/"), track(2, "Recordings/")))
        val settings = FakeSettings(UserSettings(excludedFolders = setOf("Recordings")))

        ObserveAllFoldersHiddenUseCase(library, settings)().test {
            assertEquals(false, awaitItem())
        }
    }

    @Test
    fun `a device with no songs is empty, not hidden`() = runTest {
        val settings = FakeSettings(UserSettings(excludedFolders = setOf("Music")))

        ObserveAllFoldersHiddenUseCase(FakeLibrary(), settings)().test {
            assertEquals(false, awaitItem())
        }
    }

    @Test
    fun `nothing is hidden when nothing is excluded`() = runTest {
        val library = FakeLibrary(listOf(track(1, "Music/")))

        ObserveAllFoldersHiddenUseCase(library, FakeSettings())().test {
            assertEquals(false, awaitItem())
        }
    }

    @Test
    fun `it follows the exclusions as they change`() = runTest {
        val library = FakeLibrary(listOf(track(1, "Music/")))
        val settings = FakeSettings()

        ObserveAllFoldersHiddenUseCase(library, settings)().test {
            assertEquals(false, awaitItem())

            settings.update { it.copy(excludedFolders = setOf("Music")) }
            assertEquals(true, awaitItem())

            settings.update { it.copy(excludedFolders = emptySet()) }
            assertEquals(false, awaitItem())
        }
    }

    @Test
    fun `it counts the folders before the exclusions of the scoped library`() = runTest {
        val settings = FakeSettings(UserSettings(excludedFolders = setOf("Music")))
        val library = ScopedAudioLibrary(FakeLibrary(listOf(track(1, "Music/"))), settings)

        ObserveAllFoldersHiddenUseCase(library, settings)().test { assertEquals(true, awaitItem()) }
    }
}
