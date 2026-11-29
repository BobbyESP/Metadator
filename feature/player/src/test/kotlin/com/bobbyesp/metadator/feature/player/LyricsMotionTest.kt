/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player

import com.bobbyesp.metadator.lyrics.api.TimedLine
import com.bobbyesp.metadator.lyrics.api.TimedWord
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsMotionTest {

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

        // Intro interlude is slot 0, Line A is slot 1, break interlude is slot 2, Line B is slot 3.
        assertEquals(0, slots.activeSlotIndexAt(0L))
        assertEquals(0, slots.activeSlotIndexAt(5_000L - LINE_LEAD_IN_MS - 1L))
        // Within LINE_LEAD_IN_MS of Line A, focus anticipates Line A so it sharpens on the beat.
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

        // Outside the lead-in window, stays on line 0.
        assertEquals(0, slots.activeSlotIndexAt(4_000L - LINE_LEAD_IN_MS - 1L))
        // Inside the lead-in window after holding >= MIN_LINE_HOLD_MS, anticipates line 1.
        assertEquals(1, slots.activeSlotIndexAt(4_000L - LINE_LEAD_IN_MS))
        assertEquals(1, slots.activeSlotIndexAt(4_000L))
        // Short ad-lib has only held 200 ms (< MIN_LINE_HOLD_MS), so line 2 must not cut it short.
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

        // Within LINE_LEAD_IN_MS of line 1, but the final word is still singing until 3_950 ms.
        assertEquals(0, slots.activeSlotIndexAt(3_900L))
        assertEquals(0, slots.activeSlotIndexAt(3_949L))
        // The moment the final word finishes inside the lead-in window, focus anticipates line 1.
        assertEquals(1, slots.activeSlotIndexAt(3_950L))
    }

    @Test
    fun `signed optical blur recedes faster above active, deepens with edgeFactor, and clears when browsing`() {
        // Active line is always razor sharp, even near a viewport edge.
        assertEquals(0f, lyricBlurDp(signedDistance = 0, following = true), 0.001f)
        assertEquals(0f, lyricBlurDp(signedDistance = 0, following = true, edgeFactor = 1f), 0.001f)

        val past1 = lyricBlurDp(signedDistance = -1, following = true)
        val past2 = lyricBlurDp(signedDistance = -2, following = true)
        val past3 = lyricBlurDp(signedDistance = -3, following = true)
        val past5 = lyricBlurDp(signedDistance = -5, following = true)

        val next1 = lyricBlurDp(signedDistance = 1, following = true)
        val next2 = lyricBlurDp(signedDistance = 2, following = true)
        val next3 = lyricBlurDp(signedDistance = 3, following = true)
        val next4 = lyricBlurDp(signedDistance = 4, following = true)
        val next6 = lyricBlurDp(signedDistance = 6, following = true)

        // Progressive steps in both directions, saturating cleanly.
        assertTrue(past1 > 0f && past2 > past1 && past3 > past2)
        assertEquals(past3, past5, 0.001f)
        assertTrue(next1 > 0f && next2 > next1 && next3 > next2 && next4 > next3)
        assertEquals(next4, next6, 0.001f)

        // Past lines blur noticeably more than upcoming lines at the same absolute distance.
        assertTrue(past1 > next1)
        assertTrue(past2 > next2)
        assertTrue(past3 > next3)

        // Edge optical blur deepens smoothly and clamps to MAX_LYRIC_BLUR_DP.
        val next1MidEdge = lyricBlurDp(signedDistance = 1, following = true, edgeFactor = 0.5f)
        val next1FullEdge = lyricBlurDp(signedDistance = 1, following = true, edgeFactor = 1f)
        assertTrue(next1MidEdge > next1)
        assertTrue(next1FullEdge > next1MidEdge)
        assertEquals(
            MAX_LYRIC_BLUR_DP,
            lyricBlurDp(signedDistance = -3, following = true, edgeFactor = 1f),
            0.001f,
        )

        // Manual scrolling sharpens every line immediately regardless of distance or edgeFactor.
        assertEquals(
            0f,
            lyricBlurDp(signedDistance = -2, following = false, edgeFactor = 1f),
            0.001f,
        )
        assertEquals(
            0f,
            lyricBlurDp(signedDistance = 4, following = false, edgeFactor = 1f),
            0.001f,
        )
    }

    @Test
    fun `signed resting alpha dims past lines faster than upcoming lines and brightens while browsing`() {
        assertEquals(1f, lyricRestAlpha(signedDistance = 0, following = true), 0.001f)

        val past1 = lyricRestAlpha(signedDistance = -1, following = true)
        val past2 = lyricRestAlpha(signedDistance = -2, following = true)
        val past3 = lyricRestAlpha(signedDistance = -3, following = true)

        val next1 = lyricRestAlpha(signedDistance = 1, following = true)
        val next2 = lyricRestAlpha(signedDistance = 2, following = true)
        val next3 = lyricRestAlpha(signedDistance = 3, following = true)
        val next4 = lyricRestAlpha(signedDistance = 4, following = true)

        assertTrue(past1 < 1f && past2 < past1 && past3 < past2)
        assertTrue(next1 < 1f && next2 < next1 && next3 < next2 && next4 < next3)

        // Past lines dim faster than upcoming lines at the same absolute distance.
        assertTrue(past1 < next1)
        assertTrue(past2 < next2)
        assertTrue(past3 < next3)

        val browsing = lyricRestAlpha(signedDistance = -3, following = false)
        assertTrue(browsing > next1)
    }

    @Test
    fun `smoothBlurDp clears sub-pixel noise without stair-stepping`() {
        assertEquals(0f, smoothBlurDp(-0.5f), 0.001f)
        assertEquals(0f, smoothBlurDp(0f), 0.001f)
        assertEquals(0f, smoothBlurDp(0.07f), 0.001f)
        assertEquals(0.08f, smoothBlurDp(0.08f), 0.001f)
        assertEquals(1.48f, smoothBlurDp(1.48f), 0.001f)
        assertEquals(3.27f, smoothBlurDp(3.27f), 0.001f)
    }

    @Test
    fun `staggerRank starts top-down from departing line forward and mirrors backward`() {
        // Forward: departing line (anchor - 1) leads first so it clears room for the incoming line.
        assertEquals(0, staggerRank(index = 2, anchorIndex = 4, forward = true))
        assertEquals(0, staggerRank(index = 3, anchorIndex = 4, forward = true))
        assertEquals(1, staggerRank(index = 4, anchorIndex = 4, forward = true))
        assertEquals(2, staggerRank(index = 5, anchorIndex = 4, forward = true))
        assertEquals(MAX_STAGGER_STEPS, staggerRank(index = 40, anchorIndex = 4, forward = true))

        // Forward at slot 0 clamps leadIndex cleanly to 0.
        assertEquals(0, staggerRank(index = 0, anchorIndex = 0, forward = true))
        assertEquals(1, staggerRank(index = 1, anchorIndex = 0, forward = true))

        // Backward: departing line below (anchor + 1) leads first; earlier lines cascade upward.
        assertEquals(0, staggerRank(index = 6, anchorIndex = 4, forward = false))
        assertEquals(0, staggerRank(index = 5, anchorIndex = 4, forward = false))
        assertEquals(1, staggerRank(index = 4, anchorIndex = 4, forward = false))
        assertEquals(2, staggerRank(index = 3, anchorIndex = 4, forward = false))
        assertEquals(MAX_STAGGER_STEPS, staggerRank(index = 0, anchorIndex = 20, forward = false))
    }

    @Test
    fun `staggerDelaySec is strictly increasing, sub-linear, and capped under 150 ms`() {
        assertEquals(0f, staggerDelaySec(0), 0.0001f)
        var prev = 0f
        var prevDelta = Float.MAX_VALUE
        for (rank in 1..MAX_STAGGER_STEPS) {
            val current = staggerDelaySec(rank)
            val delta = current - prev
            assertTrue("Expected rank $rank delay ($current) > previous ($prev)", current > prev)
            assertTrue(
                "Expected sub-linear delta at rank $rank ($delta) < previous ($prevDelta)",
                delta < prevDelta,
            )
            prev = current
            prevDelta = delta
        }
        assertTrue(staggerDelaySec(MAX_STAGGER_STEPS) <= 0.15f)
        assertEquals(
            staggerDelaySec(MAX_STAGGER_STEPS),
            staggerDelaySec(MAX_STAGGER_STEPS + 5),
            0.0001f,
        )
    }

    @Test
    fun `wave coordinator is critically damped, cascades from departing line, and settles swiftly`() {
        val wave = LyricWaveCoordinator()
        assertFalse(wave.isActive)
        assertEquals(0f, wave.offsetFor(3), 0.001f)

        wave.trigger(visibleRange = 1..6, anchorIndex = 3, deltaY = 96f, forward = true)
        assertTrue(wave.isActive)
        // Frame-0 continuity: every visible slot immediately absorbs +deltaY.
        assertEquals(96f, wave.offsetFor(2), 0.001f)
        assertEquals(96f, wave.offsetFor(3), 0.001f)
        assertEquals(96f, wave.offsetFor(4), 0.001f)

        // After 16 ms, the departing line (anchor - 1 = 2, rank 0) glides first while anchor (rank
        // 1, ~23 ms delay) and trailing lines still wait.
        wave.step(0.016f)
        assertTrue(wave.offsetFor(2) < 96f)
        assertEquals(96f, wave.offsetFor(3), 0.001f)
        assertEquals(96f, wave.offsetFor(4), 0.001f)

        // Track minimum displacement to prove critically damped motion with virtually no overshoot.
        var minLeadOffset = wave.offsetFor(2)
        var minAnchorOffset = wave.offsetFor(3)
        repeat(29) {
            wave.step(0.016f)
            minLeadOffset = minOf(minLeadOffset, wave.offsetFor(2))
            minAnchorOffset = minOf(minAnchorOffset, wave.offsetFor(3))
        }
        // Within ~30 frames at 60 Hz, both departing and anchor lines are visually at rest (< 1.5
        // px)
        // with virtually zero negative overshoot.
        assertTrue("Lead line overshot: $minLeadOffset", minLeadOffset >= -2f)
        assertTrue("Anchor line overshot: $minAnchorOffset", minAnchorOffset >= -2f)
        assertTrue(abs(wave.offsetFor(2)) < 1f)
        assertTrue(abs(wave.offsetFor(3)) < 1.5f)

        // Finishing the remaining staggered trailing slots settles completely and stops the loop.
        repeat(35) { wave.step(0.016f) }
        assertFalse(wave.isActive)
        assertEquals(0f, wave.offsetFor(2), 0.001f)
        assertEquals(0f, wave.offsetFor(3), 0.001f)
        assertEquals(0f, wave.offsetFor(6), 0.001f)

        // Cancel clears immediately.
        wave.trigger(visibleRange = 1..4, anchorIndex = 2, deltaY = 60f, forward = true)
        wave.cancel()
        assertFalse(wave.isActive)
        assertEquals(0f, wave.offsetFor(2), 0.001f)
    }

    @Test
    fun `rapid back-to-back triggers never freeze an already-moving spring or stall waiting ones`() {
        val wave = LyricWaveCoordinator()
        wave.trigger(visibleRange = 1..6, anchorIndex = 3, deltaY = 96f, forward = true)

        // Advance 48 ms: slot 3 (rank 1, ~23 ms) is actively moving; slot 5 (rank 3, ~65.5 ms) is
        // still waiting with ~17.5 ms left.
        repeat(3) { wave.step(0.016f) }
        val movingBefore = wave.offsetFor(3)
        assertTrue(movingBefore < 96f)
        assertEquals(96f, wave.offsetFor(5), 0.001f)

        // Second trigger assigns slot 3 a positive rank (rank 3 when anchor shifts back to 1), yet
        // because slot 3 is already moving its delay must NOT reset—it keeps progressing on the
        // very next step without freezing.
        wave.trigger(visibleRange = 1..6, anchorIndex = 1, deltaY = 80f, forward = true)
        val afterSecondTrigger = wave.offsetFor(3)
        assertEquals(movingBefore + 80f, afterSecondTrigger, 0.001f)

        wave.step(0.016f)
        assertTrue(
            "Already-moving spring froze on second trigger",
            wave.offsetFor(3) < afterSecondTrigger,
        )

        // Waiting slot 5 kept its shorter remaining delay (~17.5 ms) rather than resetting to rank
        // 5 (~102 ms), so after one more 16 ms frame (32 ms total since trigger) it has moved.
        wave.step(0.016f)
        assertTrue("Waiting spring was pushed back by second trigger", wave.offsetFor(5) < 176f)
    }

    @Test
    fun `stepFrame advances on the very first vsync without warmup lag`() {
        val wave = LyricWaveCoordinator()
        wave.trigger(visibleRange = 1..4, anchorIndex = 3, deltaY = 96f, forward = true)

        assertTrue(wave.stepFrame(1_000_000_000L))
        // Lead slot (anchor - 1 = 2) moved on frame 1 rather than sitting idle for a warmup frame.
        val afterFrame1 = wave.offsetFor(2)
        assertTrue(afterFrame1 < 96f)

        assertTrue(wave.stepFrame(1_016_666_667L))
        assertTrue(wave.offsetFor(2) < afterFrame1)
    }

    @Test
    fun `wave coordinator stays stable and consistent across 60, 90, and 120 Hz`() {
        fun sampleAfter(hz: Int, tenthsOfSec: Int): Pair<Float, Boolean> {
            val wave = LyricWaveCoordinator()
            wave.trigger(visibleRange = 0..4, anchorIndex = 2, deltaY = 96f, forward = true)
            val stepSec = 1f / hz
            val steps = (hz * tenthsOfSec) / 10
            repeat(steps) { wave.step(stepSec) }
            return wave.offsetFor(2) to wave.isActive
        }

        val (mid60, _) = sampleAfter(hz = 60, tenthsOfSec = 2)
        val (mid90, _) = sampleAfter(hz = 90, tenthsOfSec = 2)
        val (mid120, _) = sampleAfter(hz = 120, tenthsOfSec = 2)
        assertTrue(abs(mid60 - mid120) < 1f)
        assertTrue(abs(mid90 - mid120) < 1f)

        assertFalse(sampleAfter(hz = 60, tenthsOfSec = 10).second)
        assertFalse(sampleAfter(hz = 90, tenthsOfSec = 10).second)
        assertFalse(sampleAfter(hz = 120, tenthsOfSec = 10).second)
    }

    @Test
    fun `wordGlowAt rises continuously from zero and settles gently onto a warm trail`() {
        val held = TimedWord(startMs = 1_000L, endMs = 2_000L, start = 0, end = 5)
        val quick = TimedWord(startMs = 1_000L, endMs = 1_200L, start = 0, end = 3)

        // Continuous onset at startMs with zero step discontinuity.
        assertEquals(0f, held.wordGlowAt(999L), 0.001f)
        assertEquals(0f, held.wordGlowAt(1_000L), 0.001f)
        assertTrue(held.wordGlowAt(1_045L) in 0.5f..0.7f)
        // Reaches full strength swiftly within the 180 ms attack window.
        assertEquals(1f, held.wordGlowAt(1_180L), 0.001f)
        // Held note glows stronger than a quick passing word.
        assertTrue(held.wordGlowAt(1_180L) > quick.wordGlowAt(1_180L))
        assertEquals(0.62f, quick.wordGlowAt(1_180L), 0.001f)
        // Smoothstep settle after end onto SUNG_WORD_GLOW_TRAIL so light never dips dark.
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
        // Gentle tactile overshoot mid-rise, then rests at 1.0 until the syllable finishes.
        assertTrue(word.wordRiseAt(1_220L) > 1f)
        assertEquals(1f, word.wordRiseAt(1_600L), 0.001f)

        // Softly settles after endMs toward WORD_REST_RISE so active syllables stand out as a wave.
        val midSettle = word.wordRiseAt(1_760L)
        assertTrue(midSettle in WORD_REST_RISE..1f)
        assertTrue(midSettle < 1f && midSettle > WORD_REST_RISE)
        assertEquals(WORD_REST_RISE, word.wordRiseAt(1_920L), 0.001f)
        assertEquals(WORD_REST_RISE, word.wordRiseAt(2_500L), 0.001f)

        // Short word transitions continuously across endMs with zero snap.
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
