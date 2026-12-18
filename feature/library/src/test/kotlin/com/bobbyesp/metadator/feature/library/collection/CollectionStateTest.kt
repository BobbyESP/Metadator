/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library.collection

import com.bobbyesp.metadator.core.model.CollectionType
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.SortOrder
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackCollection
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.model.TrackSort
import com.bobbyesp.metadator.core.navigation.Collection
import com.bobbyesp.metadator.core.navigation.CollectionPreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class CollectionStateTest {
    private val preview =
        CollectionPreview(artwork = "content://cover", subtitle = "The Beatles · 1969", songs = 17)
    private val key = Collection(CollectionType.Album, "abbey road", "Abbey Road", preview)

    @Test
    fun `header uses preview while loading and splits artist and year cleanly`() {
        val header = collectionHeader(key, view = null)

        assertEquals("Abbey Road", header.title)
        assertEquals("The Beatles", header.subtitle)
        assertEquals(1969, header.year)
        assertEquals(17, header.songs)
        assertEquals("content://cover", header.artwork)
        assertEquals(listOf("content://cover"), header.collageCovers)
    }

    @Test
    fun `header takes over from loaded collection view`() {
        val t1 = track(1, "Come Together", album = "Abbey Road (Remaster)", durationMs = 259_000L)
        val album =
            TrackCollection.Album(
                key = "abbey road",
                title = "Abbey Road (Remaster)",
                artist = "Beatles",
                year = null,
                tracks = listOf(t1),
            )
        val view = buildCollectionView(album, needsAttentionOnly = false, sort = SortOrder())

        val header = collectionHeader(key, view)

        assertEquals("Abbey Road (Remaster)", header.title)
        assertEquals("Beatles", header.subtitle)
        assertNull(header.year)
        assertEquals(1, header.songs)
        assertEquals(259_000L, header.totalDurationMs)
        assertNull(header.artwork)
    }

    @Test
    fun `bare key without preview still preserves title`() {
        val bare = Collection(CollectionType.Artist, "queen", "Queen")

        val header = collectionHeader(bare, view = null)

        assertEquals("Queen", header.title)
        assertNull(header.subtitle)
        assertEquals(0, header.songs)
    }

    @Test
    fun `only albums produce a preview subtitle`() {
        assertNull(TrackCollection.Artist("queen", "Queen", emptyList()).subtitle())
        assertNull(TrackCollection.Folder("music", "Music", emptyList()).subtitle())
        assertEquals(
            "Queen",
            TrackCollection.Album("a", "A", "Queen", null, emptyList()).subtitle(),
        )
        assertEquals(
            "Queen · 1975",
            TrackCollection.Album("a", "A", "Queen", 1975, emptyList()).subtitle(),
        )
    }

    @Test
    fun `collectionPage maps present and null collections`() {
        val album = TrackCollection.Album("a", "A", null, null, emptyList())
        assertSame(album, (collectionPage(album) as CollectionPage.Ready).collection)
        assertEquals(CollectionPage.Missing, collectionPage(null))
    }

    @Test
    fun `multi-disc album splits into ordered disc groups and keeps null-disc tracks last`() {
        val d1t1 = track(1, "Track 1", discNumber = 1, trackNumber = 1)
        val d2t1 = track(2, "Track 2", discNumber = 2, trackNumber = 1)
        val noDisc = track(3, "Bonus", discNumber = null, trackNumber = 3)
        val album = TrackCollection.Album("a", "Double", "Artist", 2020, listOf(d1t1, d2t1, noDisc))

        val view = buildCollectionView(album, needsAttentionOnly = false, sort = SortOrder())

        assertEquals(3, view.discGroups.size)
        assertEquals(1, view.discGroups[0].discNumber)
        assertEquals(listOf(d1t1), view.discGroups[0].tracks)
        assertEquals(2, view.discGroups[1].discNumber)
        assertEquals(listOf(d2t1), view.discGroups[1].tracks)
        assertNull(view.discGroups[2].discNumber)
        assertEquals(listOf(noDisc), view.discGroups[2].tracks)
    }

    @Test
    fun `single-disc album leaves discGroups empty`() {
        val t1 = track(1, "One", discNumber = 1, trackNumber = 1)
        val t2 = track(2, "Two", discNumber = 1, trackNumber = 2)
        val album = TrackCollection.Album("a", "Single", "Artist", 2020, listOf(t1, t2))

        val view = buildCollectionView(album, needsAttentionOnly = false, sort = SortOrder())

        assertEquals(emptyList<CollectionDiscGroup>(), view.discGroups)
    }

    @Test
    fun `artist view groups albums and sorts tracks while folder view carries trimmed path`() {
        val a1 = track(1, "Zebra", album = "Beta", trackNumber = 1, folder = "Music/Mix/")
        val a2 =
            track(
                2,
                "Alpha",
                album = "Alpha",
                artist = null,
                trackNumber = null,
                folder = "Music/Mix/",
            )
        val artist = TrackCollection.Artist("beatles", "Beatles", listOf(a1, a2))

        val artistView =
            buildCollectionView(
                artist,
                needsAttentionOnly = false,
                sort = SortOrder(TrackSort.Title),
            )

        assertEquals(2, artistView.artistAlbums.size)
        assertEquals(2, artistView.header.albumCount)
        assertEquals(1, artistView.needsAttentionCount)
        assertEquals(listOf(a2, a1), artistView.visibleTracks)

        val folder = TrackCollection.Folder("mix", "Mix", listOf(a1, a2))
        val folderView =
            buildCollectionView(
                folder,
                needsAttentionOnly = true,
                sort = SortOrder(TrackSort.Title),
            )
        assertEquals("Music/Mix", folderView.header.subtitle)
        assertEquals(listOf(a2), folderView.visibleTracks)
    }

    @Test
    fun `albumTrackSubtitle omits matching album artist and shows differing artist`() {
        val matching = track(1, "One", artist = "the beatles", durationMs = 185_000L)
        val collab = track(2, "Two", artist = "The Beatles & Billy Preston", durationMs = 210_000L)

        assertEquals("3:05", albumTrackSubtitle(matching, albumArtist = "The Beatles"))
        assertEquals(
            "The Beatles & Billy Preston · 3:30",
            albumTrackSubtitle(collab, albumArtist = "The Beatles"),
        )
    }

    private fun track(
        id: Long,
        title: String,
        artist: String? = "Artist",
        album: String? = "Album",
        trackNumber: Int? = 1,
        discNumber: Int? = 1,
        durationMs: Long = 180_000L,
        folder: String? = "Music/",
    ) =
        Track(
            id = TrackId(id),
            ref = ContentRef("content://media/$id"),
            title = title,
            artist = artist,
            album = album,
            albumArtist = "Artist",
            albumId = 1L,
            durationMs = durationMs,
            trackNumber = trackNumber,
            discNumber = discNumber,
            year = 2020,
            genre = "Rock",
            mimeType = "audio/mpeg",
            sizeBytes = 1024L,
            displayName = "$title.mp3",
            folder = folder,
            dateAddedEpochSeconds = id,
            dateModifiedEpochSeconds = id,
            artworkRef = null,
        )
}
