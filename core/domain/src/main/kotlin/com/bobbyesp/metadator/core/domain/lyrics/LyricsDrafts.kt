/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics

/**
 * Where a search for lyrics keeps what it found until it is saved or left: on disk, not in memory,
 * so that thousands of songs' lyrics cost nothing while the review is open, and the search and the
 * review outlive the process. A session is a journal, read back in the order it was written.
 *
 * Its records hold songs' URIs and lyrics found online: they stay in the app's own cache, and are
 * discarded when the screen is left, or when a session is too old to be returned to.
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

    /** Forgets [session]. Returns at once: the files go in the background. */
    fun discard(session: String)
}

/** A record of [LyricsDrafts]. */
sealed interface LyricsDraft {
    data class Answer(val uri: String, val outcome: String, val hasLyrics: Boolean) : LyricsDraft

    data class Choice(val uri: String?, val chosen: Boolean) : LyricsDraft
}
