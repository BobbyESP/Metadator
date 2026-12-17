/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library

import com.bobbyesp.metadator.core.model.CollectionType
import com.bobbyesp.metadator.core.model.TrackCollection
import com.bobbyesp.metadator.core.navigation.Collection
import com.bobbyesp.metadator.core.navigation.CollectionPreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CollectionHeaderTest {
    private val preview =
        CollectionPreview(artwork = "content://cover", subtitle = "The Beatles · 1969", songs = 17)
    private val key = Collection(CollectionType.Album, "abbey road", "Abbey Road", preview)

    @Test
    fun `the header shows what the library already knew while the songs load`() {
        val header = collectionHeader(key, CollectionPage.Loading)

        assertEquals("Abbey Road", header.title)
        assertEquals("The Beatles · 1969", header.subtitle)
        assertEquals(17, header.songs)
        assertEquals("content://cover", header.artwork)
    }

    @Test
    fun `the header takes over from the loaded collection`() {
        val album =
            TrackCollection.Album(
                "abbey road",
                "Abbey Road (Remaster)",
                "Beatles",
                null,
                emptyList(),
            )

        val header = collectionHeader(key, CollectionPage.Ready(album))

        assertEquals("Abbey Road (Remaster)", header.title)
        assertEquals("Beatles", header.subtitle)
        assertEquals(0, header.songs)
        assertNull(header.artwork)
    }

    @Test
    fun `a page opened without a preview still has its title`() {
        val bare = Collection(CollectionType.Artist, "queen", "Queen")

        val header = collectionHeader(bare, CollectionPage.Missing)

        assertEquals("Queen", header.title)
        assertNull(header.subtitle)
        assertEquals(0, header.songs)
    }

    @Test
    fun `only an album has a subtitle`() {
        assertNull(TrackCollection.Artist("queen", "Queen", emptyList()).subtitle())
        assertNull(TrackCollection.Folder("music", "Music", emptyList()).subtitle())
        assertEquals(
            "Queen",
            TrackCollection.Album("a", "A", "Queen", null, emptyList()).subtitle(),
        )
        assertNull(TrackCollection.Album("a", "A", null, null, emptyList()).subtitle())
    }
}
