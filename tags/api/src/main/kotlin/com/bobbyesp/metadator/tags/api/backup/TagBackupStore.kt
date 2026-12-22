/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.tags.api.backup

import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.tags.api.model.TagSnapshot

/**
 * Stores snapshots of a file's tags and pictures taken before each write so saves can be undone.
 * Storage is bounded and evicts the oldest backups first, but the backups of a batch stay until it
 * is released, so a batch of any size can be undone.
 */
interface TagBackupStore {
    /** A backup made for a [batch] is kept until [release], unless storage runs short. */
    suspend fun save(
        ref: ContentRef,
        snapshot: TagSnapshot,
        createdAtMillis: Long,
        batch: BatchId? = null,
    ): BackupId

    /** The backups of [batch] that are still there. */
    suspend fun kept(batch: BatchId): Set<BackupId>

    /** Turns the backups of [batch] into ordinary ones once its undo is no longer offered. */
    suspend fun release(batch: BatchId)

    suspend fun load(id: BackupId): TagBackup?

    /** The backups of [ref], without their pictures' bytes. */
    suspend fun history(ref: ContentRef): List<BackupSummary>

    suspend fun delete(id: BackupId)

    suspend fun clear()
}

@JvmInline value class BackupId(val value: Long)

/** One run of a batch, unique within the process. */
@JvmInline value class BatchId(val value: Long)

data class TagBackup(
    val id: BackupId,
    val ref: ContentRef,
    val snapshot: TagSnapshot,
    val createdAtMillis: Long,
)
