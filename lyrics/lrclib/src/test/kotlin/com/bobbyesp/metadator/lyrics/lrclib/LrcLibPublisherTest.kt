/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.lrclib

import com.bobbyesp.metadator.core.network.HttpClientFactory
import com.bobbyesp.metadator.lyrics.api.PublishLyricsRequest
import com.bobbyesp.metadator.lyrics.api.PublishLyricsResult
import com.bobbyesp.metadator.lyrics.api.PublishProgress
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcLibPublisherTest {
    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")

    @Test
    fun `requests challenge, attaches X-Publish-Token, and publishes lyricsfile`() = runTest {
        val stages = mutableListOf<PublishProgress>()
        var sentToken: String? = null
        var sentBody = ""

        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/request-challenge" ->
                    respond(
                        """{"prefix":"abc","target":"7FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF"}""",
                        HttpStatusCode.OK,
                        jsonHeaders,
                    )

                "/api/publish" -> {
                    sentToken = request.headers["X-Publish-Token"]
                    sentBody = request.body.toByteArray().decodeToString()
                    respond("", HttpStatusCode.Created, jsonHeaders)
                }

                else -> respond("", HttpStatusCode.NotFound)
            }
        }

        val publisher = LrcLibPublisher(HttpClientFactory.create("t", engine))
        val result =
            publisher.publish(
                PublishLyricsRequest(
                    trackName = "Song",
                    artistName = "Artist",
                    albumName = "Album",
                    durationSeconds = 200L,
                    lyricsfileYaml = "version: \"1.0\"",
                )
            ) {
                stages += it
            }

        assertEquals(PublishLyricsResult.Published, result)
        assertEquals(
            listOf(
                PublishProgress.RequestingChallenge,
                PublishProgress.SolvingChallenge,
                PublishProgress.Uploading,
            ),
            stages,
        )
        assertTrue(sentToken!!.startsWith("abc:"))
        assertTrue(sentBody.contains("\"lyricsfile\":\"version: \\\"1.0\\\"\""))
    }

    @Test
    fun `maps 400 validation error cleanly`() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/request-challenge" ->
                    respond(
                        """{"prefix":"p","target":"FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF"}""",
                        HttpStatusCode.OK,
                        jsonHeaders,
                    )
                "/api/publish" ->
                    respond(
                        """{"message":"The provided publish token is incorrect","statusCode":400}""",
                        HttpStatusCode.BadRequest,
                        jsonHeaders,
                    )
                else -> respond("", HttpStatusCode.NotFound)
            }
        }

        val result =
            LrcLibPublisher(HttpClientFactory.create("t", engine))
                .publish(PublishLyricsRequest("T", "A", "Al", 100L, plainLyrics = "hi"))
        assertEquals(
            PublishLyricsResult.ValidationError("The provided publish token is incorrect"),
            result,
        )
    }
}
