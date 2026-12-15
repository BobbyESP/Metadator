/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics.editor

import com.bobbyesp.metadator.core.domain.editor.LoadTrackResult
import com.bobbyesp.metadator.core.domain.editor.LoadTrackUseCase
import com.bobbyesp.metadator.core.domain.editor.LoadedTrack
import com.bobbyesp.metadator.core.domain.lyrics.LyricsEditorBridge
import com.bobbyesp.metadator.core.domain.lyrics.toLyricsFormat
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import com.bobbyesp.metadator.tags.api.model.TagField
import kotlinx.coroutines.flow.first

sealed interface OpenLyricsResult {
    /**
     * [baseline] is the lyrics as they are before any edit, [metadata] what is known about the
     * song, and [format] the format they are written back in.
     */
    data class Opened(
        val track: LoadedTrack,
        val baseline: LyricsDocument,
        val metadata: LyricsMetadata,
        val format: LyricsFormat,
    ) : OpenLyricsResult

    data object NotFound : OpenLyricsResult

    data object AccessDenied : OpenLyricsResult

    data object Unsupported : OpenLyricsResult

    data class Failed(val message: String) : OpenLyricsResult
}

/**
 * Opens a song's lyrics in the lyrics editor. Opened from the Tag Editor ([fromEditor]), it takes
 * the Tag Editor's unsaved lyrics and metadata instead of the file's.
 */
class OpenLyricsEditorUseCase(
    private val loadTrack: LoadTrackUseCase,
    private val bridge: LyricsEditorBridge,
    private val settings: SettingsRepository,
) {
    suspend operator fun invoke(ref: ContentRef, fromEditor: Boolean): OpenLyricsResult =
        when (val result = loadTrack(ref)) {
            is LoadTrackResult.Loaded -> {
                val loaded = result.track
                val handoff = if (fromEditor) bridge.consumeEditorDraft(ref) else null
                val text = handoff?.lyricsText ?: loaded.snapshot.tags.first(TagField.Lyrics.key)
                val metadata = handoff?.metadata ?: loaded.lyricsMetadata()
                val preferred = settings.settings.first().preferredLyricsFormat.toLyricsFormat()
                OpenLyricsResult.Opened(
                    track = loaded,
                    baseline = SongLyrics.parseToDocument(text.orEmpty(), metadata),
                    metadata = metadata,
                    format = LyricsOutputFormat.onOpen(text.orEmpty(), preferred),
                )
            }
            LoadTrackResult.NotFound -> OpenLyricsResult.NotFound
            LoadTrackResult.AccessDenied -> OpenLyricsResult.AccessDenied
            LoadTrackResult.Unsupported -> OpenLyricsResult.Unsupported
            is LoadTrackResult.Failed -> OpenLyricsResult.Failed(result.message)
        }

    private fun LoadedTrack.lyricsMetadata(): LyricsMetadata {
        val tags = snapshot.tags
        return LyricsMetadata(
            title =
                tags.first(TagField.Title.key)?.takeIf { it.isNotBlank() }
                    ?: track?.title
                    ?: file?.displayName.orEmpty(),
            artist =
                tags[TagField.Artist.key].firstOrNull().orEmpty().ifBlank {
                    track?.artist.orEmpty()
                },
            album = tags.first(TagField.Album.key) ?: track?.album,
            durationMs = audio?.durationMs?.takeIf { it > 0L } ?: track?.durationMs,
        )
    }
}
