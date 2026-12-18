/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics.editor

import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.LyricsType
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsOutputFormatTest {
    @Test
    fun `timed lyrics open in their own format and the rest in the preferred one`() {
        assertEquals(
            LyricsFormat.StandardLrc,
            LyricsOutputFormat.onOpen("[00:01.00]Hi", LyricsFormat.Ttml),
        )
        assertEquals(LyricsFormat.Ttml, LyricsOutputFormat.onOpen("Just text", LyricsFormat.Ttml))
        assertEquals(
            LyricsFormat.Lyricsfile,
            LyricsOutputFormat.onOpen("", LyricsFormat.Lyricsfile),
        )
    }

    @Test
    fun `a type change moves to a format that holds it`() {
        val format = LyricsOutputFormat::afterTypeChange
        assertEquals(LyricsFormat.Plain, format(LyricsType.Plain, LyricsFormat.Ttml))
        assertEquals(
            LyricsFormat.StandardLrc,
            format(LyricsType.LineSynced, LyricsFormat.EnhancedLrc),
        )
        assertEquals(LyricsFormat.StandardLrc, format(LyricsType.LineSynced, LyricsFormat.Plain))
        assertEquals(LyricsFormat.Ttml, format(LyricsType.LineSynced, LyricsFormat.Ttml))
        assertEquals(
            LyricsFormat.EnhancedLrc,
            format(LyricsType.WordSynced, LyricsFormat.StandardLrc),
        )
        assertEquals(
            LyricsFormat.Lyricsfile,
            format(LyricsType.WordSynced, LyricsFormat.Lyricsfile),
        )
    }

    @Test
    fun `imported text keeps the chosen format unless it is plain`() {
        val format = LyricsOutputFormat::afterImport
        assertEquals(LyricsFormat.Plain, format(LyricsFormat.Plain, LyricsFormat.Ttml))
        assertEquals(LyricsFormat.Ttml, format(LyricsFormat.EnhancedLrc, LyricsFormat.Ttml))
        assertEquals(LyricsFormat.EnhancedLrc, format(LyricsFormat.EnhancedLrc, LyricsFormat.Plain))
    }
}
