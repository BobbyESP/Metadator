/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.wide

import com.bobbyesp.metadator.core.model.ImmersiveLyricsInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WideGeometryTest {

    private val metrics =
        SongColumnMetrics(
            width = 800,
            height = 1_200,
            topBarHeight = 100,
            textWidth = 600,
            textHeight = 200,
            controlsWidth = 700,
            controlsHeight = 300,
            gap = 40,
            bottomPad = 60,
            verticalBreath = 60,
            maxWidth = 880,
            sideMaxWidth = 720,
            topBarSlide = 40,
            controlsSlide = 80,
        )

    private val slot =
        HeaderSlot(thumbX = 900, thumbY = 20, thumbSize = 88, nameX = 1_012, nameCenterY = 64)

    @Test
    fun `split, the cover takes what the name and the controls leave, centered`() {
        val placed = songColumnPlacement(metrics, ImmersiveLyricsInfo.Side, 0f, null, 0.5f)
        // Available height is 1200 - 100 - 60 = 1040, minus 240 for the name and 340 for controls.
        assertEquals(460, placed.coverSide)
        assertEquals(170, placed.coverX)
        assertEquals(100, placed.coverY)
        assertEquals(placed.coverY + 460 + 40, placed.textY)
        assertEquals(1f, placed.textScale)
    }

    @Test
    fun `every layout starts where split is`() {
        val split = songColumnPlacement(metrics, ImmersiveLyricsInfo.Hidden, 0f, null, 0.5f)
        for (info in ImmersiveLyricsInfo.entries) {
            assertEquals(split, songColumnPlacement(metrics, info, 0f, slot, 0.5f))
        }
    }

    @Test
    fun `beside the lyrics, the cover grows into the middle as the rest goes`() {
        val placed = songColumnPlacement(metrics, ImmersiveLyricsInfo.Side, 1f, null, 0.5f)
        // Capped by sideMaxWidth (720) since 1200 - 2 * 60 - 200 - 40 = 840 fits vertically.
        assertEquals(720, placed.coverSide)
        val group = placed.coverSide + 40 + 200
        assertEquals((1_200 - group) / 2, placed.coverY)
        assertEquals(-40, placed.topBarY)
    }

    @Test
    fun `above the lyrics, the cover and the name end in the header's room`() {
        val placed = songColumnPlacement(metrics, ImmersiveLyricsInfo.Top, 1f, slot, 0.5f)
        assertEquals(slot.thumbX, placed.coverX)
        assertEquals(slot.thumbY, placed.coverY)
        assertEquals(slot.thumbSize, placed.coverSide)
        assertEquals(slot.nameX, placed.textX)
        assertEquals(0.5f, placed.textScale)
        // Scaled to half height (100 px), so the top sits 50 px above the header row center.
        assertEquals(slot.nameCenterY - 50, placed.textY)
    }

    @Test
    fun `above the lyrics, halfway the cover is half its way, bowed toward the top`() {
        val start = songColumnPlacement(metrics, ImmersiveLyricsInfo.Top, 0f, slot, 0.5f)
        val half = songColumnPlacement(metrics, ImmersiveLyricsInfo.Top, 0.5f, slot, 0.5f)
        assertEquals((start.coverSide + slot.thumbSize) / 2, half.coverSide)
        assertTrue(half.coverY < (start.coverY + slot.thumbY) / 2)
        assertEquals(0.75f, half.textScale, 0.0001f)
    }

    @Test
    fun `without a header yet, the top layout stays split`() {
        val split = songColumnPlacement(metrics, ImmersiveLyricsInfo.Hidden, 0f, null, 0.5f)
        val placed = songColumnPlacement(metrics, ImmersiveLyricsInfo.Top, 0.6f, null, 0.5f)
        assertEquals(split.coverX, placed.coverX)
        assertEquals(split.coverSide, placed.coverSide)
        assertEquals(split.textY, placed.textY)
    }

    @Test
    fun `the header's room is at its start, the name after the cover`() {
        val placed =
            headerSlot(
                headerX = 100,
                headerY = 0,
                headerHeight = 120,
                paddingStart = 32,
                paddingVertical = 16,
                thumbSize = 88,
                nameGap = 24,
            )
        assertEquals(HeaderSlot(132, 16, 88, 244, 60), placed)
    }

    @Test
    fun `split, the panes share the width`() {
        val panes = panePlacement(2_000, 40, ImmersiveLyricsInfo.Side, compact = false, p = 0f)
        assertEquals(823, panes.songWidth)
        assertEquals(0, panes.songX)
        assertEquals(2_000 - 40 - 823, panes.sideWidth)
        assertEquals(823 + 40, panes.sideX)
    }

    @Test
    fun `beside the lyrics, the song narrows and the lyrics widen`() {
        val panes = panePlacement(2_000, 40, ImmersiveLyricsInfo.Side, compact = false, p = 1f)
        assertTrue(panes.songWidth < 823)
        assertEquals(2_000 - 40, panes.songWidth + panes.sideWidth)
    }

    @Test
    fun `lyrics alone take the whole width and the song slides away`() {
        val panes = panePlacement(2_000, 40, ImmersiveLyricsInfo.Hidden, compact = false, p = 1f)
        assertEquals(2_000, panes.sideWidth)
        assertEquals(0, panes.sideX)
        assertTrue(panes.songX < 0)
    }

    @Test
    fun `above the lyrics, the song stays where it is`() {
        val panes = panePlacement(2_000, 40, ImmersiveLyricsInfo.Top, compact = false, p = 1f)
        assertEquals(0, panes.songX)
        assertEquals(2_000, panes.sideWidth)
    }
}
