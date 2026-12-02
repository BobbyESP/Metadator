/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.motion

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricWaveTest {

    @Test
    fun `staggerRank starts top-down from departing line forward and mirrors backward`() {
        assertEquals(0, staggerRank(index = 2, anchorIndex = 4, forward = true))
        assertEquals(0, staggerRank(index = 3, anchorIndex = 4, forward = true))
        assertEquals(1, staggerRank(index = 4, anchorIndex = 4, forward = true))
        assertEquals(2, staggerRank(index = 5, anchorIndex = 4, forward = true))
        assertEquals(MAX_STAGGER_STEPS, staggerRank(index = 40, anchorIndex = 4, forward = true))

        assertEquals(0, staggerRank(index = 0, anchorIndex = 0, forward = true))
        assertEquals(1, staggerRank(index = 1, anchorIndex = 0, forward = true))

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
        assertEquals(96f, wave.offsetFor(2), 0.001f)
        assertEquals(96f, wave.offsetFor(3), 0.001f)
        assertEquals(96f, wave.offsetFor(4), 0.001f)

        wave.step(0.016f)
        assertTrue(wave.offsetFor(2) < 96f)
        assertEquals(96f, wave.offsetFor(3), 0.001f)
        assertEquals(96f, wave.offsetFor(4), 0.001f)

        var minLeadOffset = wave.offsetFor(2)
        var minAnchorOffset = wave.offsetFor(3)
        repeat(29) {
            wave.step(0.016f)
            minLeadOffset = minOf(minLeadOffset, wave.offsetFor(2))
            minAnchorOffset = minOf(minAnchorOffset, wave.offsetFor(3))
        }
        assertTrue("Lead line overshot: $minLeadOffset", minLeadOffset >= -2f)
        assertTrue("Anchor line overshot: $minAnchorOffset", minAnchorOffset >= -2f)
        assertTrue(abs(wave.offsetFor(2)) < 1f)
        assertTrue(abs(wave.offsetFor(3)) < 1.5f)

        repeat(35) { wave.step(0.016f) }
        assertFalse(wave.isActive)
        assertEquals(0f, wave.offsetFor(2), 0.001f)
        assertEquals(0f, wave.offsetFor(3), 0.001f)
        assertEquals(0f, wave.offsetFor(6), 0.001f)

        wave.trigger(visibleRange = 1..4, anchorIndex = 2, deltaY = 60f, forward = true)
        wave.cancel()
        assertFalse(wave.isActive)
        assertEquals(0f, wave.offsetFor(2), 0.001f)
    }

    @Test
    fun `rapid back-to-back triggers never freeze an already-moving spring or stall waiting ones`() {
        val wave = LyricWaveCoordinator()
        wave.trigger(visibleRange = 1..6, anchorIndex = 3, deltaY = 96f, forward = true)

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
}
