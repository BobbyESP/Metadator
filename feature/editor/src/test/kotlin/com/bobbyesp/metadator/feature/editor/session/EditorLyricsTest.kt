/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.session

import com.bobbyesp.metadator.analytics.api.LyricsSearchResult
import com.bobbyesp.metadator.core.domain.editor.TagDraft
import com.bobbyesp.metadator.feature.editor.EditorState
import com.bobbyesp.metadator.feature.editor.TestRef
import com.bobbyesp.metadator.feature.editor.snapshotOf
import com.bobbyesp.metadator.feature.editor.stateOf
import com.bobbyesp.metadator.lyrics.api.Lyrics
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata
import com.bobbyesp.metadator.lyrics.api.LyricsQuery
import com.bobbyesp.metadator.lyrics.api.LyricsResult
import com.bobbyesp.metadator.tags.api.model.TagField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorLyricsTest {
    @Test
    fun `the search asks for the draft's title, first artist, album and length`() {
        val state =
            stateOf(
                "TITLE" to listOf("Song"),
                "ARTIST" to listOf("First", "Second"),
                "ALBUM" to listOf("Album"),
                durationMs = 180_000,
            )

        assertEquals(LyricsQuery("Song", "First", "Album", 180_000), state.lyricsQuery())
    }

    @Test
    fun `an edit counts before the saved value`() {
        val state =
            stateOf(
                "TITLE" to listOf("Old"),
                "ARTIST" to listOf("A"),
                edited = mapOf("TITLE" to listOf("New")),
            )

        assertEquals("New", state.lyricsQuery()?.title)
    }

    @Test
    fun `without a title or an artist there is nothing to search`() {
        assertNull(stateOf("ARTIST" to listOf("A")).lyricsQuery())
        assertNull(stateOf("TITLE" to listOf("T")).lyricsQuery())
        assertNull(stateOf("TITLE" to listOf(" "), "ARTIST" to listOf("A")).lyricsQuery())
        assertNull(EditorState(TestRef).lyricsQuery())
    }

    @Test
    fun `the lyrics editor gets every artist joined, and the length`() {
        val state =
            stateOf(
                "TITLE" to listOf("Song"),
                "ARTIST" to listOf("One", "Two"),
                "ALBUM" to listOf("Album"),
                durationMs = 90_000,
            )

        assertEquals(LyricsMetadata("Song", "One, Two", "Album", 90_000), state.lyricsMetadata())
    }

    @Test
    fun `a song with no tags gets empty metadata`() {
        assertEquals(LyricsMetadata(), EditorState(TestRef).lyricsMetadata())
    }

    @Test
    fun `results are reported as what was found`() {
        fun found(plain: String?, synced: String?) = LyricsResult.Found(Lyrics(plain, synced))

        assertEquals(LyricsSearchResult.Synced, found("a", "[00:01.00]a").reported())
        assertEquals(LyricsSearchResult.Plain, found("a", null).reported())
        assertEquals(LyricsSearchResult.Plain, found("a", " ").reported())
        assertEquals(LyricsSearchResult.Instrumental, found(null, null).reported())
        assertEquals(LyricsSearchResult.NotFound, LyricsResult.NotFound.reported())
        assertEquals(LyricsSearchResult.Offline, LyricsResult.Offline.reported())
    }

    @Test
    fun `edited lyrics replace the draft's and are reported as suggested`() {
        val suggested = mutableListOf<Map<String, List<String>>>()
        val draft = TagDraft(snapshotOf("LYRICS" to listOf("old")))

        val result = draft.withEditedLyrics("[00:01.00]new") { suggested += it }

        assertEquals(listOf("[00:01.00]new"), result.tags[TagField.Lyrics.key])
        assertEquals(listOf(mapOf(TagField.Lyrics.key to listOf("[00:01.00]new"))), suggested)
    }

    @Test
    fun `empty edited lyrics clear the draft's and suggest nothing`() {
        val suggested = mutableListOf<Map<String, List<String>>>()
        val draft = TagDraft(snapshotOf("LYRICS" to listOf("old")))

        val result = draft.withEditedLyrics("  ") { suggested += it }

        assertTrue(result.tags[TagField.Lyrics.key].isNullOrEmpty())
        assertTrue(suggested.isEmpty())
    }
}
