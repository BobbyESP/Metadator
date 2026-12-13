/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTokenizerTest {
    @Test
    fun `tokenizes English preserving spaces and CJK per character`() {
        var next = 1L
        val en =
            LyricsTokenizer.tokenizeLine("Hello   world!", lineStartMs = 100, lineEndMs = 900) {
                next++
            }
        assertEquals(listOf("Hello   ", "world!"), en.map { it.text })
        assertEquals(100L, en.first().startMs)
        assertEquals(900L, en.last().endMs)
        assertEquals("Hello   world!", en.joinToString("") { it.text })

        val jp = LyricsTokenizer.tokenizeLine("夢ならば", lineStartMs = 500) { next++ }
        assertEquals(listOf("夢", "な", "ら", "ば"), jp.map { it.text })
        assertEquals("夢ならば", jp.joinToString("") { it.text })
    }

    @Test
    fun `splits and merges word segments proportionally`() {
        var next = 10L
        val seg = LyricSegment(id = 1L, text = "beautiful ", startMs = 1000L, endMs = 1900L)
        val (a, b) = LyricsTokenizer.splitSegment(seg, splitAt = 4) { next++ }
        assertEquals("beau", a.text)
        assertEquals("tiful ", b.text)
        assertEquals(1000L, a.startMs)
        assertEquals(1400L, a.endMs)
        assertEquals(1400L, b.startMs)
        assertEquals(1900L, b.endMs)

        val merged = LyricsTokenizer.mergeSegments(a, b)
        assertEquals("beautiful ", merged.text)
        assertEquals(1000L, merged.startMs)
        assertEquals(1900L, merged.endMs)
    }

    @Test
    fun `suggests sensible syllable splits for long words`() {
        val breaks = LyricsTokenizer.suggestSyllableBreaks("tomorrow ")
        assertTrue(breaks.isNotEmpty())
        assertTrue(breaks.all { it in 1 until "tomorrow".length })
    }
}
