/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics

import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsEditorBridgeTest {
    @Test
    fun `consumes handoff once and emits editor results and save notifications`() = runTest {
        val bridge = LyricsEditorBridge()
        val ref = ContentRef("content://media/42")
        val meta = LyricsMetadata(title = "Title", artist = "Artist")

        bridge.openFromEditor(ref, "Hello", meta)
        val first = bridge.consumeEditorDraft(ref)
        assertEquals("Hello", first?.lyricsText)
        assertEquals(meta, first?.metadata)
        assertNull(bridge.consumeEditorDraft(ref))

        val resultJob = async { bridge.editorResults.first() }
        val savedJob = async { bridge.savedFiles.first() }
        testScheduler.runCurrent()

        bridge.deliverToEditor(ref, "[00:01.00]Hello")
        bridge.notifyFileSaved(ref)

        assertEquals(LyricsEditorResult(ref, "[00:01.00]Hello"), resultJob.await())
        assertEquals(ref, savedJob.await())
        assertEquals("[00:01.00]Hello", bridge.consumeEditorResult(ref))
        assertNull(bridge.consumeEditorResult(ref))
    }
}
