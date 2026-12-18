/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.lrclib

import com.bobbyesp.metadator.core.network.isOfflineError
import com.bobbyesp.metadator.core.network.networkCall
import com.bobbyesp.metadator.lyrics.api.LyricsPublisher
import com.bobbyesp.metadator.lyrics.api.PublishLyricsRequest
import com.bobbyesp.metadator.lyrics.api.PublishLyricsResult
import com.bobbyesp.metadator.lyrics.api.PublishProgress
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/**
 * Publishes tracks' Lyricsfile YAML or plain/synced lyrics to LRCLIB using PoW challenge tokens.
 */
class LrcLibPublisher(
    private val client: HttpClient,
    private val solverDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : LyricsPublisher {

    override val displayName: String = "LRCLIB"

    override suspend fun publish(
        request: PublishLyricsRequest,
        onProgress: (PublishProgress) -> Unit,
    ): PublishLyricsResult =
        networkCall(
            onError = {
                if (isOfflineError(it)) PublishLyricsResult.Offline
                else PublishLyricsResult.Failed(it.message ?: it::class.simpleName.orEmpty())
            }
        ) {
            onProgress(PublishProgress.RequestingChallenge)
            val challengeResponse = client.post("$BASE_URL/request-challenge")
            if (challengeResponse.status == HttpStatusCode.TooManyRequests) {
                return@networkCall PublishLyricsResult.RateLimited(
                    challengeResponse.headers[HttpHeaders.RetryAfter]?.toLongOrNull()
                )
            }
            if (!challengeResponse.status.isSuccess()) {
                return@networkCall mapErrorResponse(challengeResponse)
            }
            val challenge = challengeResponse.body<LrcLibChallenge>()

            onProgress(PublishProgress.SolvingChallenge)
            val nonce =
                withContext(solverDispatcher) {
                    LrcLibChallengeSolver.solve(challenge.prefix, challenge.target)
                }

            onProgress(PublishProgress.Uploading)
            val payload =
                if (request.instrumental) {
                    LrcLibPublishBody(
                        trackName = request.trackName,
                        artistName = request.artistName,
                        albumName = request.albumName,
                        duration = request.durationSeconds,
                    )
                } else {
                    LrcLibPublishBody(
                        trackName = request.trackName,
                        artistName = request.artistName,
                        albumName = request.albumName,
                        duration = request.durationSeconds,
                        plainLyrics = request.plainLyrics,
                        syncedLyrics = request.syncedLyrics,
                        lyricsfile = request.lyricsfileYaml,
                    )
                }

            val publishResponse =
                client.post("$BASE_URL/publish") {
                    header(HEADER_PUBLISH_TOKEN, "${challenge.prefix}:$nonce")
                    contentType(ContentType.Application.Json)
                    setBody(payload)
                }
            if (publishResponse.status.isSuccess()) {
                PublishLyricsResult.Published
            } else {
                mapErrorResponse(publishResponse)
            }
        }

    private suspend fun mapErrorResponse(
        response: io.ktor.client.statement.HttpResponse
    ): PublishLyricsResult {
        if (response.status == HttpStatusCode.TooManyRequests) {
            return PublishLyricsResult.RateLimited(
                response.headers[HttpHeaders.RetryAfter]?.toLongOrNull()
            )
        }
        val err = runCatching { response.body<LrcLibErrorBody>() }.getOrNull()
        val msg = err?.message ?: "HTTP ${response.status.value}"
        return if (response.status == HttpStatusCode.BadRequest) {
            PublishLyricsResult.ValidationError(msg)
        } else {
            PublishLyricsResult.Failed(msg)
        }
    }

    private companion object {
        const val BASE_URL = "https://lrclib.net/api"
        const val HEADER_PUBLISH_TOKEN = "X-Publish-Token"
    }
}

@Serializable internal data class LrcLibChallenge(val prefix: String, val target: String)

@Serializable
internal data class LrcLibPublishBody(
    val trackName: String,
    val artistName: String,
    val albumName: String,
    val duration: Long,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null,
    val lyricsfile: String? = null,
)

@Serializable
internal data class LrcLibErrorBody(val message: String? = null, val name: String? = null)
