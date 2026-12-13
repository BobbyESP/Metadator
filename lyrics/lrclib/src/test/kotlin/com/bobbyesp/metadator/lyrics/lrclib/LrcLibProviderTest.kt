/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.lrclib

import com.bobbyesp.metadator.core.network.HttpClientFactory
import com.bobbyesp.metadator.lyrics.api.LyricsQuery
import com.bobbyesp.metadator.lyrics.api.LyricsResult
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcLibProviderTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    @Test
    fun `falls back to search, prefers word-synced records, and captures lyricsfile`() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/get" ->
                    respond(
                        """{"code":404,"name":"TrackNotFound"}""",
                        HttpStatusCode.NotFound,
                        json,
                    )

                "/api/search" ->
                    respond(
                        """[{"id":1,"duration":300.0,"plainLyrics":"far"},
                            {"id":2,"duration":261.0,"plainLyrics":"close","syncedLyrics":"[00:01.00]close","hasWordSync":false},
                            {"id":3,"duration":261.5,"plainLyrics":"close","syncedLyrics":"[00:01.00]close","hasWordSync":true,"lyricsfile":"version: '1.0'\nmetadata:\n  title: Halo\n  artist: Beyoncé\nlines:\n  - text: close\n    start_ms: 1000\n    words:\n      - { text: close, start_ms: 1000 }\n"}]""",
                        HttpStatusCode.OK,
                        json,
                    )

                else -> respond("", HttpStatusCode.NotFound)
            }
        }
        val result =
            LrcLibProvider(HttpClientFactory.create("t", engine))
                .find(LyricsQuery("Halo", "Beyoncé", durationMs = 262_000)) as LyricsResult.Found

        assertEquals("[00:01.00]close", result.lyrics.preferred)
        assertTrue(result.lyrics.hasWordSync)
        assertTrue(result.lyrics.lyricsfile!!.contains("words:"))
    }

    @Test
    fun `honors Retry-After on 429 and succeeds on retry`() = runTest {
        var calls = 0
        val engine = MockEngine { request ->
            calls++
            if (request.url.encodedPath == "/api/get" && calls == 1) {
                respond(
                    """{"message":"Too many requests","statusCode":429}""",
                    HttpStatusCode.TooManyRequests,
                    headersOf(
                        HttpHeaders.ContentType to listOf("application/json"),
                        HttpHeaders.RetryAfter to listOf("1"),
                    ),
                )
            } else if (request.url.encodedPath == "/api/get") {
                respond(
                    """{"id":10,"plainLyrics":"ok","syncedLyrics":"[00:02.00]ok"}""",
                    HttpStatusCode.OK,
                    json,
                )
            } else {
                respond("[]", HttpStatusCode.OK, json)
            }
        }

        val result =
            LrcLibProvider(HttpClientFactory.create("t", engine))
                .find(LyricsQuery("Song", "Artist")) as LyricsResult.Found
        assertEquals("[00:02.00]ok", result.lyrics.synced)
        assertEquals(2, calls)
    }

    @Test
    fun `nothing found is not an error`() = runTest {
        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/api/search") respond("[]", HttpStatusCode.OK, json)
            else respond("{}", HttpStatusCode.NotFound, json)
        }
        assertEquals(
            LyricsResult.NotFound,
            LrcLibProvider(HttpClientFactory.create("t", engine)).find(LyricsQuery("x", "y")),
        )
    }
}
