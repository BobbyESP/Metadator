/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.motion

import com.bobbyesp.metadator.lyrics.api.TimedLine
import com.bobbyesp.metadator.lyrics.api.TimedWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTimelineTest {

    @Test
    fun `empty lines produce empty timeline`() {
        assertEquals(emptyList<LyricSlot>(), buildLyricsTimeline(emptyList()))
    }

    @Test
    fun `long intro inserts leading interlude slot`() {
        val lines = listOf(TimedLine(startMs = 6_000L, endMs = 10_000L, text = "First line"))
        val slots = buildLyricsTimeline(lines)

        assertEquals(2, slots.size)
        assertEquals(
            LyricSlot.Interlude(afterLineIndex = -1, startMs = 0L, endMs = 6_000L),
            slots[0],
        )
        assertEquals(LyricSlot.Line(lineIndex = 0, line = lines[0]), slots[1])
    }

    @Test
    fun `short intro does not insert leading interlude`() {
        val lines = listOf(TimedLine(startMs = 1_500L, endMs = 5_000L, text = "First line"))
        val slots = buildLyricsTimeline(lines)

        assertEquals(1, slots.size)
        assertTrue(slots[0] is LyricSlot.Line)
    }

    @Test
    fun `long gap between verses inserts interlude while short gap does not`() {
        val lines =
            listOf(
                TimedLine(startMs = 1_000L, endMs = 4_000L, text = "Verse one"),
                TimedLine(startMs = 5_500L, endMs = 8_000L, text = "Verse two"),
                TimedLine(startMs = 15_000L, endMs = 19_000L, text = "Chorus"),
            )
        val slots = buildLyricsTimeline(lines)

        assertEquals(4, slots.size)
        assertEquals("line:0", slots[0].key)
        assertEquals("line:1", slots[1].key)
        assertEquals(
            LyricSlot.Interlude(afterLineIndex = 1, startMs = 8_000L, endMs = 15_000L),
            slots[2],
        )
        assertEquals("line:2", slots[3].key)
    }

    @Test
    fun `activeSlotIndexAt locates lines and interludes across playback`() {
        val lines =
            listOf(
                TimedLine(startMs = 5_000L, endMs = 9_000L, text = "Line A"),
                TimedLine(startMs = 15_000L, endMs = 19_000L, text = "Line B"),
            )
        val slots = buildLyricsTimeline(lines)

        assertEquals(0, slots.activeSlotIndexAt(0L))
        assertEquals(0, slots.activeSlotIndexAt(5_000L - LINE_LEAD_IN_MS - 1L))
        assertEquals(1, slots.activeSlotIndexAt(5_000L - LINE_LEAD_IN_MS))
        assertEquals(1, slots.activeSlotIndexAt(5_000L))
        assertEquals(1, slots.activeSlotIndexAt(8_999L))
        assertEquals(2, slots.activeSlotIndexAt(9_000L))
        assertEquals(2, slots.activeSlotIndexAt(15_000L - LINE_LEAD_IN_MS - 1L))
        assertEquals(3, slots.activeSlotIndexAt(15_000L - LINE_LEAD_IN_MS))
        assertEquals(3, slots.activeSlotIndexAt(15_000L))
        assertEquals(3, slots.activeSlotIndexAt(60_000L))
    }

    @Test
    fun `activeSlotIndexAt anticipates consecutive standard LRC lines without cutting short lines`() {
        val lines =
            listOf(
                // Standard LRC sets current.endMs == next.startMs.
                TimedLine(startMs = 1_000L, endMs = 4_000L, text = "First LRC line"),
                TimedLine(startMs = 4_000L, endMs = 4_300L, text = "Short ad-lib"),
                TimedLine(startMs = 4_300L, endMs = 8_000L, text = "Third LRC line"),
            )
        val slots = buildLyricsTimeline(lines)

        assertEquals(0, slots.activeSlotIndexAt(4_000L - LINE_LEAD_IN_MS - 1L))
        assertEquals(1, slots.activeSlotIndexAt(4_000L - LINE_LEAD_IN_MS))
        assertEquals(1, slots.activeSlotIndexAt(4_000L))
        assertEquals(1, slots.activeSlotIndexAt(4_200L))
        assertEquals(2, slots.activeSlotIndexAt(4_300L))
    }

    @Test
    fun `activeSlotIndexAt does not cut off unfinished word-by-word syllables during lead-in`() {
        val lines =
            listOf(
                TimedLine(
                    startMs = 1_000L,
                    endMs = 4_000L,
                    text = "Sing loud",
                    words =
                        listOf(
                            TimedWord(startMs = 1_000L, endMs = 2_400L, start = 0, end = 4),
                            TimedWord(startMs = 2_500L, endMs = 3_950L, start = 5, end = 9),
                        ),
                ),
                TimedLine(startMs = 4_000L, endMs = 7_000L, text = "Next line"),
            )
        val slots = buildLyricsTimeline(lines)

        // Inside the lead-in window for line 1, the final word of line 0 is still active until
        // 3_950 ms.
        assertEquals(0, slots.activeSlotIndexAt(3_900L))
        assertEquals(0, slots.activeSlotIndexAt(3_949L))
        // The moment the final word finishes inside the lead-in window, focus anticipates line 1.
        assertEquals(1, slots.activeSlotIndexAt(3_950L))
    }
}
