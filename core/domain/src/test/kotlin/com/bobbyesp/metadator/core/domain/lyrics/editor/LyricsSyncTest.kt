/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics.editor

import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import com.bobbyesp.metadator.lyrics.api.LyricSegment
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsType
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsSyncTest {
    private val lines =
        LyricsDocument(
            lines =
                listOf(
                    LyricLineEntry(1, "One"),
                    LyricLineEntry(2, ""),
                    LyricLineEntry(3, "Two"),
                ),
            type = LyricsType.Plain,
        )

    @Test
    fun `a tap times the line start with the tap offset and moves past empty lines`() {
        val down = LyricsSync.touchDown(lines, SyncCursor(), nowMs = 1_080, tapOffsetMs = 80)!!
        assertEquals(1_000L, down.document.lines[0].startMs)
        assertEquals(LyricsType.LineSynced, down.document.type)
        assertEquals(SyncCursor(0, 0), down.stamped)
        assertEquals(SyncCursor(), down.cursor)

        val up = LyricsSync.touchUp(down.document, down.cursor, 100, 1_500, 80)!!
        assertNull(up.document.lines[0].endMs)
        assertEquals(SyncCursor(2, 0), up.cursor)
        assertFalse(up.finished)
    }

    @Test
    fun `holding the tap also times the end`() {
        val held =
            LyricsSync.touchUp(
                lines,
                SyncCursor(),
                heldMs = LyricsSync.HOLD_END_THRESHOLD_MS,
                nowMs = 2_000,
                tapOffsetMs = 0,
            )!!
        assertEquals(2_000L, held.document.lines[0].endMs)
    }

    @Test
    fun `word taps walk the words of a line, then the next line`() {
        val doc =
            SongLyrics.parseToDocument("[00:01.00]<00:01.00>Hi <00:01.50>there\n[00:03.00]Next")
        assertEquals(LyricsType.WordSynced, doc.type)
        val first = LyricsSync.touchUp(doc, SyncCursor(0, 0), 0, 0, 0)!!
        assertEquals(SyncCursor(0, 1), first.cursor)
        val second = LyricsSync.touchUp(doc, first.cursor, 0, 0, 0)!!
        assertEquals(SyncCursor(1, 0), second.cursor)
        val last = LyricsSync.touchUp(doc, second.cursor, 0, 0, 0)!!
        assertTrue(last.finished)
        assertEquals(second.cursor, last.cursor)
    }

    @Test
    fun `a line without words is split into them before its first word is timed`() {
        val words =
            LyricsDocument(
                lines = listOf(LyricLineEntry(1, "Hi there")),
                type = LyricsType.WordSynced,
            )
        val prepared = LyricsSync.prepareTouchDown(words, SyncCursor())
        assertEquals(2, prepared.lines[0].segments.size)

        val down = LyricsSync.touchDown(prepared, SyncCursor(0, 1), 700, 0)!!
        assertEquals(700L, down.document.lines[0].segments[1].startMs)
        assertEquals(SyncCursor(0, 1), down.stamped)
        assertNull(LyricsSync.touchDown(words, SyncCursor(), 700, 0))
    }

    @Test
    fun `any document that is not word synced is synced line by line`() {
        val plain = LyricsDocument(lines = listOf(LyricLineEntry(1, "Hi there")))
        assertSame(plain, LyricsSync.prepareTouchDown(plain, SyncCursor()))

        val down = LyricsSync.touchDown(plain, SyncCursor(), 700, 0)!!
        assertEquals(700L, down.document.lines[0].startMs)
        assertTrue(down.document.lines[0].segments.isEmpty())
        assertEquals(LyricsType.LineSynced, down.document.type)
    }

    @Test
    fun `setting the end of the last step finishes the sync once`() {
        val doc = SongLyrics.parseToDocument("[00:01.00]A\n[00:02.00]B")
        val cursor = LyricsSync.select(doc, 1)
        assertFalse(LyricsSync.isFinished(doc, cursor))

        val step = LyricsSync.setEndAndAdvance(doc, cursor, 3_000, 0)!!
        assertEquals(3_000L, step.document.lines[1].endMs)
        assertTrue(step.finished)
        assertEquals(SyncCursor(1, 0), step.stamped)
        assertTrue(LyricsSync.isFinished(step.document, step.cursor))
        assertNull(LyricsSync.setEndAndAdvance(step.document, step.cursor, 4_000, 0))
    }

    @Test
    fun `selecting clamps to the lines and words there are`() {
        val doc = SongLyrics.parseToDocument("[00:01.00]<00:01.00>Hi <00:01.50>there")
        assertEquals(SyncCursor(0, 1), LyricsSync.select(doc, 5, 9))
        assertEquals(SyncCursor(0, 0), LyricsSync.select(LyricsDocument(), 3, 2))
    }

    @Test
    fun `a loop spans the line until its end, the next line, or a default span`() {
        val doc = SongLyrics.parseToDocument("[00:01.00]A\n[00:03.00]B")
        assertEquals(1_000L..3_000L, LyricsSync.loopRange(doc, 0))
        assertEquals(
            3_000L..(3_000L + LyricsSync.DEFAULT_LOOP_SPAN_MS),
            LyricsSync.loopRange(doc, 1),
        )
        assertNull(LyricsSync.loopRange(lines, 0))
        assertNull(LyricsSync.loopRange(doc, 7))
    }

    @Test
    fun `canSetEnd and setEndAndAdvance refuse untimed lines or words`() {
        assertFalse(LyricsSync.canSetEnd(lines, SyncCursor(0, 0)))
        assertNull(LyricsSync.setEndAndAdvance(lines, SyncCursor(0, 0), 1_000, 0))

        val words = SongLyrics.parseToDocument("[00:01.00]<00:01.00>Hi there")
        assertTrue(LyricsSync.canSetEnd(words, SyncCursor(0, 0)))
        assertFalse(LyricsSync.canSetEnd(words, SyncCursor(0, 1)))
        assertNull(LyricsSync.setEndAndAdvance(words, SyncCursor(0, 1), 2_000, 0))
    }

    @Test
    fun `previewSegments exposes words before first tap and select clamps against them`() {
        val doc =
            LyricsDocument(
                lines = listOf(LyricLineEntry(1, "Hello world"), LyricLineEntry(2, "   ")),
                type = LyricsType.WordSynced,
            )

        assertEquals(
            listOf("Hello ", "world"),
            LyricsSync.previewSegments(doc.lines[0]).map { it.text },
        )
        assertTrue(LyricsSync.previewSegments(doc.lines[1]).isEmpty())
        assertEquals(SyncCursor(0, 1), LyricsSync.select(doc, 0, 5))
    }

    @Test
    fun `stepBack walks backward through words, lines, and blank gaps`() {
        val doc =
            LyricsDocument(
                lines =
                    listOf(
                        LyricLineEntry(
                            1,
                            "Hi there",
                            startMs = 1_000L,
                            segments =
                                listOf(
                                    LyricSegment(10, "Hi ", startMs = 1_000L),
                                    LyricSegment(11, "there", startMs = 1_500L),
                                ),
                        ),
                        LyricLineEntry(2, ""),
                        LyricLineEntry(3, "Next", startMs = 3_000L),
                    ),
                type = LyricsType.WordSynced,
            )
        assertEquals(SyncCursor(0, 1), LyricsSync.stepBack(doc, SyncCursor(2, 0)))
        assertEquals(SyncCursor(0, 0), LyricsSync.stepBack(doc, SyncCursor(0, 1)))
        assertEquals(SyncCursor(0, 0), LyricsSync.stepBack(doc, SyncCursor(0, 0)))

        assertEquals(0, LyricsSync.adjacentNonBlankLine(doc, 2, -1))
        assertEquals(2, LyricsSync.adjacentNonBlankLine(doc, 0, 1))
        assertNull(LyricsSync.adjacentNonBlankLine(doc, 0, -1))
    }

    @Test
    fun `playingLineIndex and playingSegmentIndex follow playback position`() {
        val doc =
            SongLyrics.parseToDocument("[00:01.00]<00:01.00>One <00:01.40>two\n[00:03.00]Three")
        assertEquals(-1, LyricsSync.playingLineIndex(doc.lines, 500L))
        assertEquals(0, LyricsSync.playingLineIndex(doc.lines, 1_500L))
        assertEquals(1, LyricsSync.playingLineIndex(doc.lines, 3_200L))

        val segs = doc.lines[0].segments
        assertEquals(0, LyricsSync.playingSegmentIndex(segs, 1_200L))
        assertEquals(1, LyricsSync.playingSegmentIndex(segs, 1_600L))
    }

    @Test
    fun `finished held word or line does not fall back to earlier tap-only item`() {
        val segs =
            listOf(
                LyricSegment(1, "Tap ", startMs = 1_000L, endMs = null),
                LyricSegment(2, "Held", startMs = 2_000L, endMs = 2_800L),
            )
        assertEquals(0, LyricsSync.playingSegmentIndex(segs, 1_500L))
        assertEquals(1, LyricsSync.playingSegmentIndex(segs, 2_400L))
        assertEquals(-1, LyricsSync.playingSegmentIndex(segs, 3_000L))

        val timedLines =
            listOf(
                LyricLineEntry(1, "Tap", startMs = 1_000L, endMs = null),
                LyricLineEntry(2, "Held", startMs = 3_000L, endMs = 4_000L),
            )
        assertEquals(0, LyricsSync.playingLineIndex(timedLines, 2_000L))
        assertEquals(1, LyricsSync.playingLineIndex(timedLines, 3_500L))
        assertEquals(-1, LyricsSync.playingLineIndex(timedLines, 4_200L))
    }

    @Test
    fun `active item follows latest chronological timestamp instead of array index`() {
        val reordered =
            listOf(
                LyricSegment(1, "LaterStart ", startMs = 3_000L, endMs = null),
                LyricSegment(2, "EarlierStale", startMs = 1_000L, endMs = null),
            )
        assertEquals(1, LyricsSync.playingSegmentIndex(reordered, 1_500L))
        assertEquals(0, LyricsSync.playingSegmentIndex(reordered, 3_500L))
    }

    @Test
    fun `lineEndBound clears word highlight past line end, gap, or next line`() {
        val docWithEnd =
            LyricsDocument(
                lines =
                    listOf(
                        LyricLineEntry(
                            1,
                            "One two",
                            startMs = 1_000L,
                            endMs = 2_500L,
                            segments =
                                listOf(
                                    LyricSegment(10, "One ", startMs = 1_000L),
                                    LyricSegment(11, "two", startMs = 1_600L),
                                ),
                        ),
                        LyricLineEntry(2, "Next", startMs = 4_000L),
                    ),
                type = LyricsType.WordSynced,
            )
        val bound1 = LyricsSync.lineEndBound(docWithEnd, 0)
        assertEquals(2_500L, bound1)
        assertEquals(
            1,
            LyricsSync.playingSegmentIndex(docWithEnd.lines[0].segments, 2_000L, bound1),
        )
        assertEquals(
            -1,
            LyricsSync.playingSegmentIndex(docWithEnd.lines[0].segments, 2_500L, bound1),
        )

        val docWithGapAndStale =
            LyricsDocument(
                lines =
                    listOf(
                        LyricLineEntry(
                            1,
                            "Hi",
                            startMs = 3_000L,
                            segments = listOf(LyricSegment(10, "Hi", startMs = 3_200L)),
                        ),
                        LyricLineEntry(2, "", startMs = 4_500L),
                        LyricLineEntry(3, "Stale", startMs = 1_000L),
                        LyricLineEntry(4, "Later", startMs = 5_000L),
                    ),
                type = LyricsType.WordSynced,
            )
        val bound2 = LyricsSync.lineEndBound(docWithGapAndStale, 0)
        assertEquals(4_500L, bound2)
        assertEquals(
            0,
            LyricsSync.playingSegmentIndex(docWithGapAndStale.lines[0].segments, 4_000L, bound2),
        )
        assertEquals(
            -1,
            LyricsSync.playingSegmentIndex(docWithGapAndStale.lines[0].segments, 4_500L, bound2),
        )
    }
}
