/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.library.mediastore

import com.bobbyesp.metadator.core.model.Track

/**
 * Builds a list of songs that reuses the instances of [previous], the list it replaces. The screens
 * still show [previous] while the next one is read, so a second copy of every song would double
 * what a large library takes on the heap each time a file is saved.
 *
 * Songs are matched in a single pass, so both lists must be in ascending id order. A song out of
 * order is listed correctly but not reused.
 */
internal class TrackListBuilder(private val previous: List<Track>, expectedSize: Int) {
    private val tracks = ArrayList<Track>(expectedSize.coerceAtLeast(0))
    private var position = 0
    private var reused = 0

    fun add(track: Track) {
        while (position < previous.size && previous[position].id.value < track.id.value) position++
        val known = previous.getOrNull(position)
        if (known == track) {
            reused++
            tracks.add(known)
        } else {
            tracks.add(track)
        }
    }

    /** The songs added, or [previous] itself when they are exactly the same ones. */
    fun build(): List<Track> =
        if (reused == tracks.size && reused == previous.size) previous else tracks
}
