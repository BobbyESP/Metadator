/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch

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
 * Reads a picked image into bytes and a MIME type, and keeps one for a screen that may be killed.
 */
interface CoverReader {
    suspend fun read(uri: String): Pair<ByteArray, String>?

    /**
     * Keeps [bytes] for [session] until [forget], so a cover picked for a batch outlives the
     * process: it is too large for the saved state, and access to a picked image ends with it.
     */
    suspend fun keep(session: String, bytes: ByteArray)

    /** The cover kept for [session], if any. */
    suspend fun kept(session: String): ByteArray?

    /** Returns at once: the file goes in the background. */
    fun forget(session: String)
}

class AndroidCoverReader(private val context: Context, private val dispatchers: AppDispatchers) :
    CoverReader {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private val dir: File
        get() = File(context.cacheDir, "batch-covers")

    init {
        // Covers of screens nobody came back to.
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
        withContext(dispatchers.io) {
            runCatching {
                dir.mkdirs()
                file(session).writeBytes(bytes)
            }
        }
    }

    override suspend fun kept(session: String): ByteArray? =
        withContext(dispatchers.io) { runCatching { file(session).readBytes() }.getOrNull() }

    override fun forget(session: String) {
        scope.launch { file(session).delete() }
    }

    private fun file(session: String) =
        File(dir, session.filter { it.isLetterOrDigit() || it == '-' })

    private companion object {
        /** As the editor's limit: a batch writes the cover to every song. */
        const val MAX_BYTES = 20 * 1024 * 1024
        const val MAX_AGE_MS = 3L * 24 * 60 * 60 * 1000
    }
}
