/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api.edit

import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import com.bobbyesp.metadator.lyrics.api.LyricSegment
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsType
import com.bobbyesp.metadator.lyrics.api.wordSyncedDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsSegmentEditorTest {
    private val timedWords =
        LyricsDocument(
            lines =
                listOf(
                    LyricLineEntry(
                        1,
                        "Hello world",
                        startMs = 1_000,
                        segments =
                            listOf(
                                LyricSegment(2, "Hello ", startMs = 1_000),
                                LyricSegment(3, "world", startMs = 2_000),
                            ),
                    )
                ),
            type = LyricsType.WordSynced,
        )

    @Test
    fun `fallback end of a word comes from the next word, the line, then the next line`() {
        val doc = wordSyncedDocument
        assertEquals(1_500L, LyricsSegmentEditor.segmentFallbackEndMs(doc, 0, 0))
        assertEquals(2_000L, LyricsSegmentEditor.segmentFallbackEndMs(doc, 0, 1))
        val noLineEnd =
            doc.copy(
                lines =
                    doc.lines.mapIndexed { i, line ->
                        if (i == 0) line.copy(endMs = null) else line
                    }
            )
        assertEquals(3_000L, LyricsSegmentEditor.segmentFallbackEndMs(noLineEnd, 0, 1))
        val lastUnended = doc.copy(lines = listOf(noLineEnd.lines[0]))
        assertNull(LyricsSegmentEditor.segmentFallbackEndMs(lastUnended, 0, 1))
        assertNull(LyricsSegmentEditor.segmentFallbackEndMs(doc, 9, 0))
    }

    @Test
    fun `splitting a timed word times both syllables`() {
        val segments = LyricsSegmentEditor.splitSegment(timedWords, 0, 0, 2).lines[0].segments

        assertEquals(listOf("He", "llo ", "world"), segments.map { it.text })
        assertEquals(1_400L, segments[0].endMs)
        assertEquals(1_400L, segments[1].startMs)
    }

    @Test
    fun `merging two syllables joins their text and time`() {
        val split = LyricsSegmentEditor.splitSegment(timedWords, 0, 0, 2)
        val merged = LyricsSegmentEditor.mergeSegments(split, 0, 0).lines[0]

        assertEquals("Hello world", merged.text)
        assertEquals(listOf("Hello ", "world"), merged.segments.map { it.text })
        assertEquals(1_000L, merged.segments[0].startMs)
        assertEquals(1_400L, merged.segments[0].endMs)
    }

    @Test
    fun `auto split breaks a word into its syllables and keeps the line text`() {
        val doc =
            LyricsDocument(
                lines =
                    listOf(
                        LyricLineEntry(
                            1,
                            "Beautiful",
                            segments = listOf(LyricSegment(2, "Beautiful", 1_000, 2_000)),
                        )
                    ),
                type = LyricsType.WordSynced,
            )
        val line = LyricsSegmentEditor.autoSplitSegment(doc, 0, 0).lines[0]

        assertEquals("Beautiful", line.text)
        assertTrue(line.segments.size > 1)
        assertEquals(1_000L, line.segments.first().startMs)
        assertEquals(2_000L, line.segments.last().endMs)
    }

    @Test
    fun `nothing changes when there is nothing to split or merge`() {
        val doc = timedWords
        assertSame(doc, LyricsSegmentEditor.autoSplitSegment(doc, 0, 1))
        assertSame(doc, LyricsSegmentEditor.mergeSegments(doc, 0, 1))
        assertSame(doc, LyricsSegmentEditor.splitSegment(doc, 3, 0, 1))
    }

    @Test
    fun `a line without words is split into them once`() {
        val doc =
            LyricsDocument(
                lines = listOf(LyricLineEntry(1, "Hi there")),
                type = LyricsType.WordSynced,
            )
        val tokenized = LyricsSegmentEditor.ensureSegments(doc, 0)

        assertEquals(listOf("Hi ", "there"), tokenized.lines[0].segments.map { it.text })
        assertSame(tokenized, LyricsSegmentEditor.ensureSegments(tokenized, 0))
    }
}
