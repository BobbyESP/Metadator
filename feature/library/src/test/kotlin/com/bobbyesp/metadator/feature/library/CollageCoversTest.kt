/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library

import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackCollection
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.feature.library.collection.collageCovers
import org.junit.Assert.assertEquals
import org.junit.Test

class CollageCoversTest {
    private fun track(id: Int, cover: String?) =
        Track(
            id = TrackId(id.toLong()),
            ref = ContentRef("content://audio/$id"),
            title = "Song $id",
            artist = null,
            album = null,
            albumArtist = null,
            albumId = id.toLong(),
            durationMs = 0,
            trackNumber = null,
            discNumber = null,
            year = null,
            genre = null,
            mimeType = null,
            sizeBytes = 0,
            displayName = "$id.mp3",
            folder = null,
            dateAddedEpochSeconds = 0,
            dateModifiedEpochSeconds = 0,
            artworkRef = cover?.let { ContentRef(it) },
        )

    private fun folder(vararg covers: String?) =
        TrackCollection.Folder(
            "music",
            "Music",
            covers.mapIndexed { index, cover -> track(index, cover) },
        )

    @Test
    fun `the collage repeats no cover, since songs of one album share it`() {
        val covers = folder("a", "a", "b", "a", "c").collageCovers()

        assertEquals(listOf("a", "b", "c"), covers)
    }

    @Test
    fun `the collage has at most four covers`() {
        val covers = folder("a", "b", "c", "d", "e", "f").collageCovers()

        assertEquals(listOf("a", "b", "c", "d"), covers)
    }

    @Test
    fun `songs without a cover are skipped`() {
        assertEquals(listOf("a"), folder(null, "a", null).collageCovers())
        assertEquals(emptyList<String>(), folder(null, null).collageCovers())
    }
}
