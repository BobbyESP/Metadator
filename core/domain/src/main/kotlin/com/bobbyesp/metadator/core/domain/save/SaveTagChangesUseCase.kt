/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.save

import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.library.api.MediaIndexer
import com.bobbyesp.metadator.library.api.WriteAccess
import com.bobbyesp.metadator.tags.api.TagReadResult
import com.bobbyesp.metadator.tags.api.TagReader
import com.bobbyesp.metadator.tags.api.TagWriteResult
import com.bobbyesp.metadator.tags.api.TagWriter
import com.bobbyesp.metadator.tags.api.backup.BackupId
import com.bobbyesp.metadator.tags.api.backup.BatchId
import com.bobbyesp.metadator.tags.api.backup.PictureDigest
import com.bobbyesp.metadator.tags.api.backup.TagBackupStore
import com.bobbyesp.metadator.tags.api.model.ArtworkChange
import com.bobbyesp.metadator.tags.api.model.TagChanges
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import com.bobbyesp.metadator.tags.api.model.applying

/**
 * Saves changes to a file without losing anything else in it:
 * 1. reads the file as it is now, so changes made elsewhere since the editor opened survive;
 * 2. applies only the changed keys and, if asked, the cover;
 * 3. backs up what was there, for undo;
 * 4. writes, and on failure tries to put the original back;
 * 5. reads again to check what the format really stored;
 * 6. asks the system to index the file again.
 *
 * Write access is the caller's to ask for before saving, for every file at once. A save the system
 * refuses anyway asks once more and is tried again ([retryingRefused]).
 */
class SaveTagChangesUseCase(
    private val reader: TagReader,
    private val writer: TagWriter,
    private val backups: TagBackupStore,
    private val indexer: MediaIndexer,
    private val access: WriteAccess,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(ref: ContentRef, changes: TagChanges): SaveOutcome =
        invoke(ref) { changes }

    /** For changes that depend on the file's current tags, as batch numbering does. */
    suspend operator fun invoke(
        ref: ContentRef,
        batch: BatchId? = null,
        changesFor: (TagSnapshot) -> TagChanges,
    ): SaveOutcome =
        access.retryingRefused(
            ref,
            needsAccess = SaveOutcome.NeedsAccess,
            refused = SaveOutcome.Refused,
        ) {
            save(ref, batch, changesFor)
        }

    private suspend fun save(
        ref: ContentRef,
        batch: BatchId?,
        changesFor: (TagSnapshot) -> TagChanges,
    ): SaveOutcome {
        val written =
            when (val phase = backupAndWrite(ref, batch, changesFor)) {
                is WritePhase.Done -> return phase.outcome
                is WritePhase.Written -> phase
            }

        val verify = reader.read(ref, includePictures = written.coverCheck != CoverCheck.Unchanged)
        val notStored =
            if (verify is TagReadResult.Success) {
                written.expectedFields.keys.filterTo(mutableSetOf()) { key ->
                    verify.snapshot.tags[key] != written.expectedFields[key]
                }
            } else emptySet()
        val coverNotStored =
            if (verify is TagReadResult.Success) {
                when (val check = written.coverCheck) {
                    CoverCheck.Unchanged -> false
                    is CoverCheck.Replaced ->
                        verify.snapshot.frontCover?.let { PictureDigest.of(it.data) } !=
                            check.digest
                    CoverCheck.Removed -> verify.snapshot.frontCover != null
                }
            } else false

        indexer.rescan(listOf(ref))
        return SaveOutcome.Saved(written.backupId, notStored, coverNotStored)
    }

    /**
     * Kept separate from verification and rescanning so the full snapshots (including embedded
     * picture bytes) leave the coroutine frame as soon as the write finishes.
     */
    private suspend fun backupAndWrite(
        ref: ContentRef,
        batch: BatchId?,
        changesFor: (TagSnapshot) -> TagChanges,
    ): WritePhase {
        val current =
            when (val read = reader.read(ref, includePictures = true)) {
                is TagReadResult.Success -> read.snapshot
                TagReadResult.NotFound -> return WritePhase.Done(SaveOutcome.FileGone)
                TagReadResult.AccessDenied -> return WritePhase.Done(SaveOutcome.NeedsAccess)
                TagReadResult.Unsupported -> return WritePhase.Done(SaveOutcome.Unsupported)
                is TagReadResult.Failed ->
                    return WritePhase.Done(SaveOutcome.Failed(read.message, restored = true))
            }

        val changes = changesFor(current)
        if (changes.isEmpty) return WritePhase.Done(SaveOutcome.NothingToSave)
        val target = current.applying(changes)
        if (
            target.tags == current.tags &&
                (target.pictures == null || target.pictures == current.pictures)
        ) {
            return WritePhase.Done(SaveOutcome.NothingToSave)
        }

        val backupId = backups.save(ref, current, clock(), batch)

        when (val write = writer.write(ref, target.tags, target.pictures)) {
            TagWriteResult.Written -> Unit
            TagWriteResult.NeedsAccess -> {
                backups.delete(backupId)
                return WritePhase.Done(SaveOutcome.NeedsAccess)
            }

            TagWriteResult.NotFound -> {
                backups.delete(backupId)
                return WritePhase.Done(SaveOutcome.FileGone)
            }

            is TagWriteResult.Failed -> {
                val rollbackPictures = if (target.pictures != null) current.pictures else null
                val restored =
                    writer.write(ref, current.tags, rollbackPictures) == TagWriteResult.Written
                if (restored) backups.delete(backupId)
                return WritePhase.Done(SaveOutcome.Failed(write.message, restored))
            }
        }

        val expectedFields = changes.changedKeys.associateWith { key -> target.tags[key] }
        val coverCheck =
            when (val artwork = changes.artwork) {
                ArtworkChange.Unchanged -> CoverCheck.Unchanged
                is ArtworkChange.Replace ->
                    CoverCheck.Replaced(PictureDigest.of(artwork.picture.data))
                ArtworkChange.Remove -> CoverCheck.Removed
            }
        return WritePhase.Written(backupId, expectedFields, coverCheck)
    }

    private sealed interface WritePhase {
        data class Done(val outcome: SaveOutcome) : WritePhase

        data class Written(
            val backupId: BackupId,
            val expectedFields: Map<String, List<String>>,
            val coverCheck: CoverCheck,
        ) : WritePhase
    }

    private sealed interface CoverCheck {
        data object Unchanged : CoverCheck

        data class Replaced(val digest: String) : CoverCheck

        data object Removed : CoverCheck
    }
}
