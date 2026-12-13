/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.navigation

import com.bobbyesp.metadator.analytics.api.Source
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LyricsEditorKeyTest {
    @Test
    fun `identity depends on uri and returnToEditor, ignoring analytics source`() {
        val fromPlayer = LyricsEditor("content://1", Source.Player, returnToEditor = false)
        val fromLibrary = LyricsEditor("content://1", Source.Library, returnToEditor = false)
        val fromTagEditor = LyricsEditor("content://1", Source.Editor, returnToEditor = true)

        assertEquals(fromPlayer, fromLibrary)
        assertEquals(fromPlayer.hashCode(), fromLibrary.hashCode())
        assertEquals(fromPlayer.toString(), fromLibrary.toString())
        assertNotEquals(fromPlayer, fromTagEditor)
    }

    @Test
    fun `survives serialization`() {
        val encoded = Json.encodeToString(LyricsEditor("content://1", Source.Editor, true))
        val decoded = Json.decodeFromString<LyricsEditor>(encoded)
        assertEquals("content://1", decoded.uri)
        assertEquals(Source.Editor, decoded.source)
        assertEquals(true, decoded.returnToEditor)
    }
}
