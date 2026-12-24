/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.player.media3

import kotlin.random.Random

/**
 * The part of a list of songs that is handed to the player. Media3 keeps several copies of every
 * queued item and sends them all through a Bundle, so queueing a library of hundreds of thousands
 * of songs whole exhausts the heap.
 */
internal class QueueWindow<T> private constructor(val items: List<T>, val startIndex: Int) {
    companion object {
        const val MAX_ITEMS = 5_000

        /** The songs around [startIndex], most of them after it. */
        fun <T> of(items: List<T>, startIndex: Int, limit: Int = MAX_ITEMS): QueueWindow<T> {
            val start = startIndex.coerceIn(items.indices)
            if (items.size <= limit) return QueueWindow(items, start)
            val from = (start - limit / 10).coerceIn(0, items.size - limit)
            return QueueWindow(items.subList(from, from + limit).toList(), start - from)
        }

        /** Songs drawn from all of [items], in their original order, and a random one to start. */
        fun <T> shuffled(
            items: List<T>,
            limit: Int = MAX_ITEMS,
            random: Random = Random,
        ): QueueWindow<T> {
            val drawn =
                if (items.size <= limit) items
                else items.indices.shuffled(random).take(limit).sorted().map(items::get)
            return QueueWindow(drawn, random.nextInt(drawn.size))
        }
    }
}
