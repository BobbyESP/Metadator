/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics

import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsPublisher
import com.bobbyesp.metadator.lyrics.api.LyricsType
import com.bobbyesp.metadator.lyrics.api.PublishLyricsRequest
import com.bobbyesp.metadator.lyrics.api.PublishLyricsResult
import com.bobbyesp.metadator.lyrics.api.PublishProgress
import com.bobbyesp.metadator.lyrics.api.format.Lyricsfile

sealed interface PublishValidationError {
    data object MissingTitle : PublishValidationError

    data object MissingArtist : PublishValidationError

    data object MissingAlbum : PublishValidationError

    data object MissingDuration : PublishValidationError

    data object EmptyLyrics : PublishValidationError
}

/** Validates required LRCLIB metadata, serializes Lyricsfile 1.0 YAML, and publishes it. */
class PublishLyricsUseCase(private val publisher: LyricsPublisher) {

    fun validate(document: LyricsDocument): List<PublishValidationError> = buildList {
        if (document.metadata.title.isBlank()) add(PublishValidationError.MissingTitle)
        if (document.metadata.artist.isBlank()) add(PublishValidationError.MissingArtist)
        if (document.metadata.album.isNullOrBlank()) add(PublishValidationError.MissingAlbum)
        if ((document.metadata.durationMs ?: 0L) < 1_000L) {
            add(PublishValidationError.MissingDuration)
        }
        if (!document.metadata.instrumental && !document.hasContent) {
            add(PublishValidationError.EmptyLyrics)
        }
    }

    suspend operator fun invoke(
        document: LyricsDocument,
        onProgress: (PublishProgress) -> Unit = {},
    ): PublishLyricsResult = publish(document.projected(), onProgress)

    private suspend fun publish(
        document: LyricsDocument,
        onProgress: (PublishProgress) -> Unit,
    ): PublishLyricsResult {
        val errors = validate(document)
        if (errors.isNotEmpty()) {
            return PublishLyricsResult.ValidationError(
                errors.joinToString(", ") { it::class.simpleName.orEmpty() }
            )
        }
        val durationSec = ((document.metadata.durationMs ?: 0L) / 1000L).coerceAtLeast(1L)
        val yaml = Lyricsfile.write(document)
        val plain =
            if (document.metadata.instrumental) null
            else document.toPlainString().takeIf { it.isNotBlank() }
        val synced =
            if (document.metadata.instrumental || document.type == LyricsType.Plain) null
            else
                document
                    .serialize(com.bobbyesp.metadator.lyrics.api.LyricsFormat.StandardLrc)
                    .takeIf { it.isNotBlank() }

        return publisher.publish(
            PublishLyricsRequest(
                trackName = document.metadata.title.trim(),
                artistName = document.metadata.artist.trim(),
                albumName = document.metadata.album.orEmpty().trim(),
                durationSeconds = durationSec,
                lyricsfileYaml = yaml,
                plainLyrics = plain,
                syncedLyrics = synced,
                instrumental = document.metadata.instrumental,
            ),
            onProgress = onProgress,
        )
    }
}
