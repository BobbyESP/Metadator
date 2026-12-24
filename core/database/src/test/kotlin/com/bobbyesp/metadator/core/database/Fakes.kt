/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.database

import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.library.api.MediaIndexer
import com.bobbyesp.metadator.library.api.WriteAccess
import com.bobbyesp.metadator.tags.api.TagReadResult
import com.bobbyesp.metadator.tags.api.TagReader
import com.bobbyesp.metadator.tags.api.TagWriteResult
import com.bobbyesp.metadator.tags.api.TagWriter
import com.bobbyesp.metadator.tags.api.model.AudioProperties
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot

internal class FakeTagBackupDao : TagBackupDao {
    val rows = sortedMapOf<Long, TagBackupEntity>()
    private var nextId = 1L

    override suspend fun insert(backup: TagBackupEntity): Long {
        val id = nextId++
        rows[id] = backup.copy(id = id)
        return id
    }

    override suspend fun get(id: Long) = rows[id]

    override suspend fun forUri(uri: String) = newestFirst().filter { it.uri == uri }

    override suspend fun delete(ids: List<Long>) {
        rows.keys.removeAll(ids.toSet())
    }

    override suspend fun setPictures(id: Long, picturesJson: String) {
        rows.computeIfPresent(id) { _, row -> row.copy(picturesJson = picturesJson) }
    }

    override suspend fun idsNewestFirst() = newestFirst().map { it.id }

    override suspend fun allPictures() =
        rows.values.map { TagBackupPictures(it.id, it.picturesJson) }

    override suspend fun picturesOf(ids: List<Long>) = allPictures().filter { it.id in ids }

    override suspend fun clear() = rows.clear()

    private fun newestFirst() =
        rows.values.sortedWith(
            compareByDescending<TagBackupEntity> { it.createdAt }.thenByDescending { it.id }
        )
}

internal class FakeTagFiles(initial: Map<ContentRef, TagSnapshot>) : TagReader, TagWriter {
    val files = initial.toMutableMap()

    override suspend fun read(ref: ContentRef, includePictures: Boolean): TagReadResult =
        files[ref]?.let { TagReadResult.Success(it) } ?: TagReadResult.NotFound

    override suspend fun readAudioProperties(ref: ContentRef) = AudioProperties(1000, 320, 44100, 2)

    override suspend fun write(
        ref: ContentRef,
        tags: TagMap,
        pictures: List<EmbeddedPicture>?,
    ): TagWriteResult {
        val current = files[ref] ?: return TagWriteResult.NotFound
        files[ref] = TagSnapshot(tags, pictures ?: current.pictures)
        return TagWriteResult.Written
    }
}

internal object NoIndexer : MediaIndexer {
    override suspend fun rescan(refs: List<ContentRef>) = Unit
}

internal object GrantedAccess : WriteAccess {
    override suspend fun canWrite(refs: List<ContentRef>) = true

    override suspend fun request(refs: List<ContentRef>) = AccessResult.Granted
}
