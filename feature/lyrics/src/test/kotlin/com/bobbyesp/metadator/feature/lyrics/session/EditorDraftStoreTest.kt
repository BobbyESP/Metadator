/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.session

import androidx.lifecycle.SavedStateHandle
import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import com.bobbyesp.metadator.lyrics.api.LyricSegment
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata
import com.bobbyesp.metadator.lyrics.api.LyricsType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EditorDraftStoreTest {
    private val savedState = SavedStateHandle()
    private val store = EditorDraftStore(savedState)
    private val draft =
        LyricsDocument(
            metadata = LyricsMetadata(title = "Draft", instrumental = true),
            lines =
                listOf(
                    LyricLineEntry(
                        1,
                        "Hi there",
                        startMs = 1_000,
                        segments = listOf(LyricSegment(2, "Hi ", 1_000), LyricSegment(3, "there")),
                    ),
                    LyricLineEntry(4, "Untimed"),
                ),
            type = LyricsType.Plain,
        )

    @Test
    fun `a draft comes back as it was edited, completed with what the song tells`() {
        store.saveDocument(draft)
        val fallback = LyricsMetadata("Song", "Artist", "Album", 180_000L)

        val restored = EditorDraftStore(savedState).restoreDocument(fallback)

        assertEquals(draft.lines, restored?.lines)
        assertEquals(LyricsType.Plain, restored?.type)
        assertEquals(
            LyricsMetadata("Draft", "Artist", "Album", 180_000L, instrumental = true),
            restored?.metadata,
        )
    }

    @Test
    fun `bulk text is kept until cleared`() {
        store.saveBulkText("One\nTwo")
        assertEquals("One\nTwo", EditorDraftStore(savedState).restoreBulkText())

        store.saveDocument(draft)
        store.clear()
        assertNull(store.restoreBulkText())
        assertNull(store.restoreDocument(LyricsMetadata()))
    }

    @Test
    fun `a draft too large for saved state is not kept`() {
        store.saveBulkText("x".repeat(250_001))
        assertNull(store.restoreBulkText())

        val huge = draft.copy(lines = listOf(LyricLineEntry(1, "x".repeat(250_001))))
        store.saveDocument(huge)
        assertNull(store.restoreDocument(LyricsMetadata()))
    }
}
