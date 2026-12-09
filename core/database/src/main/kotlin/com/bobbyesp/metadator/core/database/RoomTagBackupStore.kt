/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.database

import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.tags.api.BackupId
import com.bobbyesp.metadator.tags.api.BackupSummary
import com.bobbyesp.metadator.tags.api.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.PictureDigest
import com.bobbyesp.metadator.tags.api.PictureSummary
import com.bobbyesp.metadator.tags.api.PictureType
import com.bobbyesp.metadator.tags.api.TagBackup
import com.bobbyesp.metadator.tags.api.TagBackupStore
import com.bobbyesp.metadator.tags.api.TagMap
import com.bobbyesp.metadator.tags.api.TagSnapshot
import java.io.File
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Picture bytes of each backup, in `files/backups/<id>/`. */
class TagBackupFiles(private val root: File) {
    fun directory(id: Long): File = File(root, id.toString())

    /** A small copy of the picture in [file], or null when none can be made or read. */
    fun preview(id: Long, file: String): EmbeddedPicture? =
        PicturePreviews.of(File(directory(id), file))

    fun delete(id: Long) {
        directory(id).deleteRecursively()
    }

    fun deleteAll() {
        root.deleteRecursively()
    }
}

class RoomTagBackupStore(
    private val dao: TagBackupDao,
    private val files: TagBackupFiles,
    private val dispatchers: AppDispatchers,
    /** The newest backups kept; older ones are dropped as new ones come in. */
    private val maxBackups: Int = 100,
) : TagBackupStore {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun save(
        ref: ContentRef,
        snapshot: TagSnapshot,
        createdAtMillis: Long,
    ): BackupId =
        withContext(dispatchers.io) {
            val pictures =
                snapshot.pictures.mapIndexed { index, picture ->
                    StoredPicture(
                        file = "$index",
                        mimeType = picture.mimeType,
                        description = picture.description,
                        type = picture.type.name,
                        sizeBytes = picture.data.size.toLong(),
                        digest = PictureDigest.of(picture.data),
                    )
                }
            val id =
                dao.insert(
                    TagBackupEntity(
                        uri = ref.uri,
                        createdAt = createdAtMillis,
                        tagsJson = json.encodeToString(snapshot.tags.toMap()),
                        picturesJson = json.encodeToString(pictures),
                    )
                )
            try {
                val directory = files.directory(id).apply { mkdirs() }
                snapshot.pictures.forEachIndexed { index, picture ->
                    File(directory, pictures[index].file).writeBytes(picture.data)
                }
            } catch (error: Exception) {
                // A backup without its pictures would restore a file without them.
                dao.delete(id)
                files.delete(id)
                throw error
            }
            prune()
            BackupId(id)
        }

    override suspend fun load(id: BackupId): TagBackup? =
        withContext(dispatchers.io) { dao.get(id.value)?.toBackup() }

    override suspend fun history(ref: ContentRef): List<BackupSummary> =
        withContext(dispatchers.io) {
            dao.forUri(ref.uri).mapNotNull { it.withDigests()?.toSummary() }
        }

    override suspend fun delete(id: BackupId) =
        withContext(dispatchers.io) {
            dao.delete(id.value)
            files.delete(id.value)
        }

    override suspend fun clear() =
        withContext(dispatchers.io) {
            dao.clear()
            files.deleteAll()
        }

    private suspend fun prune() {
        dao.idsBeyond(maxBackups).forEach { id ->
            dao.delete(id)
            files.delete(id)
        }
    }

    /**
     * Backups made before 2.2.2 kept no digest of their pictures: it is read from the files once,
     * then kept, so opening the history again does not read every copy of the cover again. Null
     * when the pictures of the backup are gone, as [toSummary] would be.
     */
    private suspend fun TagBackupEntity.withDigests(): TagBackupEntity? {
        val stored = json.decodeFromString<List<StoredPicture>>(picturesJson)
        if (stored.all { it.digest != null && it.sizeBytes != null }) return this
        val directory = files.directory(id)
        val completed = stored.map { picture ->
            val file = File(directory, picture.file)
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

    /** Null when the pictures of the backup are gone, as [toBackup] would be. */
    private fun TagBackupEntity.toSummary(): BackupSummary? {
        val tags = json.decodeFromString<Map<String, List<String>>>(tagsJson)
        val stored = json.decodeFromString<List<StoredPicture>>(picturesJson)
        val directory = files.directory(id)
        val pictures = stored.map { picture ->
            val file = File(directory, picture.file)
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
            coverPreview = front?.let { files.preview(id, stored[it].file) },
        )
    }

    /** Null when the pictures of the backup are gone: restoring it would lose them. */
    private fun TagBackupEntity.toBackup(): TagBackup? {
        val tags = json.decodeFromString<Map<String, List<String>>>(tagsJson)
        val stored = json.decodeFromString<List<StoredPicture>>(picturesJson)
        val directory = files.directory(id)
        val pictures = stored.map { picture ->
            val file = File(directory, picture.file)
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

@Serializable
private data class StoredPicture(
    val file: String,
    val mimeType: String,
    val description: String,
    val type: String,
    val sizeBytes: Long? = null,
    val digest: String? = null,
) {
    val pictureType: PictureType
        get() = runCatching { PictureType.valueOf(type) }.getOrDefault(PictureType.Other)
}
