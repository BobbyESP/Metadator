/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.save

import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.tags.api.backup.BackupId
import com.bobbyesp.metadator.tags.api.backup.BackupSummary
import com.bobbyesp.metadator.tags.api.backup.PictureSummary
import com.bobbyesp.metadator.tags.api.backup.TagBackupStore
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.model.PictureType
import com.bobbyesp.metadator.tags.api.model.TagField
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot

/**
 * Loads a song's edit history newest first with the changes each save made. Since each backup
 * stores the file before a save, the diff is computed against the following backup (or [current]
 * for the newest entry). Backups saved in the same millisecond are ordered by monotonically
 * increasing ID.
 */
class LoadEditHistoryUseCase(private val backups: TagBackupStore) {
    suspend operator fun invoke(ref: ContentRef, current: TagSnapshot): List<EditHistoryEntry> {
        val history =
            backups
                .history(ref)
                .sortedWith(
                    compareByDescending<BackupSummary> { it.createdAtMillis }
                        .thenByDescending { it.id.value }
                )
        val currentPictures = current.pictures.map(PictureSummary::of)
        return history.mapIndexed { index, backup ->
            val afterTags = if (index == 0) current.tags else history[index - 1].tags
            val afterPictures = if (index == 0) currentPictures else history[index - 1].pictures
            EditHistoryEntry(
                id = backup.id,
                savedAtMillis = backup.createdAtMillis,
                cover = backup.coverPreview,
                fields = fieldChanges(backup.tags, afterTags),
                coverChange = coverChange(backup.pictures.ownCover, afterPictures.ownCover),
            )
        }
    }

    /**
     * Identifies the cover picture targeted by cover edits without falling back to unrelated
     * pictures, so removing the front cover does not appear as replacing it with a back cover.
     */
    private val List<PictureSummary>.ownCover: PictureSummary?
        get() =
            firstOrNull { it.type == PictureType.FrontCover }
                ?: singleOrNull()?.takeIf { it.type == PictureType.Other }

    private fun fieldChanges(before: TagMap, after: TagMap): List<FieldChange> =
        (before.keys + after.keys)
            .filter { before[it] != after[it] }
            .sortedWith(compareBy({ FieldOrder[it] ?: Int.MAX_VALUE }, { it }))
            .map { FieldChange(it, before[it], after[it]) }

    private fun coverChange(before: PictureSummary?, after: PictureSummary?): CoverChange? =
        when {
            before == after -> null
            before == null -> CoverChange.Added
            after == null -> CoverChange.Removed
            else -> CoverChange.Replaced
        }

    private companion object {
        /** Known fields in the order the editor shows them; the rest after, by name. */
        val FieldOrder: Map<String, Int> =
            TagField.entries.withIndex().associate { (index, field) -> field.key to index }
    }
}

/**
 * One save of a song. [cover] is a small copy of the front cover the song had before it, the one
 * restoring brings back; [fields] and [coverChange] are what the save changed.
 */
data class EditHistoryEntry(
    val id: BackupId,
    val savedAtMillis: Long,
    val cover: EmbeddedPicture?,
    val fields: List<FieldChange>,
    val coverChange: CoverChange?,
)

/** A key as it was before a save and after it; an empty list is a key that was not there. */
data class FieldChange(val key: String, val before: List<String>, val after: List<String>)

enum class CoverChange {
    Added,
    Replaced,
    Removed,
}
