/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.following

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsFollowingTest {

    @Test
    fun `a small step moves the visible rows and a few on either side`() {
        assertEquals(
            7..23,
            waveRange(10, 20, consumedPx = 0f, averageItemPx = 100f, lastIndex = 50),
        )
    }

    @Test
    fun `a long jump brings in as many rows as it scrolled past`() {
        assertEquals(
            2..28,
            waveRange(10, 20, consumedPx = 500f, averageItemPx = 100f, lastIndex = 50),
        )
        assertEquals(
            2..28,
            waveRange(10, 20, consumedPx = -500f, averageItemPx = 100f, lastIndex = 50),
        )
    }

    @Test
    fun `the rows brought in are capped`() {
        assertEquals(
            10..40,
            waveRange(20, 30, consumedPx = 5_000f, averageItemPx = 100f, lastIndex = 60),
        )
    }

    @Test
    fun `the range stays inside the list`() {
        assertEquals(0..12, waveRange(1, 9, consumedPx = 0f, averageItemPx = 100f, lastIndex = 12))
    }
}
