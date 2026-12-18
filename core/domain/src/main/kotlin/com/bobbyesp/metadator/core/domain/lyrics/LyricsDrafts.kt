/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics

import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsOutcome

/**
 * Persists batch lyrics search results on disk until saved or discarded so thousands of songs do
 * not consume memory and an open search or review survives process death. Each session is an
 * append-only journal replayed in order.
 *
 * Stored URIs and fetched lyrics live in the app's cache and are deleted when the screen exits or
 * after the session expires.
 */
interface LyricsDrafts {
    /**
     * Records what the search for the song at [uri] ended in ([LyricsOutcome.code]), and the
     * [lyrics] to write when some were found.
     */
    suspend fun answer(session: String, uri: String, outcome: String, lyrics: String?)

    /** Records that the user ticked or unticked the song at [uri]; every song when null. */
    suspend fun choose(session: String, uri: String?, chosen: Boolean)

    /** Everything recorded in [session], in order, without the lyrics. Empty when there is none. */
    suspend fun read(session: String): List<LyricsDraft>

    /** The lyrics recorded for the song at [uri], read from disk. */
    suspend fun lyrics(session: String, uri: String): String?

    /** Schedules background deletion of [session] and returns immediately. */
    fun discard(session: String)
}

/** A record of [LyricsDrafts]. */
sealed interface LyricsDraft {
    data class Answer(val uri: String, val outcome: String, val hasLyrics: Boolean) : LyricsDraft

    data class Choice(val uri: String?, val chosen: Boolean) : LyricsDraft
}
