/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.library.mediastore

import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

class TrackListBuilderTest {
    private fun track(id: Long, title: String = "Song $id") =
        Track(
            id = TrackId(id),
            ref = ContentRef("content://$id"),
            title = title,
            artist = "Artist",
            album = "Album",
            albumArtist = null,
            albumId = 1,
            durationMs = 1000,
            trackNumber = 1,
            discNumber = null,
            year = 2020,
            genre = "Pop",
            mimeType = "audio/flac",
            sizeBytes = 10,
            displayName = "$id.flac",
            folder = "Music/",
            dateAddedEpochSeconds = 1,
            dateModifiedEpochSeconds = 1,
            artworkRef = null,
        )

    private fun list(previous: List<Track>, vararg rows: Track): List<Track> =
        TrackListBuilder(previous, rows.size).apply { rows.forEach(::add) }.build()

    @Test
    fun `only the song that changed is a new one`() {
        val previous = listOf(track(1), track(2), track(3))
        val next = list(previous, track(1), track(2, "Renamed"), track(3))

        assertSame(previous[0], next[0])
        assertEquals("Renamed", next[1].title)
        assertSame(previous[2], next[2])
    }

    @Test
    fun `songs that appear or go do not cost the others theirs`() {
        val previous = listOf(track(1), track(3), track(5))
        val next = list(previous, track(2), track(3), track(4), track(5), track(6))

        assertEquals(listOf(2L, 3L, 4L, 5L, 6L), next.map { it.id.value })
        assertSame(previous[1], next[1])
        assertSame(previous[2], next[3])
    }

    @Test
    fun `a list with nothing new is the list there was`() {
        val previous = listOf(track(1), track(2))
        assertSame(previous, list(previous, track(1), track(2)))
        assertNotSame(previous, list(previous, track(1)))
        assertNotSame(previous, list(previous, track(1), track(2), track(3)))
    }

    @Test
    fun `rows in another order are still listed as they are`() {
        val previous = listOf(track(1), track(2))
        assertEquals(listOf(track(2), track(1)), list(previous, track(2), track(1)))
    }
}
