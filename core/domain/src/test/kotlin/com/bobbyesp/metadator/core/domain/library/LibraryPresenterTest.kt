/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.library

import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.SortOrder
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.model.TrackSort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryPresenterTest {
    private fun track(id: Long, title: String, artist: String, album: String) =
        Track(
            id = TrackId(id),
            ref = ContentRef("content://$id"),
            title = title,
            artist = artist,
            album = album,
            albumArtist = artist,
            albumId = 1,
            durationMs = id * 1000,
            trackNumber = id.toInt(),
            discNumber = null,
            year = 2000,
            genre = "Rock",
            mimeType = "audio/mpeg",
            sizeBytes = 1,
            displayName = "$title.mp3",
            folder = "Music/$album/",
            dateAddedEpochSeconds = id,
            dateModifiedEpochSeconds = id,
            artworkRef = null,
        )

    private val library =
        LibrarySnapshot(
            listOf(
                track(1, "Come Together", "The Beatles", "Abbey Road"),
                track(2, "Something", "The Beatles", "Abbey Road"),
                track(3, "Halo", "Beyoncé", "I Am"),
                track(4, "Under Pressure", "Queen", "Hot Space"),
            )
        )

    @Test
    fun `a change of sort keeps the albums, artists and folders`() = runTest {
        val presenter = LibraryPresenter()
        val filter = LibraryFilter(search = "beatles")

        val byTitle = presenter.present(library, filter, SortOrder(TrackSort.Title))
        val byDuration = presenter.present(library, filter, SortOrder(TrackSort.Duration, false))

        assertSame(byTitle.albums, byDuration.albums)
        assertSame(byTitle.artists, byDuration.artists)
        assertSame(byTitle.folders, byDuration.folders)
        assertEquals(listOf(2L, 1L), byDuration.tracks.map { it.id.value })
    }

    @Test
    fun `a change of search rebuilds the collections`() = runTest {
        val presenter = LibraryPresenter()
        val sort = SortOrder()

        val beatles = presenter.present(library, LibraryFilter(search = "beatles"), sort)
        val queen = presenter.present(library, LibraryFilter(search = "queen"), sort)

        assertNotSame(beatles.albums, queen.albums)
        assertEquals(listOf("Hot Space"), queen.albums.map { it.title })
        assertEquals(listOf("Queen"), queen.artists.map { it.title })
    }

    @Test
    fun `a new library does not reuse the collections of the old one`() = runTest {
        val presenter = LibraryPresenter()
        val filter = LibraryFilter()
        val sort = SortOrder()

        val first = presenter.present(library, filter, sort)
        val second = presenter.present(LibrarySnapshot(library.tracks.take(1)), filter, sort)

        assertNotSame(first.albums, second.albums)
        assertEquals(1, second.tracks.size)
    }

    @Test
    fun `the view matches filtering, sorting and grouping directly`() = runTest {
        val sort = SortOrder(TrackSort.Artist)
        val filter = LibraryFilter(search = "the")
        val shuffled = LibrarySnapshot(library.tracks.reversed())

        val view = LibraryPresenter().present(shuffled, filter, sort)

        val visible = library.tracks.filtered(filter).sorted(sort)
        assertEquals(visible, view.tracks)
        assertEquals(visible.albums(), view.albums)
        assertEquals(visible.artists(), view.artists)
        assertEquals(visible.folders(), view.folders)
    }

    @Test
    fun `a cancelled request stops and does not poison the next one`() = runTest {
        val presenter = LibraryPresenter()
        val filter = LibraryFilter(search = "beatles")
        var cancelled = false
        launch(start = CoroutineStart.UNDISPATCHED) {
                currentCoroutineContext().job.cancel()
                presenter.present(library, filter, SortOrder())
            }
            .invokeOnCompletion { cancelled = it is CancellationException }
        assertTrue(cancelled)

        val latest = presenter.present(library, filter, SortOrder())

        assertEquals(listOf(1L, 2L), latest.tracks.map { it.id.value }.sorted())
        assertEquals(listOf("Abbey Road"), latest.albums.map { it.title })
    }
}
