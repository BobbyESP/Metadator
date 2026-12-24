/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.database

import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.tags.api.backup.BackupId
import com.bobbyesp.metadator.tags.api.backup.BackupSummary
import com.bobbyesp.metadator.tags.api.backup.BatchId
import com.bobbyesp.metadator.tags.api.backup.PictureDigest
import com.bobbyesp.metadator.tags.api.backup.PictureSummary
import com.bobbyesp.metadator.tags.api.backup.TagBackup
import com.bobbyesp.metadator.tags.api.backup.TagBackupStore
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.model.PictureType
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

class RoomTagBackupStore(
    private val dao: TagBackupDao,
    private val files: TagBackupFiles,
    private val dispatchers: AppDispatchers,
    /** The newest backups kept, not counting those of a batch that can still be undone. */
    private val maxBackups: Int = 100,
    /** What the backups may take up before a batch larger than [maxBackups] drops its oldest. */
    private val maxBytes: Long = 512L * 1024 * 1024,
    private val freeSpace: () -> Long = files::freeSpace,
) : TagBackupStore {

    private class BatchBackups {
        /** The size of each backup's tags by its id, oldest first. */
        val tagBytes = LinkedHashMap<Long, Int>()
        var totalBytes = 0L

        fun add(id: Long, bytes: Int) {
            tagBytes[id] = bytes
            totalBytes += bytes
        }

        fun remove(id: Long) {
            totalBytes -= tagBytes.remove(id) ?: 0
        }
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private val shared = SharedPictures(files)
    private var isLoaded = false

    /** Only in memory because a batch cannot be undone once the process is gone. */
    private val batches = HashMap<BatchId, BatchBackups>()

    override suspend fun save(
        ref: ContentRef,
        snapshot: TagSnapshot,
        createdAtMillis: Long,
        batch: BatchId?,
    ): BackupId = changing {
        val pictures =
            snapshot.pictures.map { picture ->
                val digest = PictureDigest.of(picture.data)
                StoredPicture(
                    file = digest,
                    mimeType = picture.mimeType,
                    description = picture.description,
                    type = picture.type.name,
                    sizeBytes = picture.data.size.toLong(),
                    digest = digest,
                    shared = true,
                )
            }
        val tagsJson = json.encodeToString(snapshot.tags.toMap())
        val added = mutableListOf<String>()
        val id =
            try {
                snapshot.pictures.forEachIndexed { index, picture ->
                    shared.add(pictures[index].file, picture.data)
                    added += pictures[index].file
                }
                dao.insert(
                    TagBackupEntity(
                        uri = ref.uri,
                        createdAt = createdAtMillis,
                        tagsJson = tagsJson,
                        picturesJson = json.encodeToString(pictures),
                    )
                )
            } catch (error: Exception) {
                added.forEach(shared::remove)
                throw error
            }
        if (batch == null) {
            prune()
        } else {
            val backups = batches.getOrPut(batch, ::BatchBackups)
            backups.add(id, tagsJson.length)
            trim(backups)
        }
        BackupId(id)
    }

    override suspend fun load(id: BackupId): TagBackup? =
        withContext(dispatchers.io) { dao.get(id.value)?.toBackup() }

    override suspend fun history(ref: ContentRef): List<BackupSummary> =
        withContext(dispatchers.io) {
            dao.forUri(ref.uri).mapNotNull { it.withDigests()?.toSummary() }
        }

    override suspend fun kept(batch: BatchId): Set<BackupId> = mutex.withLock {
        batches[batch]?.tagBytes?.keys.orEmpty().mapTo(mutableSetOf(), ::BackupId)
    }

    override suspend fun release(batch: BatchId) = changing {
        if (batches.remove(batch) != null) prune()
    }

    override suspend fun delete(id: BackupId) = changing { remove(listOf(id.value)) }

    override suspend fun clear() = changing {
        dao.clear()
        files.deleteAll()
        shared.clear()
        batches.clear()
    }

    private suspend fun <T> changing(change: suspend () -> T): T =
        withContext(dispatchers.io) {
            mutex.withLock {
                if (!isLoaded) {
                    shared.load(dao.allPictures().flatMap { it.decoded() })
                    isLoaded = true
                    // A process that died before its batch was released leaves more than the limit.
                    prune()
                }
                change()
            }
        }

    private suspend fun prune() {
        val held = batches.values.flatMapTo(HashSet()) { it.tagBytes.keys }
        remove(dao.idsNewestFirst().filterNot { it in held }.drop(maxBackups))
    }

    private suspend fun trim(backups: BatchBackups) {
        while (
            backups.tagBytes.size > maxBackups &&
                shared.bytes + backups.totalBytes > minOf(maxBytes, freeSpace())
        ) {
            remove(listOf(backups.tagBytes.keys.first()))
        }
    }

    private suspend fun remove(ids: List<Long>) {
        // SQLite on older Android versions takes at most 999 arguments.
        ids.chunked(500).forEach { chunk ->
            val pictures = dao.picturesOf(chunk).flatMap { it.decoded() }
            dao.delete(chunk)
            pictures.filter { it.shared }.forEach { shared.remove(it.file) }
            chunk.forEach { id ->
                files.delete(id)
                batches.values.forEach { it.remove(id) }
            }
        }
    }

    /** An unreadable row counts as having no pictures so it never blocks a save. */
    private fun TagBackupPictures.decoded(): List<StoredPicture> =
        try {
            json.decodeFromString(picturesJson)
        } catch (_: SerializationException) {
            emptyList()
        }

    /**
     * Lazily computes and persists missing picture digests for backups created before 2.2.2 so
     * reopening history does not re-read every cover file. Returns null if any picture file is
     * missing, matching [toSummary].
     */
    private suspend fun TagBackupEntity.withDigests(): TagBackupEntity? {
        val stored = json.decodeFromString<List<StoredPicture>>(picturesJson)
        if (stored.all { it.digest != null && it.sizeBytes != null }) return this
        val completed = stored.map { picture ->
            val file = files.of(id, picture)
            if (!file.exists()) return null
            picture.copy(
                sizeBytes = picture.sizeBytes ?: file.length(),
                digest = picture.digest ?: file.inputStream().use(PictureDigest::of),
            )
        }
        val updated = json.encodeToString(completed)
        dao.setPictures(id, updated)
        return copy(picturesJson = updated)
    }

    /** Returns null if any backed-up picture file is missing, matching [toBackup]. */
    private fun TagBackupEntity.toSummary(): BackupSummary? {
        val tags = json.decodeFromString<Map<String, List<String>>>(tagsJson)
        val stored = json.decodeFromString<List<StoredPicture>>(picturesJson)
        val pictures = stored.map { picture ->
            val file = files.of(id, picture)
            if (!file.exists()) return null
            PictureSummary(
                mimeType = picture.mimeType,
                description = picture.description,
                type = picture.pictureType,
                sizeBytes = picture.sizeBytes ?: file.length(),
                digest = picture.digest ?: file.inputStream().use(PictureDigest::of),
            )
        }
        val front =
            pictures.indexOfFirst { it.type == PictureType.FrontCover }.takeIf { it >= 0 }
                ?: 0.takeIf { pictures.isNotEmpty() }
        return BackupSummary(
            id = BackupId(id),
            ref = ContentRef(uri),
            tags = TagMap.of(tags),
            pictures = pictures,
            createdAtMillis = createdAt,
            coverPreview = front?.let { PicturePreviews.of(files.of(id, stored[it])) },
        )
    }

    /** Returns null if any backed-up picture file is missing because restoring would lose them. */
    private fun TagBackupEntity.toBackup(): TagBackup? {
        val tags = json.decodeFromString<Map<String, List<String>>>(tagsJson)
        val stored = json.decodeFromString<List<StoredPicture>>(picturesJson)
        val pictures = stored.map { picture ->
            val file = files.of(id, picture)
            if (!file.exists()) return null
            EmbeddedPicture(
                data = file.readBytes(),
                mimeType = picture.mimeType,
                description = picture.description,
                type = picture.pictureType,
            )
        }
        return TagBackup(
            id = BackupId(id),
            ref = ContentRef(uri),
            snapshot = TagSnapshot(TagMap.of(tags), pictures),
            createdAtMillis = createdAt,
        )
    }
}

private val StoredPicture.pictureType: PictureType
    get() = runCatching { PictureType.valueOf(type) }.getOrDefault(PictureType.Other)
