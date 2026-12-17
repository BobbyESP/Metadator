/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.session

import com.bobbyesp.metadator.core.common.StringProvider
import com.bobbyesp.metadator.core.domain.save.RestoreOutcome
import com.bobbyesp.metadator.core.domain.save.SaveOutcome
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.feature.editor.R
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.lyrics.api.LyricsResult
import com.bobbyesp.metadator.tags.api.backup.BackupId

/** The snackbars the editor shows, so its ViewModel decides what happened and not how to say it. */
internal class EditorMessages(private val strings: StringProvider) {
    fun coverUnreadable() = UiMessage(strings.get(CoreUiR.string.cover_unreadable))

    fun saveFailed(error: Throwable) =
        UiMessage(strings.get(R.string.save_failed, error.message.orEmpty()), long = true)

    fun notAllowed(access: AccessResult) =
        UiMessage(
            strings.get(
                if (access == AccessResult.ReadOnly) R.string.write_access_read_only
                else R.string.write_access_denied
            ),
            long = true,
        )

    fun saved(outcome: SaveOutcome.Saved, onUndo: () -> Unit): UiMessage {
        val unstored = buildList {
            addAll(outcome.notStored)
            if (outcome.coverNotStored) add(strings.get(CoreUiR.string.cover))
        }
        val text =
            if (unstored.isEmpty()) strings.get(R.string.saved)
            else strings.get(R.string.saved_some_unsupported, unstored.joinToString(", "))
        return UiMessage(text = text, actionLabel = strings.get(R.string.undo), onAction = onUndo)
    }

    /** What to say about a save that wrote nothing, or null when there is nothing to say. */
    fun notSaved(outcome: SaveOutcome, onRetry: () -> Unit): UiMessage? =
        when (outcome) {
            is SaveOutcome.Saved,
            SaveOutcome.NothingToSave -> null

            SaveOutcome.NeedsAccess -> writeAccessDenied()
            SaveOutcome.Refused -> writeRefused()
            SaveOutcome.FileGone ->
                UiMessage(
                    text = strings.get(R.string.file_gone_title),
                    actionLabel = strings.get(R.string.retry),
                    onAction = onRetry,
                    long = true,
                )

            SaveOutcome.Unsupported ->
                UiMessage(strings.get(R.string.format_unsupported), long = true)

            is SaveOutcome.Failed ->
                UiMessage(
                    strings.get(
                        if (outcome.restored) R.string.save_failed_restored
                        else R.string.save_failed,
                        outcome.message,
                    ),
                    long = true,
                )
        }

    fun undone(outcome: RestoreOutcome) =
        UiMessage(
            strings.get(
                when (outcome) {
                    is RestoreOutcome.Restored -> R.string.undone
                    RestoreOutcome.BackupGone -> R.string.undo_unavailable
                    RestoreOutcome.NeedsAccess -> R.string.write_access_denied
                    RestoreOutcome.Refused -> R.string.write_refused
                    RestoreOutcome.FileGone -> R.string.file_gone_title
                    is RestoreOutcome.Failed -> R.string.undo_failed
                }
            )
        )

    fun writeAccessDenied() = UiMessage(strings.get(R.string.write_access_denied), long = true)

    fun writeRefused() = UiMessage(strings.get(R.string.write_refused), long = true)

    fun undoUnavailable() = UiMessage(strings.get(R.string.undo_unavailable))

    fun historyRestored(previous: BackupId?, onUndo: (BackupId) -> Unit) =
        UiMessage(
            text = strings.get(R.string.history_restored),
            actionLabel = previous?.let { strings.get(R.string.undo) },
            onAction = previous?.let { { onUndo(it) } },
        )

    fun historyRestoreFailed() =
        UiMessage(strings.get(R.string.history_restore_failed), long = true)

    fun lyricsNeedTitleArtist() = UiMessage(strings.get(R.string.lyrics_need_title_artist))

    fun lyricsInstrumental() = UiMessage(strings.get(R.string.lyrics_instrumental))

    fun lyricsFound(result: LyricsResult.Found, onRevert: () -> Unit) =
        UiMessage(
            strings.get(
                if (result.lyrics.synced.isNullOrBlank()) R.string.lyrics_found_plain
                else R.string.lyrics_found_synced
            ),
            actionLabel = strings.get(R.string.undo),
            onAction = onRevert,
        )

    /** What to say when no lyrics were found, or null when [result] has some. */
    fun lyricsMissing(result: LyricsResult): UiMessage? =
        when (result) {
            is LyricsResult.Found -> null
            LyricsResult.NotFound -> UiMessage(strings.get(R.string.lyrics_not_found))
            LyricsResult.Offline -> UiMessage(strings.get(R.string.offline))
            is LyricsResult.Failed -> UiMessage(strings.get(R.string.lyrics_failed))
        }

    fun lookupApplied() = UiMessage(strings.get(R.string.lookup_applied))

    fun playUnavailable() = UiMessage(strings.get(R.string.play_unavailable))
}
