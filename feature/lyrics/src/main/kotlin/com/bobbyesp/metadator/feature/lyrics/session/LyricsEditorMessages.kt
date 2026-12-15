/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.session

import androidx.annotation.StringRes
import com.bobbyesp.metadator.core.common.StringProvider
import com.bobbyesp.metadator.core.domain.lyrics.editor.LyricsSaveResult
import com.bobbyesp.metadator.core.domain.save.SaveOutcome
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.lyrics.api.LyricsResult
import com.bobbyesp.metadator.lyrics.api.PublishLyricsResult
import com.bobbyesp.metadator.tags.api.backup.BackupId

/** What the lyrics editor tells the user about what it did. */
internal class LyricsEditorMessages(private val strings: StringProvider) {

    fun typeHidesTimings() = message(R.string.types_timings_kept)

    fun syncFinished(onReview: () -> Unit) =
        UiMessage(
            text = strings.get(R.string.sync_finished),
            actionLabel = strings.get(R.string.mode_review),
            onAction = onReview,
        )

    fun needTitleAndArtist() = message(R.string.lyrics_editor_need_title_artist)

    fun findFailed() = message(R.string.lyrics_editor_find_failed)

    fun foundOnline() = message(R.string.lyrics_editor_found_online)

    fun foundInstrumental() = message(R.string.lyrics_editor_found_instrumental)

    fun notFound(result: LyricsResult = LyricsResult.NotFound) =
        when (result) {
            LyricsResult.Offline -> message(R.string.lyrics_editor_offline)
            is LyricsResult.Failed -> findFailed()
            else -> message(R.string.lyrics_editor_not_found)
        }

    fun imported(ok: Boolean) =
        message(if (ok) R.string.lyrics_editor_imported else R.string.lyrics_editor_import_failed)

    fun exported(ok: Boolean) =
        message(if (ok) R.string.lyrics_editor_exported else R.string.lyrics_editor_export_failed)

    fun published(result: PublishLyricsResult) =
        when (result) {
            PublishLyricsResult.Published -> message(R.string.lyrics_publish_success)
            is PublishLyricsResult.ValidationError ->
                message(R.string.lyrics_publish_validation_failed, result.message, long = true)
            is PublishLyricsResult.RateLimited ->
                message(R.string.lyrics_publish_rate_limited, long = true)
            PublishLyricsResult.Offline -> message(R.string.lyrics_editor_offline)
            is PublishLyricsResult.Failed ->
                message(R.string.lyrics_publish_failed_reason, result.message, long = true)
        }

    fun publishFailed() = message(R.string.lyrics_publish_failed, long = true)

    fun saved(result: LyricsSaveResult, onUndo: (BackupId) -> Unit): UiMessage =
        when (result) {
            is LyricsSaveResult.NotAllowed ->
                if (result.access == AccessResult.ReadOnly) {
                    message(R.string.lyrics_editor_read_only, long = true)
                } else {
                    message(R.string.lyrics_editor_write_denied, long = true)
                }
            is LyricsSaveResult.Done ->
                when (val outcome = result.outcome) {
                    is SaveOutcome.Saved ->
                        UiMessage(
                            text = strings.get(R.string.lyrics_editor_saved),
                            actionLabel = strings.get(R.string.lyrics_editor_undo_save),
                            onAction = { onUndo(outcome.backupId) },
                        )
                    SaveOutcome.NothingToSave -> message(R.string.lyrics_editor_nothing_changed)
                    SaveOutcome.NeedsAccess ->
                        message(R.string.lyrics_editor_write_denied, long = true)
                    SaveOutcome.Refused ->
                        message(R.string.lyrics_editor_write_refused, long = true)
                    SaveOutcome.FileGone -> message(R.string.lyrics_editor_file_gone, long = true)
                    SaveOutcome.Unsupported ->
                        message(R.string.lyrics_editor_unsupported, long = true)
                    is SaveOutcome.Failed -> saveFailed(outcome.message)
                }
        }

    fun saveFailed(reason: String) =
        message(R.string.lyrics_editor_save_failed, reason, long = true)

    fun undone(ok: Boolean) =
        message(if (ok) R.string.lyrics_editor_undone else R.string.lyrics_editor_undo_failed)

    private fun message(@StringRes id: Int, long: Boolean = false) =
        UiMessage(strings.get(id), long = long)

    private fun message(@StringRes id: Int, arg: String, long: Boolean) =
        UiMessage(strings.get(id, arg), long = long)
}
