/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.session

import androidx.lifecycle.SavedStateHandle
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata

/**
 * Keeps the unsaved lyrics and bulk text in the [SavedStateHandle] so they outlive process death.
 */
internal class EditorDraftStore(private val savedState: SavedStateHandle) {

    fun saveDocument(doc: LyricsDocument) {
        savedState[KEY_DRAFT] = DraftCodec.encode(doc).takeIf { it.length <= MAX_SAVED_CHARS }
    }

    fun saveBulkText(text: String?) {
        savedState[KEY_BULK_DRAFT] = text?.takeIf { it.length <= MAX_SAVED_CHARS }
    }

    /** The saved draft, with what it lacks about the song taken from [fallback]. */
    fun restoreDocument(fallback: LyricsMetadata): LyricsDocument? {
        val doc = savedState.get<String>(KEY_DRAFT)?.let(DraftCodec::decode) ?: return null
        val meta = doc.metadata
        return doc.copy(
            metadata =
                meta.copy(
                    title = meta.title.ifBlank { fallback.title },
                    artist = meta.artist.ifBlank { fallback.artist },
                    album = meta.album ?: fallback.album,
                    durationMs = meta.durationMs ?: fallback.durationMs,
                )
        )
    }

    fun restoreBulkText(): String? = savedState[KEY_BULK_DRAFT]

    fun clear() {
        savedState[KEY_DRAFT] = null
        savedState[KEY_BULK_DRAFT] = null
    }

    private companion object {
        const val KEY_DRAFT = "lyrics_draft"
        const val KEY_BULK_DRAFT = "lyrics_bulk_draft"

        /** Keeps a draft well under Android's 1 MB Binder transaction limit, or not at all. */
        const val MAX_SAVED_CHARS = 250_000
    }
}
