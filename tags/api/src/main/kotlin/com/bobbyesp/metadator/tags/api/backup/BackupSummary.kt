/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.tags.api.backup

import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.model.PictureType
import com.bobbyesp.metadator.tags.api.model.TagMap
import java.io.InputStream
import java.security.MessageDigest

/**
 * A backup as its song's history lists it. A song saved many times has as many copies of its
 * pictures, each several megabytes, so they are told apart by digest and only a small copy of the
 * front cover is read. Restoring reads the backup whole ([TagBackupStore.load]).
 */
data class BackupSummary(
    val id: BackupId,
    val ref: ContentRef,
    val tags: TagMap,
    val pictures: List<PictureSummary>,
    val createdAtMillis: Long,
    /**
     * A small copy of the front cover, to show it. Null when there is none, or it cannot be read.
     */
    val coverPreview: EmbeddedPicture?,
)

/** A picture without its bytes. Two pictures with the same summary have the same content. */
data class PictureSummary(
    val mimeType: String,
    val description: String,
    val type: PictureType,
    val sizeBytes: Long,
    val digest: String,
) {
    companion object {
        fun of(picture: EmbeddedPicture) =
            PictureSummary(
                mimeType = picture.mimeType,
                description = picture.description,
                type = picture.type,
                sizeBytes = picture.data.size.toLong(),
                digest = PictureDigest.of(picture.data),
            )
    }
}

object PictureDigest {
    fun of(data: ByteArray): String = sha256().apply { update(data) }.hex()

    /** Reads [input] in chunks, so a large picture is never held whole. */
    fun of(input: InputStream): String {
        val digest = sha256()
        val buffer = ByteArray(BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
        return digest.hex()
    }

    private fun sha256() = MessageDigest.getInstance("SHA-256")

    private fun MessageDigest.hex() = digest().joinToString("") { "%02x".format(it) }

    private const val BUFFER_SIZE = 64 * 1024
}
