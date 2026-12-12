/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.tags.taglib

import android.os.ParcelFileDescriptor
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.library.api.OpenedAudioFile
import com.bobbyesp.metadator.tags.api.WriteSafetyCache
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.withContext

/**
 * Disk-backed temporary cache for [com.bobbyesp.metadator.core.model.WriteMode.Safe].
 *
 * Copies each audio file before TagLib writes to it so that a failed write or corrupted output can
 * be restored byte-for-byte. Recent copies are retained up to the user's configured size limit
 * (evicting oldest files first) and pruned after [MAX_AGE_MS].
 */
class FileWriteSafetyCache(
    private val directory: File,
    private val dispatchers: AppDispatchers,
    private val clock: () -> Long = System::currentTimeMillis,
) : WriteSafetyCache {

    override suspend fun usedBytes(): Long =
        withContext(dispatchers.io) {
            directory.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
        }

    override suspend fun clear() {
        withContext(dispatchers.io) {
            directory.listFiles()?.forEach { it.delete() }
        }
    }

    /** Deletes leftover safety copies older than [MAX_AGE_MS]. */
    fun pruneStale() {
        val cutoff = clock() - MAX_AGE_MS
        directory.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) file.delete()
        }
    }

    /**
     * Copies the opened audio file to a temporary file inside [directory], evicting oldest cached
     * copies as needed to stay within [limitBytes]. Returns `null` if the copy cannot be written.
     */
    fun prepareBackup(file: OpenedAudioFile, limitBytes: Long): File? {
        if (!directory.exists() && !directory.mkdirs()) return null
        val target = File(directory, "${clock()}-${UUID.randomUUID()}.tmp")
        return try {
            ParcelFileDescriptor.adoptFd(file.detachDuplicateFd()).use { pfd ->
                val size = pfd.statSize.coerceAtLeast(0L)
                evictToFit(limitBytes, incomingBytes = size)
                FileInputStream(pfd.fileDescriptor).use { input ->
                    input.channel.position(0L)
                    FileOutputStream(target).use { output -> input.copyTo(output, BUFFER_SIZE) }
                }
            }
            target
        } catch (_: Exception) {
            target.delete()
            null
        }
    }

    /** Restores the original audio bytes from [backup] back into [file]. */
    fun restore(backup: File, file: OpenedAudioFile): Boolean =
        try {
            ParcelFileDescriptor.adoptFd(file.detachDuplicateFd()).use { pfd ->
                FileOutputStream(pfd.fileDescriptor).use { output ->
                    output.channel.position(0L)
                    output.channel.truncate(0L)
                    FileInputStream(backup).use { input -> input.copyTo(output, BUFFER_SIZE) }
                    output.fd.sync()
                }
            }
            true
        } catch (_: Exception) {
            false
        }

    /**
     * Enforces [limitBytes] after a successful write. If [backup] alone is larger than the limit it
     * is deleted immediately; otherwise oldest entries are evicted until total usage fits.
     */
    fun onWriteSucceeded(backup: File, limitBytes: Long) {
        if (limitBytes <= 0L || backup.length() > limitBytes) {
            backup.delete()
            return
        }
        evictToFit(limitBytes, incomingBytes = 0L, keep = backup)
    }

    private fun evictToFit(limitBytes: Long, incomingBytes: Long, keep: File? = null) {
        val files =
            directory.listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() } + incomingBytes
        for (candidate in files) {
            if (total <= limitBytes) break
            if (keep != null && candidate == keep) continue
            val length = candidate.length()
            if (candidate.delete()) total -= length
        }
    }

    private companion object {
        const val BUFFER_SIZE = 64 * 1024
        val MAX_AGE_MS = TimeUnit.DAYS.toMillis(3)
    }
}
