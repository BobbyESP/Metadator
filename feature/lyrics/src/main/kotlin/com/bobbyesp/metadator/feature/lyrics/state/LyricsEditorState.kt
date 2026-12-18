/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.state

import com.bobbyesp.metadator.core.domain.editor.LoadedTrack
import com.bobbyesp.metadator.core.domain.lyrics.PublishValidationError
import com.bobbyesp.metadator.core.domain.lyrics.editor.LyricsOutputFormat
import com.bobbyesp.metadator.core.domain.lyrics.editor.LyricsSync
import com.bobbyesp.metadator.core.domain.lyrics.editor.OpenLyricsResult
import com.bobbyesp.metadator.core.domain.lyrics.editor.RenderedLyrics
import com.bobbyesp.metadator.core.domain.lyrics.editor.SyncCursor
import com.bobbyesp.metadator.core.domain.lyrics.editor.SyncStep
import com.bobbyesp.metadator.core.domain.lyrics.toLrcExportOptions
import com.bobbyesp.metadator.core.domain.lyrics.toLyricsFormat
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.LyricsType
import com.bobbyesp.metadator.lyrics.api.PublishProgress
import com.bobbyesp.metadator.lyrics.api.edit.LyricsDiagnostic
import com.bobbyesp.metadator.lyrics.api.edit.LyricsEditHistory
import com.bobbyesp.metadator.lyrics.api.format.LrcExportOptions

enum class LyricsEditorTab {
    Edit,
    Sync,
    Review,
}

enum class EditInputMode {
    Lines,
    Bulk,
}

sealed interface LyricsEditorStatus {
    data object Loading : LyricsEditorStatus

    data object Ready : LyricsEditorStatus

    data object NotFound : LyricsEditorStatus

    data object AccessDenied : LyricsEditorStatus

    data object Unsupported : LyricsEditorStatus

    data class Failed(val message: String) : LyricsEditorStatus
}

/** The lyrics being edited, and the lyrics as they were when opened or last saved. */
data class DocumentState(
    val baseline: LyricsDocument? = null,
    val history: LyricsEditHistory = LyricsEditHistory(),
) {
    val current: LyricsDocument
        get() = history.current
}

data class EditUiState(
    val inputMode: EditInputMode = EditInputMode.Lines,
    val bulkDraft: String? = null,
) {
    val bulkHasSyncedSyntax: Boolean
        get() = bulkDraft != null && LyricsFormat.detect(bulkDraft) != LyricsFormat.Plain
}

/**
 * A tap times a word in a word-synced document and a line in any other, as [LyricsSync] decides.
 */
data class SyncUiState(
    val cursor: SyncCursor = SyncCursor(),
    val loopActiveLine: Boolean = false,
    val tapOffsetMs: Int = 0,
) {
    internal fun touchDown(doc: LyricsDocument, nowMs: Long): SyncStep? =
        LyricsSync.touchDown(doc, cursor, nowMs, tapOffsetMs)

    internal fun touchUp(doc: LyricsDocument, heldMs: Long, nowMs: Long): SyncStep? =
        LyricsSync.touchUp(doc, cursor, heldMs, nowMs, tapOffsetMs)

    internal fun setEndAndAdvance(doc: LyricsDocument, nowMs: Long): SyncStep? =
        LyricsSync.setEndAndAdvance(doc, cursor, nowMs, tapOffsetMs)

    /** The range the preview loops over, or null when looping is off or the line has no time. */
    internal fun loopRange(doc: LyricsDocument): LongRange? =
        if (loopActiveLine) LyricsSync.loopRange(doc, cursor.line) else null
}

/** How the lyrics are written out, and what writing them out gives. */
data class OutputUiState(
    val format: LyricsFormat = LyricsFormat.EnhancedLrc,
    val lrcOptions: LrcExportOptions = LrcExportOptions(),
    val diagnostics: List<LyricsDiagnostic> = emptyList(),
    val text: String = "",
)

/**
 * The preview player's state without its position. The position changes every frame while playing,
 * so it reaches only the views that draw it (see `LyricsEditorViewModel.positionMs`).
 */
data class PreviewTransport(
    val isLoaded: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0L,
    val speed: Float = 1f,
    val loopRange: LongRange? = null,
)

data class PublishUiState(
    val open: Boolean = false,
    val progress: PublishProgress? = null,
    val errors: List<PublishValidationError> = emptyList(),
)

data class LyricsEditorState(
    val ref: ContentRef,
    val returnToEditor: Boolean = false,
    val status: LyricsEditorStatus = LyricsEditorStatus.Loading,
    val loaded: LoadedTrack? = null,
    val accentColor: Int? = null,
    val colorFromArtwork: Boolean = true,
    val activeTab: LyricsEditorTab = LyricsEditorTab.Edit,
    val findingOnline: Boolean = false,
    val saving: Boolean = false,
    val document: DocumentState = DocumentState(),
    val edit: EditUiState = EditUiState(),
    val sync: SyncUiState = SyncUiState(),
    val output: OutputUiState = OutputUiState(),
    val playback: PreviewTransport = PreviewTransport(),
    val publish: PublishUiState = PublishUiState(),
) {
    val isDirty: Boolean
        get() =
            document.baseline != null &&
                (document.current != document.baseline ||
                    (edit.bulkDraft != null && edit.bulkDraft != document.current.linesText()))

    val title: String
        get() =
            document.current.metadata.title.ifBlank {
                loaded?.track?.title ?: loaded?.file?.displayName.orEmpty()
            }

    val artist: String?
        get() = document.current.metadata.artist.ifBlank { loaded?.track?.artist }

    val syncedLinesCount: Int
        get() = document.current.lines.count { it.isTimed }

    val syncFinished: Boolean
        get() = LyricsSync.isFinished(document.current, sync.cursor)

    val canSetEnd: Boolean
        get() = LyricsSync.canSetEnd(document.current, sync.cursor)

    /**
     * The output options and tap offset come from the settings only once, when the editor opens.
     */
    internal fun withSettings(settings: UserSettings) =
        copy(
            colorFromArtwork = settings.colorEditorFromArtwork,
            output =
                output.copy(
                    format = settings.preferredLyricsFormat.toLyricsFormat(),
                    lrcOptions = settings.toLrcExportOptions(),
                ),
            sync = sync.copy(tapOffsetMs = settings.lyricsTapOffsetMs),
        )

    /** [active] is the draft restored after process death, or the lyrics as opened. */
    internal fun withOpened(
        opened: OpenLyricsResult.Opened,
        active: LyricsDocument,
        bulkDraft: String?,
        accentColor: Int?,
    ) =
        copy(
            status = LyricsEditorStatus.Ready,
            loaded = opened.track,
            accentColor = accentColor,
            document = DocumentState(opened.baseline, LyricsEditHistory(current = active)),
            edit =
                EditUiState(
                    if (bulkDraft != null) EditInputMode.Bulk else EditInputMode.Lines,
                    bulkDraft,
                ),
            output = output.copy(format = opened.format),
            sync = sync.copy(cursor = SyncCursor()),
        )

    internal fun withLoadFailure(error: Throwable) =
        copy(status = LyricsEditorStatus.Failed(error.message.orEmpty()))

    internal fun withHistory(history: LyricsEditHistory) =
        copy(document = document.copy(history = history))

    internal fun withCursor(cursor: SyncCursor) = copy(sync = sync.copy(cursor = cursor))

    internal fun withInputMode(mode: EditInputMode) = copy(edit = edit.copy(inputMode = mode))

    /**
     * Whether the editor still holds [doc] and the options of [from], so output made from them is
     * current.
     */
    internal fun rendersAs(doc: LyricsDocument, from: OutputUiState) =
        document.current == doc &&
            output.format == from.format &&
            output.lrcOptions == from.lrcOptions

    internal fun withRendered(rendered: RenderedLyrics) =
        copy(output = output.copy(diagnostics = rendered.diagnostics, text = rendered.text))

    internal fun withType(type: LyricsType) =
        copy(
            output = output.copy(format = LyricsOutputFormat.afterTypeChange(type, output.format)),
            sync = sync.copy(cursor = sync.cursor.copy(segment = 0)),
        )

    internal fun withImported(detected: LyricsFormat) =
        copy(
            output = output.copy(format = LyricsOutputFormat.afterImport(detected, output.format)),
            sync = sync.copy(cursor = SyncCursor()),
        )
}

internal fun OpenLyricsResult.toStatus(): LyricsEditorStatus =
    when (this) {
        is OpenLyricsResult.Opened -> LyricsEditorStatus.Ready
        OpenLyricsResult.NotFound -> LyricsEditorStatus.NotFound
        OpenLyricsResult.AccessDenied -> LyricsEditorStatus.AccessDenied
        OpenLyricsResult.Unsupported -> LyricsEditorStatus.Unsupported
        is OpenLyricsResult.Failed -> LyricsEditorStatus.Failed(message)
    }
