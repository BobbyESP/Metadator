/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics.batch

import com.bobbyesp.metadator.core.domain.batch.BatchItem
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.library.api.AudioFileInfo
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.lyrics.api.LyricsQuery
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import com.bobbyesp.metadator.tags.api.TagReadResult
import com.bobbyesp.metadator.tags.api.TagReader
import com.bobbyesp.metadator.tags.api.model.TagField
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Reads tags from selected files to build lookup queries (matching the editor's "Find lyrics"
 * fields of title, first artist, album, and duration) and classify any existing embedded lyrics.
 */
class LoadLyricsTargetsUseCase(
    private val fileInfo: AudioFileInfo,
    private val reader: TagReader,
    private val library: AudioLibrary,
) {
    /**
     * Loads targets in the order of [refs], omitting unreadable files and reporting completed file
     * counts to [onRead].
     */
    suspend operator fun invoke(
        refs: List<ContentRef>,
        onRead: (Int) -> Unit = {},
    ): List<LyricsTarget> = coroutineScope {
        val gate = Semaphore(PARALLEL_READS)
        val read = AtomicInteger()
        refs
            .map { ref ->
                async { gate.withPermit { target(ref) }.also { onRead(read.incrementAndGet()) } }
            }
            .awaitAll()
            .filterNotNull()
    }

    private suspend fun target(ref: ContentRef): LyricsTarget? {
        val snapshot =
            (reader.read(ref, includePictures = false) as? TagReadResult.Success)?.snapshot
        snapshot ?: return null
        val track = library.findByRef(ref)
        val name = fileInfo.describe(ref)?.displayName ?: ref.uri.substringAfterLast('/')
        val tags = snapshot.tags
        val title = tags.first(TagField.Title.key).orEmpty()
        val artist = tags.first(TagField.Artist.key).orEmpty()
        val query =
            if (title.isBlank() || artist.isBlank()) null
            else
                LyricsQuery(
                    title = title,
                    artist = artist,
                    album = tags.first(TagField.Album.key),
                    durationMs = reader.readAudioProperties(ref)?.durationMs,
                )
        val existingText = tags.first(TagField.Lyrics.key)
        return LyricsTarget(
            item = BatchItem(ref, name),
            title = title.ifBlank { name.substringBeforeLast('.') },
            artist = artist.ifBlank { null },
            query = query,
            existing = existingLyrics(existingText),
            album = tags.first(TagField.Album.key) ?: track?.album,
            artwork = track?.artworkRef,
            existingDigest = existingText?.takeIf { it.isNotBlank() }?.let(::lyricsDigest),
        )
    }

    private fun existingLyrics(text: String?): ExistingLyrics =
        when (text?.let(SongLyrics::parse)) {
            null -> ExistingLyrics.None
            is SongLyrics.Plain -> ExistingLyrics.Plain
            is SongLyrics.Synced -> ExistingLyrics.Synced
        }

    private companion object {
        const val PARALLEL_READS = 4
    }
}
