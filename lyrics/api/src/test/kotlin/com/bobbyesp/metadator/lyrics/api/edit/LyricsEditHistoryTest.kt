/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api.edit

import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsEditHistoryTest {
    private val base =
        LyricsDocument(
            lines =
                listOf(
                    LyricLineEntry(1, "A", startMs = 1000, endMs = 1500),
                    LyricLineEntry(2, "B", startMs = 2000, endMs = 2500),
                ),
            type = LyricsType.LineSynced,
        )

    @Test
    fun `undo and redo walk the edits back and forth`() {
        var history = LyricsEditHistory(current = base)
        history = history.apply { LyricsTimingEditor.nudgeLine(it, 0, -1200) }
        history = history.apply {
            LyricsTimingEditor.shiftAllTimestamps(it, 500, fromLineIndex = 1)
        }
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
    fun `an edit that changes nothing adds no step`() {
        val history = LyricsEditHistory(current = base)
        assertSame(history, history.apply { it })
        assertSame(history, history.undo())
    }

    @Test
    fun `the oldest steps are dropped past the limit`() {
        var history = LyricsEditHistory(current = base, maxEntries = 2)
        repeat(3) { history = history.apply { LyricsTimingEditor.nudgeLine(it, 0, 10) } }
        assertEquals(2, history.past.size)
        assertEquals(1010L, history.past.first().lines[0].startMs)
    }
}
