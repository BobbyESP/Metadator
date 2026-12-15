/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.history

import com.bobbyesp.metadator.core.domain.save.EditHistoryEntry
import com.bobbyesp.metadator.core.domain.save.RestoreOutcome
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.feature.editor.EditorEffect
import com.bobbyesp.metadator.feature.editor.EditorState
import com.bobbyesp.metadator.feature.editor.EditorStatus
import com.bobbyesp.metadator.feature.editor.HistoryState
import com.bobbyesp.metadator.feature.editor.session.EditorMessages
import com.bobbyesp.metadator.tags.api.backup.BackupId
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job

/** Lists the versions the editor saved and restores one of them, for the edit history sheet. */
internal class EditorHistorySession(
    private val loadHistory: suspend (TagSnapshot) -> List<EditHistoryEntry>,
    private val restore: suspend (BackupId) -> RestoreOutcome,
    private val afterRestore: suspend () -> Unit,
    private val undo: (BackupId) -> Unit,
    private val messages: EditorMessages,
    private val launch:
        (onError: (Throwable) -> Unit, block: suspend CoroutineScope.() -> Unit) -> Job,
    private val current: () -> EditorState,
    private val update: (EditorState.() -> EditorState) -> Unit,
    private val show: (UiMessage) -> Unit,
    private val send: (EditorEffect) -> Unit,
) {
    private var job: Job? = null

    fun open() {
        val snapshot = current().loaded?.snapshot ?: return
        job?.cancel()
        // Keep the entries already loaded while refreshing, for example after a window resize.
        update { copy(history = history?.copy(failed = false) ?: HistoryState()) }
        job =
            launch({ update { copy(history = history?.copy(failed = true)) } }) {
                val entries = loadHistory(snapshot)
                update { copy(history = history?.copy(entries = entries)) }
            }
    }

    fun close() {
        job?.cancel()
        update { copy(history = null) }
    }

    fun restoreVersion(id: BackupId) {
        if (current().history?.restoring != null) return
        fun setRestoring(value: BackupId?) = update {
            copy(history = history?.copy(restoring = value))
        }
        launch({
            setRestoring(null)
            show(messages.historyRestoreFailed())
        }) {
            setRestoring(id)
            when (val outcome = restore(id)) {
                is RestoreOutcome.Restored -> {
                    afterRestore()
                    setRestoring(null)
                    send(EditorEffect.CloseHistory)
                    show(messages.historyRestored(outcome.previous, undo))
                }

                RestoreOutcome.BackupGone -> {
                    setRestoring(null)
                    show(messages.undoUnavailable())
                    open()
                }

                RestoreOutcome.NeedsAccess -> {
                    setRestoring(null)
                    show(messages.writeAccessDenied())
                }

                RestoreOutcome.Refused -> {
                    setRestoring(null)
                    show(messages.writeRefused())
                }

                RestoreOutcome.FileGone -> {
                    setRestoring(null)
                    update { copy(status = EditorStatus.NotFound) }
                    send(EditorEffect.CloseHistory)
                }

                is RestoreOutcome.Failed -> {
                    setRestoring(null)
                    show(messages.historyRestoreFailed())
                }
            }
        }
    }
}
