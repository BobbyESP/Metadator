/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.navigation

import com.bobbyesp.metadator.core.model.CollectionType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CollectionKeyTest {
    private val preview =
        CollectionPreview(artwork = "content://cover/1", subtitle = "Artist · 2025", songs = 12)

    @Test
    fun `one collection is one destination, whatever preview it was opened with`() {
        val withPreview = Collection(CollectionType.Album, "abbey road", "Abbey Road", preview)
        val without = Collection(CollectionType.Album, "abbey road", "Abbey Road")

        assertEquals(withPreview, without)
        assertEquals(withPreview.hashCode(), without.hashCode())
        // Navigation 3 names an entry's saved state after its key's text.
        assertEquals(withPreview.toString(), without.toString())
        assertNotEquals(withPreview, Collection(CollectionType.Artist, "abbey road", "Abbey Road"))
        assertNotEquals(withPreview, Collection(CollectionType.Album, "revolver", "Revolver"))
    }

    @Test
    fun `the preview survives process death, and may be missing`() {
        val saved =
            Json.encodeToString(
                Collection(CollectionType.Album, "abbey road", "Abbey Road", preview)
            )

        assertEquals(preview, Json.decodeFromString<Collection>(saved).preview)
        assertEquals(
            CollectionPreview(),
            Json.decodeFromString<Collection>(
                    """{"type":"Album","key":"abbey road","title":"Abbey Road"}"""
                )
                .preview,
        )
    }
}
