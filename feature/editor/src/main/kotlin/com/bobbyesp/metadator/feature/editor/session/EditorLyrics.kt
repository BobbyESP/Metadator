/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.session

import com.bobbyesp.metadator.analytics.api.LyricsSearchResult
import com.bobbyesp.metadator.core.domain.editor.TagDraft
import com.bobbyesp.metadator.core.domain.lyrics.lyricsTagFields
import com.bobbyesp.metadator.feature.editor.EditorState
import com.bobbyesp.metadator.feature.editor.fields.fields
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata
import com.bobbyesp.metadator.lyrics.api.LyricsQuery
import com.bobbyesp.metadator.lyrics.api.LyricsResult
import com.bobbyesp.metadator.tags.api.model.TagField

private val EditorState.durationMs: Long?
    get() = loaded?.audio?.durationMs ?: loaded?.track?.durationMs

/** What the lyrics editor is told about the song, taken from the draft before the saved file. */
internal fun EditorState.lyricsMetadata(): LyricsMetadata =
    LyricsMetadata(
        title = draft?.tags?.first(TagField.Title.key) ?: loaded?.track?.title.orEmpty(),
        artist =
            draft?.tags?.get(TagField.Artist.key)?.joinToString(", ").orEmpty().ifBlank {
                loaded?.track?.artist.orEmpty()
            },
        album = draft?.tags?.first(TagField.Album.key) ?: loaded?.track?.album,
        durationMs = durationMs,
    )

/** The lyrics search for the draft's song, or null when it lacks a title or an artist. */
internal fun EditorState.lyricsQuery(): LyricsQuery? {
    val draft = draft ?: return null
    val title = draft.tags.first(TagField.Title.key).orEmpty()
    val artist = draft.tags[TagField.Artist.key].firstOrNull().orEmpty()
    if (title.isBlank() || artist.isBlank()) return null
    return LyricsQuery(
        title = title,
        artist = artist,
        album = draft.tags.first(TagField.Album.key),
        durationMs = durationMs,
    )
}

internal fun LyricsResult.reported(): LyricsSearchResult =
    when (this) {
        is LyricsResult.Found ->
            when {
                !lyrics.synced.isNullOrBlank() -> LyricsSearchResult.Synced
                lyrics.preferred != null -> LyricsSearchResult.Plain
                else -> LyricsSearchResult.Instrumental
            }

        LyricsResult.NotFound -> LyricsSearchResult.NotFound
        LyricsResult.Offline -> LyricsSearchResult.Offline
        is LyricsResult.Failed -> LyricsSearchResult.Failed
    }

/**
 * Puts the lyrics the lyrics editor produced into the draft, clearing them when it produced none.
 */
internal fun TagDraft.withEditedLyrics(
    formattedLyrics: String,
    onSuggested: (Map<String, List<String>>) -> Unit,
): TagDraft {
    val fields = lyricsTagFields(formattedLyrics)
    if (fields.isEmpty()) return set(TagField.Lyrics.key, emptyList())
    onSuggested(fields)
    return setAll(fields)
}
