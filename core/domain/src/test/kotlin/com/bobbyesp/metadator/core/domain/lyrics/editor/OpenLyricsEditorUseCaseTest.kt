/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics.editor

import com.bobbyesp.metadator.core.domain.FakeFileInfo
import com.bobbyesp.metadator.core.domain.FakeLibrary
import com.bobbyesp.metadator.core.domain.FakeSettings
import com.bobbyesp.metadator.core.domain.FakeTagFiles
import com.bobbyesp.metadator.core.domain.editor.LoadTrackUseCase
import com.bobbyesp.metadator.core.domain.lyrics.LyricsEditorBridge
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.PreferredLyricsFormat
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class OpenLyricsEditorUseCaseTest {
    private val ref = ContentRef("content://media/1")
    private val bridge = LyricsEditorBridge()
    private val files =
        FakeTagFiles(
            mapOf(
                ref to
                    TagSnapshot(
                        TagMap.of(
                            "TITLE" to listOf("Title"),
                            "ARTIST" to listOf("Artist"),
                            "LYRICS" to listOf("[00:01.00]From the file"),
                        ),
                        emptyList(),
                    )
            )
        )
    private val open =
        OpenLyricsEditorUseCase(
            LoadTrackUseCase(FakeLibrary(), FakeFileInfo(mapOf(ref to "song.flac")), files),
            bridge,
            FakeSettings(UserSettings(preferredLyricsFormat = PreferredLyricsFormat.Ttml)),
        )

    @Test
    fun `the file's lyrics open in their own format with the song's tags`() = runTest {
        val opened = open(ref, fromEditor = false) as OpenLyricsResult.Opened

        assertEquals("From the file", opened.baseline.lines.single().text)
        assertEquals(LyricsFormat.StandardLrc, opened.format)
        assertEquals("Title", opened.metadata.title)
        assertEquals("Artist", opened.metadata.artist)
        assertEquals(1_000L, opened.metadata.durationMs)
    }

    @Test
    fun `the Tag Editor's unsaved lyrics win over the file's, and only once`() = runTest {
        bridge.openFromEditor(ref, "Draft", LyricsMetadata("Draft title", "Draft artist"))

        val opened = open(ref, fromEditor = true) as OpenLyricsResult.Opened
        assertEquals("Draft", opened.baseline.lines.single().text)
        assertEquals("Draft title", opened.metadata.title)
        assertEquals(LyricsFormat.Ttml, opened.format)
        assertNull(bridge.consumeEditorDraft(ref))
    }

    @Test
    fun `a standalone editor leaves the Tag Editor's lyrics for it`() = runTest {
        bridge.openFromEditor(ref, "Draft", LyricsMetadata())

        open(ref, fromEditor = false)
        assertNotNull(bridge.consumeEditorDraft(ref))
    }

    @Test
    fun `a missing file is reported as such`() = runTest {
        assertEquals(OpenLyricsResult.NotFound, open(ContentRef("content://gone"), false))
    }
}
