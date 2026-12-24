/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.player.media3

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueWindowTest {
    private val songs = (0 until 1_000).toList()

    @Test
    fun `a queue that fits is played whole`() {
        val window = QueueWindow.of(songs, startIndex = 7, limit = 1_000)
        assertEquals(songs, window.items)
        assertEquals(7, window.startIndex)
    }

    @Test
    fun `a longer queue keeps the songs around the first to play`() {
        val window = QueueWindow.of(songs, startIndex = 500, limit = 100)
        assertEquals(100, window.items.size)
        assertEquals(500, window.items[window.startIndex])
        assertEquals((490 until 590).toList(), window.items)
    }

    @Test
    fun `the ends of a longer queue still fill it`() {
        val start = QueueWindow.of(songs, startIndex = 3, limit = 100)
        assertEquals((0 until 100).toList(), start.items)
        assertEquals(3, start.startIndex)

        val end = QueueWindow.of(songs, startIndex = 999, limit = 100)
        assertEquals((900 until 1_000).toList(), end.items)
        assertEquals(99, end.startIndex)
    }

    @Test
    fun `shuffling a longer queue draws from all of it`() {
        val window = QueueWindow.shuffled(songs, limit = 100, random = Random(1))
        assertEquals(100, window.items.distinct().size)
        assertEquals(window.items.sorted(), window.items)
        assertTrue(window.items.any { it >= 500 })
        assertTrue(window.startIndex in window.items.indices)
    }
}
