/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics

import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata
import com.bobbyesp.metadator.lyrics.api.LyricsPublisher
import com.bobbyesp.metadator.lyrics.api.LyricsType
import com.bobbyesp.metadator.lyrics.api.PublishLyricsRequest
import com.bobbyesp.metadator.lyrics.api.PublishLyricsResult
import com.bobbyesp.metadator.lyrics.api.PublishProgress
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PublishLyricsUseCaseTest {
    @Test
    fun `rejects missing required metadata before calling publisher`() = runTest {
        var called = false
        val publisher =
            object : LyricsPublisher {
                override val displayName = "Fake"

                override suspend fun publish(
                    request: PublishLyricsRequest,
                    onProgress: (PublishProgress) -> Unit,
                ): PublishLyricsResult {
                    called = true
                    return PublishLyricsResult.Published
                }
            }
        val useCase = PublishLyricsUseCase(publisher)
        val incomplete = LyricsDocument(metadata = LyricsMetadata(title = "Song", artist = ""))

        val errors = useCase.validate(incomplete)
        assertTrue(errors.contains(PublishValidationError.MissingArtist))
        assertTrue(errors.contains(PublishValidationError.MissingAlbum))
        assertTrue(errors.contains(PublishValidationError.MissingDuration))
        assertTrue(errors.contains(PublishValidationError.EmptyLyrics))

        val res = useCase(incomplete)
        assertTrue(res is PublishLyricsResult.ValidationError)
        assertEquals(false, called)
    }

    @Test
    fun `publishes valid document with Lyricsfile YAML and fallback LRC`() = runTest {
        var captured: PublishLyricsRequest? = null
        val publisher =
            object : LyricsPublisher {
                override val displayName = "Fake"

                override suspend fun publish(
                    request: PublishLyricsRequest,
                    onProgress: (PublishProgress) -> Unit,
                ): PublishLyricsResult {
                    captured = request
                    return PublishLyricsResult.Published
                }
            }
        val doc =
            LyricsDocument(
                metadata = LyricsMetadata("Title", "Artist", "Album", durationMs = 185_000),
                lines = listOf(LyricLineEntry(1, "Hello", startMs = 1_000)),
                plainText = "Hello",
                type = LyricsType.LineSynced,
            )

        val result = PublishLyricsUseCase(publisher)(doc)
        assertEquals(PublishLyricsResult.Published, result)
        val sent = requireNotNull(captured)
        assertEquals(185L, sent.durationSeconds)
        assertTrue(sent.lyricsfileYaml!!.contains("start_ms: 1000"))
        assertEquals("[00:01.00]Hello", sent.syncedLyrics)
        assertEquals("Hello", sent.plainLyrics)
    }
}
