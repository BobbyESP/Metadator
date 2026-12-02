/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.motion

import com.bobbyesp.metadator.lyrics.api.TimedWord
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WordMotionTest {

    @Test
    fun `wordGlowAt rises continuously from zero and settles gently onto a warm trail`() {
        val held = TimedWord(startMs = 1_000L, endMs = 2_000L, start = 0, end = 5)
        val quick = TimedWord(startMs = 1_000L, endMs = 1_200L, start = 0, end = 3)

        assertEquals(0f, held.wordGlowAt(999L), 0.001f)
        assertEquals(0f, held.wordGlowAt(1_000L), 0.001f)
        assertTrue(held.wordGlowAt(1_045L) in 0.5f..0.7f)
        assertEquals(1f, held.wordGlowAt(1_180L), 0.001f)
        assertTrue(held.wordGlowAt(1_180L) > quick.wordGlowAt(1_180L))
        assertEquals(0.62f, quick.wordGlowAt(1_180L), 0.001f)
        val earlySettle = held.wordGlowAt(2_150L)
        assertTrue(
            "Expected warm lingering glow right after end, got $earlySettle",
            earlySettle > 0.85f,
        )
        val midSettle = held.wordGlowAt(2_340L)
        assertEquals((1f + SUNG_WORD_GLOW_TRAIL) * 0.5f, midSettle, 0.01f)
        assertEquals(SUNG_WORD_GLOW_TRAIL, held.wordGlowAt(2_680L), 0.001f)
        assertEquals(SUNG_WORD_GLOW_TRAIL, held.wordGlowAt(4_000L), 0.001f)
    }

    @Test
    fun `wordRiseAt lifts with gentle overshoot on onset and settles softly after end`() {
        val word = TimedWord(startMs = 1_000L, endMs = 1_600L, start = 0, end = 5)

        assertEquals(0f, word.wordRiseAt(999L), 0.001f)
        assertEquals(0f, word.wordRiseAt(1_000L), 0.001f)
        assertTrue(word.wordRiseAt(1_220L) > 1f)
        assertEquals(1f, word.wordRiseAt(1_600L), 0.001f)

        val midSettle = word.wordRiseAt(1_760L)
        assertTrue(midSettle in WORD_REST_RISE..1f)
        assertTrue(midSettle < 1f && midSettle > WORD_REST_RISE)
        assertEquals(WORD_REST_RISE, word.wordRiseAt(1_920L), 0.001f)
        assertEquals(WORD_REST_RISE, word.wordRiseAt(2_500L), 0.001f)

        val quick = TimedWord(startMs = 1_000L, endMs = 1_120L, start = 0, end = 2)
        val atEnd = quick.wordRiseAt(1_120L)
        val justAfter = quick.wordRiseAt(1_121L)
        assertTrue(abs(justAfter - atEnd) < 0.02f)
        assertEquals(WORD_REST_RISE, quick.wordRiseAt(1_500L), 0.001f)
    }

    @Test
    fun `sweepProgressAt tracks per-word progress continuously from 0 to 1`() {
        val word = TimedWord(startMs = 1_000L, endMs = 1_500L, start = 0, end = 4)
        assertEquals(0f, word.sweepProgressAt(900L), 0.001f)
        assertEquals(0f, word.sweepProgressAt(1_000L), 0.001f)
        assertEquals(0.5f, word.sweepProgressAt(1_250L), 0.001f)
        assertEquals(1f, word.sweepProgressAt(1_500L), 0.001f)
        assertEquals(1f, word.sweepProgressAt(2_000L), 0.001f)
    }
}
