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
import com.bobbyesp.metadator.library.api.AudioQuery
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryFoldersTest {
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
    fun `a folder excludes itself and everything below it`() {
        val excluded = setOf("Recordings")

        assertTrue(isFolderExcluded("Recordings/", excluded))
        assertTrue(isFolderExcluded("Recordings/Calls/2024/", excluded))
        assertFalse(isFolderExcluded("Recordings 2/", excluded))
        assertFalse(isFolderExcluded("Music/Recordings/", excluded))
        assertFalse(isFolderExcluded(null, excluded))
        assertFalse(isFolderExcluded("Music/", emptySet()))
    }

    @Test
    fun `excluding a folder drops the exclusions below it and putting it back keeps the rest`() {
        val excluded = setOf("Music/Podcasts/Old", "Download")

        val withParent = withFolderExcluded(excluded, "Music/Podcasts", exclude = true)
        assertEquals(setOf("Music/Podcasts", "Download"), withParent)
        assertEquals(setOf("Download"), withFolderExcluded(withParent, "Music/Podcasts", false))
    }

    @Test
    fun `a folder that only leads to another is not listed`() {
        val entries =
            folderEntries(
                listOf(
                    AudioFolder("Android/media/app/Voice/", 3, 3),
                    AudioFolder("Music/", 10, 10),
                ),
                emptySet(),
            )

        assertEquals(
            listOf("Android/media/app/Voice" to 3, "Music" to 10),
            entries.map { it.label to it.trackCount },
        )
    }

    @Test
    fun `folders are listed in the order of a collator, not of code points`() {
        val entries =
            folderEntries(
                listOf(AudioFolder("Music/Zed/", 1, 1), AudioFolder("Music/Éclair/", 1, 1)),
                emptySet(),
            )

        assertEquals(
            listOf("Music", "Éclair", "Zed"),
            entries.map { it.label },
        )
    }

    @Test
    fun `a branching folder is listed with its subfolders indented under it`() {
        val entries =
            folderEntries(
                listOf(
                    AudioFolder("Android/media/app/Voice/2024-01/", 2, 2),
                    AudioFolder("Android/media/app/Voice/2024-02/", 3, 3),
                ),
                emptySet(),
            )

        assertEquals(
            listOf(
                Triple("Android/media/app/Voice", 0, 5),
                Triple("2024-01", 1, 2),
                Triple("2024-02", 1, 3),
            ),
            entries.map { Triple(it.label, it.depth, it.trackCount) },
        )
    }

    @Test
    fun `a folder with songs and subfolders counts them all`() {
        val entries =
            folderEntries(
                listOf(AudioFolder("Music/", 4, 4), AudioFolder("Music/Live/", 6, 6)),
                emptySet(),
            )

        assertEquals(listOf("Music" to 10, "Live" to 6), entries.map { it.label to it.trackCount })
    }

    @Test
    fun `subfolders of an excluded folder cannot be put back alone`() {
        val entries =
            folderEntries(
                listOf(AudioFolder("Music/", 4, 4), AudioFolder("Music/Live/", 6, 6)),
                setOf("Music"),
            )

        assertEquals(
            listOf(FolderExclusion.Excluded, FolderExclusion.ExcludedByParent),
            entries.map { it.exclusion },
        )
    }

    @Test
    fun `an excluded folder with no songs left is still listed so it can be put back`() {
        val entries = folderEntries(listOf(AudioFolder("Music/", 4, 4)), setOf("Gone/Away"))

        assertEquals(
            listOf("Gone/Away" to 0, "Music" to 4),
            entries.map { it.label to it.trackCount },
        )
        assertEquals(FolderExclusion.Excluded, entries.first().exclusion)
    }

    @Test
    fun `folders are told apart without regard to the slashes around them`() {
        val entries =
            folderEntries(listOf(AudioFolder("/Music/", 1, 1), AudioFolder("Music", 2, 2)), setOf())

        assertEquals(listOf("Music" to 3), entries.map { it.label to it.trackCount })
    }

    @Test
    fun `the scoped library leaves out excluded folders and follows the settings live`() = runTest {
        val kept = track(1, "Music/Rock/")
        val left = track(2, "Recordings/Calls/")
        val noFolder = track(3, null)
        val settings = FakeSettings()
        val library = ScopedAudioLibrary(FakeLibrary(listOf(kept, left, noFolder)), settings)

        library.observeTracks().test {
            assertEquals(listOf(kept, left, noFolder), awaitItem())

            settings.update { it.copy(excludedFolders = setOf("Recordings")) }
            assertEquals(listOf(kept, noFolder), awaitItem())

            settings.update { it.copy(excludedFolders = emptySet()) }
            assertEquals(listOf(kept, left, noFolder), awaitItem())
        }
    }

    @Test
    fun `the scoped library still finds a song in an excluded folder`() = runTest {
        val left = track(2, "Recordings/")
        val settings = FakeSettings(UserSettings(excludedFolders = setOf("Recordings")))
        val library = ScopedAudioLibrary(FakeLibrary(listOf(left)), settings)

        assertEquals(left, library.track(left.id))
        assertEquals(left, library.findByRef(left.ref))
    }

    @Test
    fun `the folders offered are the ones before the exclusions`() = runTest {
        val settings = FakeSettings(UserSettings(excludedFolders = setOf("Recordings")))
        val library = ScopedAudioLibrary(FakeLibrary(listOf(track(2, "Recordings/"))), settings)

        library.observeFolders().test {
            assertEquals(listOf(AudioFolder("Recordings/", 1, 1)), awaitItem())
        }
    }

    @Test
    fun `the audio query follows only what changes what counts as a song`() = runTest {
        val settings = FakeSettings()

        settings.audioQuery().test {
            assertEquals(AudioQuery(), awaitItem())

            settings.update { it.copy(excludedFolders = setOf("A")) }
            expectNoEvents()

            settings.update { it.copy(includeNonMusic = true) }
            assertEquals(AudioQuery(includeNonMusic = true), awaitItem())

            settings.update { it.copy(includeSystemSounds = true) }
            assertEquals(
                AudioQuery(includeNonMusic = true, includeSystemSounds = true),
                awaitItem(),
            )
        }
    }
}
