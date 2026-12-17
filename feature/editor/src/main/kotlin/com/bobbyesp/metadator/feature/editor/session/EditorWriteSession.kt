/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.session

import com.bobbyesp.metadator.analytics.api.RestoreKind
import com.bobbyesp.metadator.core.domain.analytics.EditReporter
import com.bobbyesp.metadator.core.domain.editor.LoadTrackResult
import com.bobbyesp.metadator.core.domain.editor.LoadTrackUseCase
import com.bobbyesp.metadator.core.domain.editor.TagDraft
import com.bobbyesp.metadator.core.domain.editor.withMultiValueMode
import com.bobbyesp.metadator.core.domain.lyrics.LyricsEditorBridge
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.RestoreOutcome
import com.bobbyesp.metadator.core.domain.save.SaveOutcome
import com.bobbyesp.metadator.core.domain.save.SaveTagChangesUseCase
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.feature.editor.EditorState
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.library.api.WriteAccess
import com.bobbyesp.metadator.tags.api.backup.BackupId
import com.bobbyesp.metadator.tags.api.model.ArtworkChange
import com.bobbyesp.metadator.tags.api.model.TagChanges
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import com.bobbyesp.metadator.tags.api.model.applying
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Everything the editor does that writes the file. All of it passes through one [WriteGate], and
 * what a write has to say is shown once the gate is free again, so its Undo works right away.
 */
internal class EditorWriteSession(
    private val ref: ContentRef,
    private val loadTrack: LoadTrackUseCase,
    private val saveChanges: SaveTagChangesUseCase,
    private val restoreBackup: RestoreBackupUseCase,
    private val writeAccess: WriteAccess,
    private val settingsRepository: SettingsRepository,
    private val lyricsBridge: LyricsEditorBridge,
    private val visit: EditReporter.Visit,
    private val pendingFields: PendingFields,
    private val covers: EditorCoverSession,
    private val gate: WriteGate,
    private val messages: EditorMessages,
    private val launch: ViewModelLaunch,
    private val current: () -> EditorState,
    private val update: (EditorState.() -> EditorState) -> Unit,
    private val show: (UiMessage) -> Unit,
) {
    fun save() {
        val draft = current().draft ?: return
        if (!draft.isDirty) return
        write(onError = messages::saveFailed) { saveDraft(draft) }
    }

    fun undo(backupId: BackupId) {
        write(onError = { messages.undone(RestoreOutcome.Failed(it.message.orEmpty())) }) {
            messages.undone(restore(backupId, RestoreKind.Undo))
        }
    }

    /**
     * Restores [backupId] and reloads the file. The caller holds the gate, because the history
     * sheet has its own state to keep while this runs.
     */
    suspend fun restore(backupId: BackupId, kind: RestoreKind): RestoreOutcome {
        covers.cancel()
        val sent = current().draft
        val outcome =
            if (requestWriteAccess() == AccessResult.Granted) restoreBackup(backupId)
            else RestoreOutcome.NeedsAccess
        visit.restored(kind, outcome)
        if (outcome is RestoreOutcome.Restored) {
            lyricsBridge.notifyFileSaved(ref)
            reload(sent)
        }
        return outcome
    }

    private fun write(onError: (Throwable) -> UiMessage, block: suspend () -> UiMessage?) {
        if (!gate.tryEnter()) return
        covers.cancel()
        launch({}) {
            val message =
                try {
                    block()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Throwable) {
                    onError(error)
                } finally {
                    gate.leave()
                }
            message?.let(show)
        }
    }

    private suspend fun saveDraft(draft: TagDraft): UiMessage? {
        val settings = settingsRepository.settings.first()
        val changes =
            draft.changes.withMultiValueMode(
                settings.multiValueMode,
                settings.multiValueSeparator,
            )

        val access = requestWriteAccess()
        if (access != AccessResult.Granted) {
            visit.notAllowed(draft, access)
            return messages.notAllowed(access)
        }
        val outcome = saveChanges(ref, changes)
        visit.saved(draft, outcome, previousSaves = settings.successfulSaves)
        // The editor stays open on any failure so the user does not lose the draft.
        if (outcome !is SaveOutcome.Saved) return messages.notSaved(outcome) { save() }

        lyricsBridge.notifyFileSaved(ref)
        countSave()
        reload(sent = draft, fallback = draft.afterSaving(changes, outcome))
        return messages.saved(outcome) { undo(outcome.backupId) }
    }

    private suspend fun countSave() {
        try {
            settingsRepository.update { it.copy(successfulSaves = it.successfulSaves + 1) }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            // Counter updates must not mask a completed save.
        }
    }

    /** What the file should hold after [outcome], for when it cannot be read back. */
    private fun TagDraft.afterSaving(changes: TagChanges, outcome: SaveOutcome.Saved): TagSnapshot {
        val stored =
            changes.copy(
                fields =
                    changes.fields.filterKeys { TagMap.normalizeKey(it) !in outcome.notStored },
                artwork = if (outcome.coverNotStored) ArtworkChange.Unchanged else changes.artwork,
            )
        val applied = original.applying(stored)
        return TagSnapshot(applied.tags, applied.pictures ?: original.pictures)
    }

    /**
     * Reloads the file so the editor reflects what was actually written, keeping what the user
     * edited since [sent] was handed to the write. A reload failure is absorbed so a completed save
     * or restore is never reported as failed.
     */
    private suspend fun reload(sent: TagDraft?, fallback: TagSnapshot? = null) {
        val reloaded =
            try {
                (loadTrack(ref) as? LoadTrackResult.Loaded)?.track
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                null
            }
        val written = reloaded?.snapshot ?: fallback
        val draft = current().draft
        if (written == null || draft == null) {
            pendingFields.clear()
            return
        }
        val next = draft.rebasedOnto(written, sent = sent ?: draft)
        update { copy(loaded = reloaded ?: loaded, draft = next) }
        pendingFields.save(next)
        covers.inspectIfStale(previous = draft.cover?.data)
    }

    private suspend fun requestWriteAccess(): AccessResult =
        if (writeAccess.canWrite(listOf(ref))) AccessResult.Granted
        else writeAccess.request(listOf(ref))
}
