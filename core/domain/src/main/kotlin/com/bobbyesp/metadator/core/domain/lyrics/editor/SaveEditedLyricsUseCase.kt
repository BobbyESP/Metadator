/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics.editor

import com.bobbyesp.metadator.core.domain.lyrics.LyricsEditorBridge
import com.bobbyesp.metadator.core.domain.lyrics.lyricsTagFields
import com.bobbyesp.metadator.core.domain.lyrics.serialize
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.RestoreOutcome
import com.bobbyesp.metadator.core.domain.save.SaveOutcome
import com.bobbyesp.metadator.core.domain.save.SaveTagChangesUseCase
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.library.api.WriteAccess
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.format.LrcExportOptions
import com.bobbyesp.metadator.tags.api.backup.BackupId
import com.bobbyesp.metadator.tags.api.model.TagChanges
import com.bobbyesp.metadator.tags.api.model.TagField
import kotlinx.coroutines.flow.first

sealed interface LyricsSaveResult {
    /** Write access was not given, so nothing was attempted. */
    data class NotAllowed(val access: AccessResult) : LyricsSaveResult

    /** [previousSaves] is the count of saves before this one, known only when it saved. */
    data class Done(val outcome: SaveOutcome, val previousSaves: Int? = null) : LyricsSaveResult
}

/**
 * Writes the lyrics editor's lyrics to the file, hands them to the Tag Editor, or undoes a save.
 */
class SaveEditedLyricsUseCase(
    private val saveChanges: SaveTagChangesUseCase,
    private val restoreBackup: RestoreBackupUseCase,
    private val writeAccess: WriteAccess,
    private val bridge: LyricsEditorBridge,
    private val settings: SettingsRepository,
) {
    /** Stores [document] in [format]; lyrics that serialize to nothing remove the tag. */
    suspend fun save(
        ref: ContentRef,
        document: LyricsDocument,
        format: LyricsFormat,
        lrcOptions: LrcExportOptions,
    ): LyricsSaveResult {
        val text = document.serialize(format, lrcOptions)
        val access = access(ref)
        if (access != AccessResult.Granted) return LyricsSaveResult.NotAllowed(access)
        val fields =
            if (text.isBlank()) mapOf(TagField.Lyrics.key to emptyList()) else lyricsTagFields(text)
        val outcome = saveChanges(ref, TagChanges(fields = fields))
        if (outcome !is SaveOutcome.Saved) return LyricsSaveResult.Done(outcome)
        val previousSaves = settings.settings.first().successfulSaves
        settings.update { it.copy(successfulSaves = it.successfulSaves + 1) }
        bridge.notifyFileSaved(ref)
        return LyricsSaveResult.Done(outcome, previousSaves)
    }

    /**
     * Delivers [document] to the Tag Editor's draft, which writes it with the song's other tags.
     */
    fun apply(
        ref: ContentRef,
        document: LyricsDocument,
        format: LyricsFormat,
        lrcOptions: LrcExportOptions,
    ) = bridge.deliverToEditor(ref, document.serialize(format, lrcOptions))

    suspend fun undo(ref: ContentRef, backupId: BackupId): RestoreOutcome {
        val outcome =
            if (access(ref) == AccessResult.Granted) restoreBackup(backupId)
            else RestoreOutcome.NeedsAccess
        if (outcome is RestoreOutcome.Restored) bridge.notifyFileSaved(ref)
        return outcome
    }

    private suspend fun access(ref: ContentRef): AccessResult =
        if (writeAccess.canWrite(listOf(ref))) AccessResult.Granted
        else writeAccess.request(listOf(ref))
}
