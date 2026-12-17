/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library

import com.bobbyesp.metadator.core.model.TrackCollection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class CollectionPageTest {
    private val abbey =
        TrackCollection.Album("abbey road", "Abbey Road", "The Beatles", 1969, emptyList())
    private val revolver =
        TrackCollection.Album("revolver", "Revolver", "The Beatles", 1966, emptyList())

    @Test
    fun `the page waits while the library is loading`() {
        assertEquals(CollectionPage.Loading, collectionPage(true, listOf(abbey), "abbey road"))
    }

    @Test
    fun `the page waits while the library is loading even if the collection is missing`() {
        assertEquals(CollectionPage.Loading, collectionPage(true, emptyList(), "abbey road"))
    }

    @Test
    fun `the page shows the collection once the library has loaded`() {
        val page = collectionPage(false, listOf(revolver, abbey), "abbey road")

        assertSame(abbey, (page as CollectionPage.Ready).collection)
    }

    @Test
    fun `a collection that no longer exists is reported instead of loading forever`() {
        assertEquals(CollectionPage.Missing, collectionPage(false, listOf(revolver), "abbey road"))
    }

    @Test
    fun `an empty library reports a missing collection`() {
        assertEquals(CollectionPage.Missing, collectionPage(false, emptyList(), "abbey road"))
    }
}
