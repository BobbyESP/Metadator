/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.database

import java.io.File
import java.io.IOException
import kotlinx.serialization.Serializable

/**
 * The pictures of the backups. Each distinct one is a single file in `files/backups/pictures/`,
 * named by its digest. Older backups have their own copies in `files/backups/<id>/`.
 */
class TagBackupFiles(private val root: File) {
    private val shared = File(root, "pictures")

    internal fun of(id: Long, picture: StoredPicture): File =
        if (picture.shared) File(shared, picture.file)
        else File(File(root, id.toString()), picture.file)

    /** Writes [data] unless a complete copy is already there. */
    internal fun keepShared(digest: String, data: ByteArray) {
        val target = File(shared, digest)
        if (target.length() == data.size.toLong() && target.exists()) return
        shared.mkdirs()
        val partial = File(shared, "$digest.partial")
        try {
            partial.writeBytes(data)
            if (!partial.renameTo(target)) throw IOException("Could not keep a backup's picture")
        } finally {
            partial.delete()
        }
    }

    internal fun deleteShared(digest: String) {
        val file = File(shared, digest)
        file.delete()
        PicturePreviews.delete(file)
    }

    /** Deletes the shared pictures not in [digests], left behind by an interrupted write. */
    internal fun deleteSharedExcept(digests: Set<String>) {
        shared.listFiles()?.forEach { file ->
            if (file.name.substringBefore('.').substringBefore('-') !in digests) file.delete()
        }
    }

    internal fun delete(id: Long) {
        File(root, id.toString()).deleteRecursively()
    }

    internal fun deleteAll() {
        root.deleteRecursively()
    }

    internal fun freeSpace(): Long = root.apply { mkdirs() }.usableSpace
}

@Serializable
internal data class StoredPicture(
    val file: String,
    val mimeType: String,
    val description: String,
    val type: String,
    val sizeBytes: Long? = null,
    val digest: String? = null,
    val shared: Boolean = false,
)
