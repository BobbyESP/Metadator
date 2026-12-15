/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.lrclib

import com.bobbyesp.metadator.core.network.isOfflineError
import com.bobbyesp.metadator.core.network.networkCall
import com.bobbyesp.metadator.lyrics.api.Lyrics
import com.bobbyesp.metadator.lyrics.api.LyricsProvider
import com.bobbyesp.metadator.lyrics.api.LyricsQuery
import com.bobbyesp.metadator.lyrics.api.LyricsResult
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlin.math.abs
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable

/**
 * Fetches lyrics from LRCLIB. Tries an exact lookup (title, artist, album, duration) first, then
 * falls back to search and picks the result closest in duration (preferring word-synced records).
 */
class LrcLibProvider(private val client: HttpClient) : LyricsProvider {

    override val displayName: String = "LRCLIB"

    override suspend fun find(query: LyricsQuery): LyricsResult =
        networkCall(
            onError = {
                if (isOfflineError(it)) LyricsResult.Offline
                else LyricsResult.Failed(it.message ?: it::class.simpleName.orEmpty())
            }
        ) {
            exactMatch(query)?.let {
                return@networkCall LyricsResult.Found(it)
            }
            searchMatch(query)?.let { LyricsResult.Found(it) } ?: LyricsResult.NotFound
        }

    private suspend fun exactMatch(query: LyricsQuery): Lyrics? {
        val response =
            getWithRetry("$BASE_URL/get") {
                parameter("track_name", query.title)
                parameter("artist_name", query.artist)
                query.album?.takeIf { it.isNotBlank() }?.let { parameter("album_name", it) }
                query.durationMs?.let { parameter("duration", it / 1000) }
            }
        if (response.status == HttpStatusCode.NotFound || !response.status.isSuccess()) return null
        return response.body<LrcLibRecord>().toLyrics()
    }

    private suspend fun searchMatch(query: LyricsQuery): Lyrics? {
        val response =
            getWithRetry("$BASE_URL/search") {
                parameter("track_name", query.title)
                parameter("artist_name", query.artist)
            }
        if (!response.status.isSuccess()) return null
        val records = response.body<List<LrcLibRecord>>().filter { it.toLyrics() != null }
        val target = query.durationMs
        val best =
            if (target == null) {
                records.maxByOrNull { it.qualityScore() }
            } else {
                val withinGap =
                    records
                        .mapNotNull { record ->
                            record.duration?.let { record to abs(it * 1000 - target) }
                        }
                        .filter { (_, gap) -> gap <= MAX_DURATION_GAP_MS }
                withinGap
                    .sortedWith(
                        compareByDescending<Pair<LrcLibRecord, Double>> { (rec, _) ->
                                rec.qualityScore()
                            }
                            .thenBy { (_, gap) -> gap }
                    )
                    .firstOrNull()
                    ?.first ?: records.firstOrNull { it.duration == null }
            }
        return best?.toLyrics()
    }

    private suspend fun getWithRetry(
        url: String,
        block: io.ktor.client.request.HttpRequestBuilder.() -> Unit,
    ): HttpResponse {
        val first = client.get(url, block)
        if (
            first.status != HttpStatusCode.TooManyRequests &&
                first.status != HttpStatusCode.ServiceUnavailable
        ) {
            return first
        }
        val retryAfterSec = first.headers[HttpHeaders.RetryAfter]?.trim()?.toLongOrNull() ?: 1L
        if (retryAfterSec > MAX_RETRY_AFTER_SEC) return first
        val baseMs = retryAfterSec.coerceAtLeast(1L) * 1000L
        val jitterMs = (baseMs * Random.nextDouble(0.0, 0.3)).toLong()
        delay((baseMs + jitterMs).milliseconds)
        return client.get(url, block)
    }

    private companion object {
        const val BASE_URL = "https://lrclib.net/api"
        const val MAX_DURATION_GAP_MS = 5_000
        const val MAX_RETRY_AFTER_SEC = 5L
    }
}

@Serializable
internal data class LrcLibRecord(
    val id: Long? = null,
    val trackName: String? = null,
    val artistName: String? = null,
    val albumName: String? = null,
    val duration: Double? = null,
    val instrumental: Boolean = false,
    val hasWordSync: Boolean = false,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null,
    val lyricsfile: String? = null,
) {
    fun qualityScore(): Int =
        when {
            hasWordSync && !lyricsfile.isNullOrBlank() -> 3
            !syncedLyrics.isNullOrBlank() -> 2
            !plainLyrics.isNullOrBlank() || !lyricsfile.isNullOrBlank() -> 1
            else -> 0
        }

    fun toLyrics(): Lyrics? =
        if (
            plainLyrics.isNullOrBlank() &&
                syncedLyrics.isNullOrBlank() &&
                lyricsfile.isNullOrBlank() &&
                !instrumental
        ) {
            null
        } else {
            Lyrics(
                plain = plainLyrics,
                synced = syncedLyrics,
                lyricsfile = lyricsfile,
                hasWordSync = hasWordSync,
                instrumental = instrumental,
            )
        }
}
