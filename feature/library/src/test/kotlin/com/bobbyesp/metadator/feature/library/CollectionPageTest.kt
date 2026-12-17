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

    @Test
    fun `a present collection produces a ready page`() {
        val page = collectionPage(abbey)

        assertSame(abbey, (page as CollectionPage.Ready).collection)
    }

    @Test
    fun `a missing collection produces a missing page`() {
        assertEquals(CollectionPage.Missing, collectionPage(null))
    }
}
