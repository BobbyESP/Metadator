/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.edit

import android.content.Context
import androidx.core.net.toUri
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.common.readAtMost
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Reads picked artwork images and caches them on disk so pending batch covers survive process
 * death.
 */
interface CoverReader {
    suspend fun read(uri: String): Pair<ByteArray, String>?

    /**
     * Persists [bytes] for [session] until [forget] because raw images exceed saved state limits
     * and photo-picker URI grants expire when the process dies.
     */
    suspend fun keep(session: String, bytes: ByteArray)

    /** Returns the cached cover bytes for [session], or null if missing. */
    suspend fun kept(session: String): ByteArray?

    /** Schedules deletion of any cached cover for [session] on a background thread. */
    fun forget(session: String)
}

class AndroidCoverReader(private val context: Context, private val dispatchers: AppDispatchers) :
    CoverReader {
    /**
     * Serializes cache writes, reads, and deletions so an earlier forget cannot delete a newer
     * keep.
     */
    private val cacheDispatcher = dispatchers.io.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + cacheDispatcher)
    private val dir: File
        get() = File(context.cacheDir, "batch-covers")

    init {
        // Sweep stale cached covers left behind by abandoned batch sessions.
        scope.launch {
            val oldest = System.currentTimeMillis() - MAX_AGE_MS
            dir.listFiles()?.filter { it.lastModified() < oldest }?.forEach { it.delete() }
        }
    }

    override suspend fun read(uri: String): Pair<ByteArray, String>? =
        withContext(dispatchers.io) {
            runCatching {
                val parsed = uri.toUri()
                val bytes =
                    context.contentResolver.openInputStream(parsed)?.use {
                        it.readAtMost(MAX_BYTES)
                    } ?: return@runCatching null
                val mime = context.contentResolver.getType(parsed) ?: "image/jpeg"
                bytes to mime
            }
                .getOrNull()
        }

    override suspend fun keep(session: String, bytes: ByteArray) {
        withContext(cacheDispatcher) {
            runCatching {
                dir.mkdirs()
                file(session).writeBytes(bytes)
            }
        }
    }

    override suspend fun kept(session: String): ByteArray? =
        withContext(cacheDispatcher) { runCatching { file(session).readBytes() }.getOrNull() }

    override fun forget(session: String) {
        scope.launch { runCatching { file(session).delete() } }
    }

    private fun file(session: String) =
        File(dir, session.filter { it.isLetterOrDigit() || it == '-' })

    private companion object {
        /**
         * Matches the single-track editor's cover size limit because a batch writes the image to
         * every song.
         */
        const val MAX_BYTES = 20 * 1024 * 1024
        const val MAX_AGE_MS = 3L * 24 * 60 * 60 * 1000
    }
}
