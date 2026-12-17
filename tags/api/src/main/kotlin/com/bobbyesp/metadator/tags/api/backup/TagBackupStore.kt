/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.tags.api.backup

import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.tags.api.model.TagSnapshot

/**
 * Stores snapshots of a file's tags and pictures taken before each write so saves can be undone.
 * Storage is bounded and evicts the oldest backups first.
 */
interface TagBackupStore {
    suspend fun save(ref: ContentRef, snapshot: TagSnapshot, createdAtMillis: Long): BackupId

    suspend fun load(id: BackupId): TagBackup?

    /** The backups of [ref], without their pictures' bytes. */
    suspend fun history(ref: ContentRef): List<BackupSummary>

    suspend fun delete(id: BackupId)

    suspend fun clear()
}

@JvmInline value class BackupId(val value: Long)

data class TagBackup(
    val id: BackupId,
    val ref: ContentRef,
    val snapshot: TagSnapshot,
    val createdAtMillis: Long,
)
