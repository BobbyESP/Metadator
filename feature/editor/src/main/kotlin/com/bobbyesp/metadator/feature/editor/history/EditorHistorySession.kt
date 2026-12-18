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
import com.bobbyesp.metadator.feature.editor.session.ViewModelLaunch
import com.bobbyesp.metadator.feature.editor.session.WriteGate
import com.bobbyesp.metadator.tags.api.backup.BackupId
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job

/** Lists the versions the editor saved and restores one of them, for the edit history sheet. */
internal class EditorHistorySession(
    private val loadHistory: suspend (TagSnapshot) -> List<EditHistoryEntry>,
    private val restore: suspend (BackupId) -> RestoreOutcome,
    private val gate: WriteGate,
    private val undo: (BackupId) -> Unit,
    private val messages: EditorMessages,
    private val launch: ViewModelLaunch,
    private val current: () -> EditorState,
    private val update: (EditorState.() -> EditorState) -> Unit,
    private val show: (UiMessage) -> Unit,
    private val send: (EditorEffect) -> Unit,
) {
    private var job: Job? = null

    /** Kept here because the sheet's state is thrown away when it closes mid-restore. */
    private var restoring: BackupId? = null

    fun open() {
        val snapshot = current().loaded?.snapshot ?: return
        job?.cancel()
        // Keep the entries already loaded while refreshing, for example after a window resize.
        update {
            copy(history = history?.copy(failed = false) ?: HistoryState(restoring = restoring))
        }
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
        if (!gate.tryEnter()) return
        setRestoring(id)
        launch({}) {
            val outcome =
                try {
                    restore(id)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Throwable) {
                    RestoreOutcome.Failed(error.message.orEmpty())
                } finally {
                    gate.leave()
                    setRestoring(null)
                }
            report(outcome)
        }
    }

    private fun setRestoring(id: BackupId?) {
        restoring = id
        update { copy(history = history?.copy(restoring = id)) }
    }

    private fun report(outcome: RestoreOutcome) {
        when (outcome) {
            is RestoreOutcome.Restored -> {
                send(EditorEffect.CloseHistory)
                show(messages.historyRestored(outcome.previous, undo))
            }

            RestoreOutcome.BackupGone -> {
                show(messages.undoUnavailable())
                open()
            }

            RestoreOutcome.NeedsAccess -> show(messages.writeAccessDenied())

            RestoreOutcome.Refused -> show(messages.writeRefused())

            RestoreOutcome.FileGone -> {
                update { copy(status = EditorStatus.NotFound) }
                send(EditorEffect.CloseHistory)
            }

            is RestoreOutcome.Failed -> show(messages.historyRestoreFailed())
        }
    }
}
