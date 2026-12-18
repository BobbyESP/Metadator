/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api

/** Finds the lyrics of a song online. */
interface LyricsProvider {
    val displayName: String

    suspend fun find(query: LyricsQuery): LyricsResult
}

data class LyricsQuery(
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long? = null,
)

sealed interface LyricsResult {
    data class Found(val lyrics: Lyrics) : LyricsResult

    data object NotFound : LyricsResult

    data object Offline : LyricsResult

    data class Failed(val message: String) : LyricsResult
}

/** Plain, synced (LRC), and optional Lyricsfile YAML lyrics returned by a provider. */
data class Lyrics(
    val plain: String?,
    val synced: String?,
    val lyricsfile: String? = null,
    val hasWordSync: Boolean = false,
    val instrumental: Boolean = false,
) {
    /** The lyrics text to embed, preferring synced LRC when available. */
    val preferred: String?
        get() = synced?.takeIf { it.isNotBlank() } ?: plain?.takeIf { it.isNotBlank() }
}

/** Publishes a user's synced or plain lyrics to an online database such as LRCLIB. */
interface LyricsPublisher {
    val displayName: String

    suspend fun publish(
        request: PublishLyricsRequest,
        onProgress: (PublishProgress) -> Unit = {},
    ): PublishLyricsResult
}

data class PublishLyricsRequest(
    val trackName: String,
    val artistName: String,
    val albumName: String,
    val durationSeconds: Long,
    val lyricsfileYaml: String? = null,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null,
    val instrumental: Boolean = false,
)

enum class PublishProgress {
    RequestingChallenge,
    SolvingChallenge,
    Uploading,
}

sealed interface PublishLyricsResult {
    data object Published : PublishLyricsResult

    data class ValidationError(val message: String) : PublishLyricsResult

    data class RateLimited(val retryAfterSeconds: Long?) : PublishLyricsResult

    data object Offline : PublishLyricsResult

    data class Failed(val message: String) : PublishLyricsResult
}
