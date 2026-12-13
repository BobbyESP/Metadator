/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics

import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

data class EditorLyricsHandoff(
    val ref: ContentRef,
    val lyricsText: String,
    val metadata: LyricsMetadata,
)

data class LyricsEditorResult(val ref: ContentRef, val formattedLyrics: String)

/**
 * Coordinates lyrics edits between the Tag Editor, the dedicated Lyrics Editor, and the Player
 * without introducing dependencies across `:feature:*` modules.
 */
class LyricsEditorBridge {
    private val pendingHandoffs = ConcurrentHashMap<String, EditorLyricsHandoff>()
    private val pendingResults = ConcurrentHashMap<String, String>()

    private val _editorResults = MutableSharedFlow<LyricsEditorResult>(extraBufferCapacity = 16)
    val editorResults: SharedFlow<LyricsEditorResult> = _editorResults.asSharedFlow()

    private val _savedFiles = MutableSharedFlow<ContentRef>(extraBufferCapacity = 16)
    val savedFiles: SharedFlow<ContentRef> = _savedFiles.asSharedFlow()

    /** Stages the Tag Editor's live (possibly unsaved) lyrics and metadata before navigating. */
    fun openFromEditor(ref: ContentRef, lyricsText: String, metadata: LyricsMetadata) {
        pendingHandoffs[ref.uri] = EditorLyricsHandoff(ref, lyricsText, metadata)
    }

    /** Takes any staged Tag Editor draft for [ref], clearing it once consumed. */
    fun consumeEditorDraft(ref: ContentRef): EditorLyricsHandoff? = pendingHandoffs.remove(ref.uri)

    /** Delivers edited lyrics back to the Tag Editor's draft without writing the file yet. */
    fun deliverToEditor(ref: ContentRef, formattedLyrics: String) {
        pendingResults[ref.uri] = formattedLyrics
        _editorResults.tryEmit(LyricsEditorResult(ref, formattedLyrics))
    }

    /**
     * Takes any pending edited lyrics for [ref] (used if the Tag Editor recreated after process
     * death).
     */
    fun consumeEditorResult(ref: ContentRef): String? = pendingResults.remove(ref.uri)

    /** Notifies listeners (such as the Player) that [ref]'s lyrics tag was saved on disk. */
    fun notifyFileSaved(ref: ContentRef) {
        _savedFiles.tryEmit(ref)
    }
}
