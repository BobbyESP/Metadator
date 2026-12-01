/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.navigation

import com.bobbyesp.metadator.analytics.api.Source
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class EditorKeyTest {
    @Test
    fun `one file is one destination, wherever it was opened from`() {
        val fromLibrary = Editor("content://1", Source.Library)
        val fromPlayer = Editor("content://1", Source.Player)

        assertEquals(fromLibrary, fromPlayer)
        assertEquals(fromLibrary.hashCode(), fromPlayer.hashCode())
        // Navigation 3 names an entry's saved state after its key's text.
        assertEquals(fromLibrary.toString(), fromPlayer.toString())
        assertNotEquals(fromLibrary, Editor("content://2", Source.Library))
    }

    @Test
    fun `where it was opened from survives process death, and may be missing`() {
        val saved = Json.encodeToString(Editor("content://1", Source.Album))

        assertEquals(Source.Album, Json.decodeFromString<Editor>(saved).source)
        assertEquals(
            Source.Other,
            Json.decodeFromString<Editor>("""{"uri":"content://1"}""").source,
        )
    }
}
