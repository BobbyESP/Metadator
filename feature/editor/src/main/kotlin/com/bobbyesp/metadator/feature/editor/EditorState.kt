/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor

import com.bobbyesp.metadator.analytics.api.LoadFailure
import com.bobbyesp.metadator.core.domain.editor.LoadTrackResult
import com.bobbyesp.metadator.core.domain.editor.LoadedTrack
import com.bobbyesp.metadator.core.domain.editor.Position
import com.bobbyesp.metadator.core.domain.editor.PositionStyle
import com.bobbyesp.metadator.core.domain.editor.TagDraft
import com.bobbyesp.metadator.core.domain.editor.TrackPositions
import com.bobbyesp.metadator.core.domain.save.EditHistoryEntry
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.tags.api.backup.BackupId
import com.bobbyesp.metadator.tags.api.model.TagField
import kotlinx.coroutines.flow.first

sealed interface EditorStatus {
    data object Loading : EditorStatus

    data object Ready : EditorStatus

    data object NotFound : EditorStatus

    data object AccessDenied : EditorStatus

    data object Unsupported : EditorStatus

    data class Failed(val message: String) : EditorStatus
}

data class EditorState(
    val ref: ContentRef,
    val status: EditorStatus = EditorStatus.Loading,
    val loaded: LoadedTrack? = null,
    val draft: TagDraft? = null,
    val positionStyle: PositionStyle = PositionStyle.Combined,
    val coverInfo: ImageInfo? = null,
    val saving: Boolean = false,
    val findingLyrics: Boolean = false,
    val loadingCover: Boolean = false,
    val settings: UserSettings = UserSettings(),
    val isPlayingThis: Boolean = false,
    /** Edit history state while the history sheet is open, or null when closed. */
    val history: HistoryState? = null,
) {
    val isDirty: Boolean
        get() = draft?.isDirty == true

    val title: String
        get() =
            draft?.tags?.first(TagField.Title.key)?.takeIf { it.isNotBlank() }
                ?: loaded?.track?.title
                ?: loaded?.file?.displayName.orEmpty()

    val artist: String?
        get() = draft?.tags?.get(TagField.Artist.key)?.joinToString(", ")?.ifBlank { null }

    fun position(field: TagField): Position =
        draft?.let { TrackPositions.read(it.tags, field) } ?: Position()
}

/** State for the edit history sheet, where [entries] is null while loading. */
data class HistoryState(
    val entries: List<EditHistoryEntry>? = null,
    val failed: Boolean = false,
    /** Backup currently being restored, or null when idle. */
    val restoring: BackupId? = null,
)

sealed interface EditorIntent {
    data object Reload : EditorIntent

    data class SetField(val key: String, val values: List<String>) : EditorIntent

    data class SetPosition(val field: TagField, val position: Position) : EditorIntent

    data class Revert(val keys: List<String>) : EditorIntent

    data object RevertAll : EditorIntent

    /** Reverts all unsaved edits when leaving the editor. */
    data object Discard : EditorIntent

    data class SetCoverFromUri(val uri: String) : EditorIntent

    data object RemoveCover : EditorIntent

    data object RevertCover : EditorIntent

    data object Save : EditorIntent

    data object FindLyrics : EditorIntent

    data object OpenLyricsEditor : EditorIntent

    data class ApplyLookup(val fields: Map<String, List<String>>, val coverUrl: String?) :
        EditorIntent

    data object Play : EditorIntent

    data object OpenHistory : EditorIntent

    data object CloseHistory : EditorIntent

    data class RestoreVersion(val id: BackupId) : EditorIntent
}

sealed interface EditorEffect {
    data object Close : EditorEffect

    /** Dismisses the history sheet after a version is restored or when the file disappears. */
    data object CloseHistory : EditorEffect

    data object OpenLyricsEditor : EditorEffect
}

/** The status to show and the failure to report for a file that could not be loaded. */
internal fun LoadTrackResult.unloaded(): Pair<EditorStatus, LoadFailure> =
    when (this) {
        LoadTrackResult.NotFound -> EditorStatus.NotFound to LoadFailure.FileGone
        LoadTrackResult.AccessDenied -> EditorStatus.AccessDenied to LoadFailure.AccessDenied
        LoadTrackResult.Unsupported -> EditorStatus.Unsupported to LoadFailure.Unsupported
        is LoadTrackResult.Failed -> EditorStatus.Failed(message) to LoadFailure.Failed
        is LoadTrackResult.Loaded -> error("A loaded track has no failure")
    }

/** The tag values that moving [field] to [position] writes, or null while no draft is open. */
internal fun EditorState.positionValues(
    field: TagField,
    position: Position,
): Map<String, List<String>>? = draft?.let {
    TrackPositions.write(it.tags, field, position, positionStyle)
}
