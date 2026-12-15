/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api.edit

import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import com.bobbyesp.metadator.lyrics.api.LyricSegment
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata
import com.bobbyesp.metadator.lyrics.api.LyricsType
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import com.bobbyesp.metadator.lyrics.api.wordSyncedDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsDocumentEditorTest {
    @Test
    fun `bulk text edit preserves timestamps on matching lines via LCS`() {
        val initial =
            LyricsDocument(
                lines =
                    listOf(
                        LyricLineEntry(1, "First line", startMs = 1000, endMs = 2000),
                        LyricLineEntry(2, "Second line", startMs = 3000, endMs = 4000),
                    ),
                plainText = "First line\nSecond line",
                type = LyricsType.LineSynced,
            )

        val edited =
            LyricsDocumentEditor.replaceFromBulkText(
                initial,
                "First line\nInserted bridge\nSecond line",
            )
        assertEquals(3, edited.lines.size)
        assertEquals(1000L, edited.lines[0].startMs)
        assertNull(edited.lines[1].startMs)
        assertEquals(3000L, edited.lines[2].startMs)
    }

    @Test
    fun `downgrades keep every timing so converting back restores them`() {
        var doc = LyricsDocumentEditor.convertType(wordSyncedDocument, LyricsType.LineSynced)
        assertEquals(wordSyncedDocument.lines, doc.lines)
        doc = LyricsDocumentEditor.convertType(doc, LyricsType.Plain)
        assertEquals(wordSyncedDocument.lines, doc.lines)
        doc = LyricsDocumentEditor.convertType(doc, LyricsType.WordSynced)
        assertEquals(wordSyncedDocument.lines.take(2), doc.lines.take(2))
        assertEquals(5_000L, doc.lines[2].startMs)
        assertEquals(listOf("Third ", "line"), doc.lines[2].segments.map { it.text })

        val plain = LyricsDocumentEditor.convertType(wordSyncedDocument, LyricsType.Plain)
        val back = LyricsDocumentEditor.convertType(plain, LyricsType.WordSynced)
        assertEquals(wordSyncedDocument.lines.take(2), back.lines.take(2))
        assertEquals(LyricsType.WordSynced, back.type)
    }

    @Test
    fun `upgrading to line sync takes a missing line start from its first timed word`() {
        val doc =
            LyricsDocument(
                lines =
                    listOf(
                        LyricLineEntry(
                            1,
                            "Hi there",
                            segments =
                                listOf(LyricSegment(2, "Hi "), LyricSegment(3, "there", 700)),
                        )
                    ),
                type = LyricsType.Plain,
            )
        val line = LyricsDocumentEditor.convertType(doc, LyricsType.LineSynced).lines[0]
        assertEquals(700L, line.startMs)
        assertEquals(2, line.segments.size)
    }

    @Test
    fun `projected drops what the type does not hold`() {
        val asLine = wordSyncedDocument.copy(type = LyricsType.LineSynced).projected()
        assertTrue(asLine.lines.all { it.segments.isEmpty() })
        assertEquals(listOf(1_000L, 3_000L, 5_000L), asLine.lines.map { it.startMs })
        assertEquals(2_000L, asLine.lines[0].endMs)

        val untimedLine =
            LyricsDocument(
                lines =
                    listOf(LyricLineEntry(1, "Hi", segments = listOf(LyricSegment(2, "Hi", 400)))),
                type = LyricsType.LineSynced,
            )
        assertEquals(400L, untimedLine.projected().lines[0].startMs)

        val asPlain = wordSyncedDocument.copy(type = LyricsType.Plain).projected()
        assertTrue(
            asPlain.lines.all { it.startMs == null && it.endMs == null && it.segments.isEmpty() }
        )
        assertEquals(wordSyncedDocument.lines.map { it.text }, asPlain.lines.map { it.text })

        assertEquals(wordSyncedDocument, wordSyncedDocument.projected())
    }

    @Test
    fun `validator and preview judge the projected document`() {
        val untimedLine =
            LyricsDocument(
                lines =
                    listOf(LyricLineEntry(1, "Hi", segments = listOf(LyricSegment(2, "Hi", 400)))),
                type = LyricsType.LineSynced,
            )
        val diags = LyricsValidator.validate(untimedLine, LyricsFormat.StandardLrc)
        assertTrue(diags.none { it is LyricsDiagnostic.UnsyncedLines })
        assertTrue(untimedLine.toSongLyrics() is SongLyrics.Synced)

        val preview = wordSyncedDocument.copy(type = LyricsType.Plain).toSongLyrics()
        assertTrue(preview is SongLyrics.Plain)
    }

    @Test
    fun `editing one line in bulk keeps its id and timing`() {
        val edited =
            LyricsDocumentEditor.replaceFromBulkText(
                wordSyncedDocument,
                "Hello world\nSecond lines\nThird line",
            )
        val line = edited.lines[1]
        assertEquals(4L, line.id)
        assertEquals(3_000L, line.startMs)
        assertEquals(4_000L, line.endMs)
        assertEquals(listOf("Second ", "lines"), line.segments.map { it.text })
        assertEquals(3_000L, line.segments[0].startMs)
        assertNull(line.segments[1].startMs)
        assertEquals(wordSyncedDocument.lines[0], edited.lines[0])
        assertEquals(wordSyncedDocument.lines[2], edited.lines[2])
    }

    @Test
    fun `bulk edits in a line synced document keep timing on edited lines`() {
        val doc = wordSyncedDocument.copy(type = LyricsType.LineSynced)
        val edited =
            LyricsDocumentEditor.replaceFromBulkText(doc, "Hello world!\nSecond line\nThird")
        assertEquals(listOf(1L, 4L, 7L), edited.lines.map { it.id })
        assertEquals(listOf(1_000L, 3_000L, 5_000L), edited.lines.map { it.startMs })
        assertEquals(1_000L, edited.lines[0].segments.first().startMs)
    }

    @Test
    fun `inserting a line in bulk keeps its neighbours and arrives untimed`() {
        val edited =
            LyricsDocumentEditor.replaceFromBulkText(
                wordSyncedDocument,
                "Hello world\nA new line\nSecond line\nThird line",
            )
        assertEquals(4, edited.lines.size)
        assertEquals(wordSyncedDocument.lines[0], edited.lines[0])
        assertNull(edited.lines[1].startMs)
        assertEquals(wordSyncedDocument.lines[1], edited.lines[2])
        assertEquals(wordSyncedDocument.lines[2], edited.lines[3])
    }

    @Test
    fun `replacing a line in bulk with two keeps the timing on the first`() {
        val edited =
            LyricsDocumentEditor.replaceFromBulkText(
                wordSyncedDocument,
                "Hello world\nChanged\nAdded\nThird line",
            )
        assertEquals(listOf(1L, 4L), edited.lines.take(2).map { it.id })
        assertEquals(3_000L, edited.lines[1].startMs)
        assertNull(edited.lines[2].startMs)
        assertEquals(wordSyncedDocument.lines[2], edited.lines[3])
    }

    @Test
    fun `deleting a line in bulk drops only that line`() {
        val edited =
            LyricsDocumentEditor.replaceFromBulkText(wordSyncedDocument, "Hello world\nThird line")
        assertEquals(listOf(wordSyncedDocument.lines[0], wordSyncedDocument.lines[2]), edited.lines)
    }

    @Test
    fun `line edits keep words in a document that was downgraded`() {
        val doc = LyricsDocumentEditor.convertType(wordSyncedDocument, LyricsType.LineSynced)

        val updated = LyricsDocumentEditor.updateLineText(doc, 0, "Hello there")
        assertEquals(1_000L, updated.lines[0].segments[0].startMs)

        val duplicated = LyricsDocumentEditor.duplicateLine(doc, 0)
        assertEquals(listOf("Hello ", "world"), duplicated.lines[1].segments.map { it.text })

        val split = LyricsDocumentEditor.splitLine(doc, 0, cursor = 6)
        assertEquals(1_000L, split.lines[0].segments.single().startMs)
        assertEquals(1_500L, split.lines[1].segments.single().startMs)
        assertEquals(1_500L, split.lines[1].startMs)

        val merged = LyricsDocumentEditor.mergeWithNext(doc, 0)
        assertEquals("Hello world Second line", merged.lines[0].text)
        assertEquals(4, merged.lines[0].segments.size)
        assertEquals(3_500L, merged.lines[0].segments[3].startMs)
    }

    @Test
    fun `an instrumental document still shows its lines`() {
        val doc = wordSyncedDocument.copy(metadata = LyricsMetadata(instrumental = true))
        assertEquals("Hello world\nSecond line\nThird line", doc.linesText())
        assertEquals("", doc.toPlainString())
        assertEquals("Only plain", LyricsDocument(plainText = "Only plain").linesText())
    }

    @Test
    fun `only a coarser type hides timings`() {
        val doc = wordSyncedDocument
        assertTrue(LyricsDocumentEditor.hidesTimings(doc, LyricsType.LineSynced))
        assertTrue(LyricsDocumentEditor.hidesTimings(doc, LyricsType.Plain))
        assertFalse(LyricsDocumentEditor.hidesTimings(doc, LyricsType.WordSynced))
        val lineOnly = doc.copy(type = LyricsType.LineSynced, lines = listOf(doc.lines[2]))
        assertFalse(LyricsDocumentEditor.hidesTimings(lineOnly, LyricsType.WordSynced))
        assertTrue(LyricsDocumentEditor.hidesTimings(lineOnly, LyricsType.Plain))
    }
}
