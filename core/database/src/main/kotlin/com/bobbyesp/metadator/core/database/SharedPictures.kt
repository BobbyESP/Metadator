/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.database

/**
 * Counts how many backups use each shared picture, so its file goes with the last one. Not safe for
 * concurrent use.
 */
internal class SharedPictures(private val files: TagBackupFiles) {
    private class Usage(val bytes: Long, var count: Int)

    private val usages = HashMap<String, Usage>()

    /** What the shared pictures take up on disk. */
    var bytes = 0L
        private set

    fun load(pictures: List<StoredPicture>) {
        pictures.filter { it.shared }.forEach { count(it.file, it.sizeBytes ?: 0) }
        files.deleteSharedExcept(usages.keys)
    }

    fun add(digest: String, data: ByteArray) {
        files.keepShared(digest, data)
        count(digest, data.size.toLong())
    }

    fun remove(digest: String) {
        val usage = usages[digest] ?: return
        if (--usage.count > 0) return
        usages.remove(digest)
        bytes -= usage.bytes
        files.deleteShared(digest)
    }

    fun clear() {
        usages.clear()
        bytes = 0
    }

    private fun count(digest: String, size: Long) {
        val usage = usages.getOrPut(digest) { Usage(size, count = 0).also { bytes += size } }
        usage.count++
    }
}
