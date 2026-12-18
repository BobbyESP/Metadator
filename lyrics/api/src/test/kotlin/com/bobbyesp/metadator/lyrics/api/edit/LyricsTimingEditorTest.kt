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
import com.bobbyesp.metadator.lyrics.api.wordSyncedDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTimingEditorTest {
    @Test
    fun `tap and hold word stamping rolls up line bounds and respects tap offset`() {
        var doc =
            LyricsDocument(
                lines = listOf(LyricLineEntry(1, "Hello world")),
                type = LyricsType.Plain,
            )
        doc = LyricsDocumentEditor.convertType(doc, LyricsType.WordSynced)
        assertEquals(2, doc.lines[0].segments.size)

        doc = LyricsTimingEditor.stampSegmentStart(doc, 0, 0, rawTimeMs = 1080, tapOffsetMs = 80)
        doc = LyricsTimingEditor.stampSegmentEnd(doc, 0, 0, rawTimeMs = 1480, tapOffsetMs = 80)
        doc = LyricsTimingEditor.stampSegmentStart(doc, 0, 1, rawTimeMs = 1580, tapOffsetMs = 80)
        doc = LyricsTimingEditor.stampSegmentEnd(doc, 0, 1, rawTimeMs = 2280, tapOffsetMs = 80)

        val line = doc.lines[0]
        assertEquals(1000L, line.startMs)
        assertEquals(2200L, line.endMs)
        assertEquals(1000L, line.segments[0].startMs)
        assertEquals(1400L, line.segments[0].endMs)
        assertEquals(1500L, line.segments[1].startMs)
        assertEquals(2200L, line.segments[1].endMs)
    }

    @Test
    fun `nudge and global shift from a line behave accurately`() {
        var doc =
            LyricsDocument(
                lines =
                    listOf(
                        LyricLineEntry(1, "A", startMs = 1000, endMs = 1500),
                        LyricLineEntry(2, "B", startMs = 2000, endMs = 2500),
                    ),
                type = LyricsType.LineSynced,
            )
        doc = LyricsTimingEditor.nudgeLine(doc, 0, -1200)
        assertEquals(0L, doc.lines[0].startMs)
        assertEquals(500L, doc.lines[0].endMs)

        doc = LyricsTimingEditor.shiftAllTimestamps(doc, 500, fromLineIndex = 1)
        assertEquals(0L, doc.lines[0].startMs)
        assertEquals(2500L, doc.lines[1].startMs)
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

        val sorted = LyricsTimingEditor.sortByTimestamp(doc)
        assertEquals(listOf("Early", "Late", "Missing"), sorted.lines.map { it.text })
    }

    @Test
    fun `clearing a line's word timings keeps the line's own`() {
        val cleared = LyricsTimingEditor.clearLineWordTimings(wordSyncedDocument, 0)
        assertEquals(1_000L, cleared.lines[0].startMs)
        assertTrue(cleared.lines[0].segments.none { it.isTimed })
        assertEquals(wordSyncedDocument.lines[1], cleared.lines[1])
    }
}
