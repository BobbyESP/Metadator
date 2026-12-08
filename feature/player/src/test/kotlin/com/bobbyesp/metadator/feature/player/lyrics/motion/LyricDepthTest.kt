/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.motion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricDepthTest {

    @Test
    fun `signed optical blur recedes faster above active, deepens with edgeFactor, and clears when browsing`() {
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

        assertTrue(past1 > 0f && past2 > past1 && past3 > past2)
        assertEquals(past3, past5, 0.001f)
        assertTrue(next1 > 0f && next2 > next1 && next3 > next2 && next4 > next3)
        assertEquals(next4, next6, 0.001f)

        assertTrue(past1 > next1)
        assertTrue(past2 > next2)
        assertTrue(past3 > next3)

        val next1MidEdge = lyricBlurDp(signedDistance = 1, following = true, edgeFactor = 0.5f)
        val next1FullEdge = lyricBlurDp(signedDistance = 1, following = true, edgeFactor = 1f)
        assertTrue(next1MidEdge > next1)
        assertTrue(next1FullEdge > next1MidEdge)
        assertEquals(
            MAX_LYRIC_BLUR_DP,
            lyricBlurDp(signedDistance = -3, following = true, edgeFactor = 1f),
            0.001f,
        )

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
}
