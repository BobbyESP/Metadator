/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api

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
    fun `tap and hold word stamping rolls up line bounds and respects tap offset`() {
        var doc =
            LyricsDocument(
                lines = listOf(LyricLineEntry(1, "Hello world")),
                type = LyricsType.Plain,
            )
        doc = LyricsDocumentEditor.convertType(doc, LyricsType.WordSynced)
        assertEquals(2, doc.lines[0].segments.size)

        doc = LyricsDocumentEditor.stampSegmentStart(doc, 0, 0, rawTimeMs = 1080, tapOffsetMs = 80)
        doc = LyricsDocumentEditor.stampSegmentEnd(doc, 0, 0, rawTimeMs = 1480, tapOffsetMs = 80)
        doc = LyricsDocumentEditor.stampSegmentStart(doc, 0, 1, rawTimeMs = 1580, tapOffsetMs = 80)
        doc = LyricsDocumentEditor.stampSegmentEnd(doc, 0, 1, rawTimeMs = 2280, tapOffsetMs = 80)

        val line = doc.lines[0]
        assertEquals(1000L, line.startMs)
        assertEquals(2200L, line.endMs)
        assertEquals(1000L, line.segments[0].startMs)
        assertEquals(1400L, line.segments[0].endMs)
        assertEquals(1500L, line.segments[1].startMs)
        assertEquals(2200L, line.segments[1].endMs)
    }

    @Test
    fun `nudge, global shift from line, and undo-redo stack behave accurately`() {
        val base =
            LyricsDocument(
                lines =
                    listOf(
                        LyricLineEntry(1, "A", startMs = 1000, endMs = 1500),
                        LyricLineEntry(2, "B", startMs = 2000, endMs = 2500),
                    ),
                type = LyricsType.LineSynced,
            )
        var history = LyricsEditHistory(current = base)
        history = history.apply { LyricsDocumentEditor.nudgeLine(it, 0, -1200) }
        assertEquals(0L, history.current.lines[0].startMs)
        assertEquals(500L, history.current.lines[0].endMs)

        history = history.apply {
            LyricsDocumentEditor.shiftAllTimestamps(it, 500, fromLineIndex = 1)
        }
        assertEquals(0L, history.current.lines[0].startMs)
        assertEquals(2500L, history.current.lines[1].startMs)

        assertTrue(history.canUndo)
        history = history.undo()
        assertEquals(2000L, history.current.lines[1].startMs)
        assertTrue(history.canRedo)
        history = history.redo()
        assertEquals(2500L, history.current.lines[1].startMs)
        assertFalse(history.canRedo)
    }

    @Test
    fun `validator detects unsynced lines, out of order times, and format downgrade`() {
        val doc =
            LyricsDocument(
                metadata = LyricsMetadata(durationMs = 5_000),
                lines =
                    listOf(
                        LyricLineEntry(
                            1,
                            "Late",
                            startMs = 6_000,
                            segments =
                                listOf(LyricSegment(2, "Late", startMs = 6_000, endMs = 5_900)),
                        ),
                        LyricLineEntry(3, "Early", startMs = 2_000),
                        LyricLineEntry(4, "Missing"),
                    ),
                type = LyricsType.WordSynced,
            )

        val diags = LyricsValidator.validate(doc, LyricsFormat.StandardLrc)
        assertTrue(diags.any { it is LyricsDiagnostic.UnsyncedLines })
        assertTrue(diags.any { it is LyricsDiagnostic.OutOfOrderLine })
        assertTrue(diags.any { it is LyricsDiagnostic.InvalidTimeRange })
        assertTrue(diags.any { it is LyricsDiagnostic.ExceedsTrackDuration })
        assertTrue(diags.any { it is LyricsDiagnostic.FormatDowngrade })

        val sorted = LyricsDocumentEditor.sortByTimestamp(doc)
        assertEquals(listOf("Early", "Late", "Missing"), sorted.lines.map { it.text })
    }
}
