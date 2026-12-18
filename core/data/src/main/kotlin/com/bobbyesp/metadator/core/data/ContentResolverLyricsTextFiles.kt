/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.data

import android.content.Context
import android.net.Uri
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.domain.lyrics.LyricsTextFiles
import kotlinx.coroutines.withContext

/**
 * SAF / ContentResolver implementation of [LyricsTextFiles] for importing and exporting sidecars.
 */
class ContentResolverLyricsTextFiles(
    private val context: Context,
    private val dispatchers: AppDispatchers,
) : LyricsTextFiles {

    override suspend fun read(uri: String): String? =
        withContext(dispatchers.io) {
            runCatching {
                context.contentResolver.openInputStream(Uri.parse(uri))?.use { stream ->
                    val bytes = stream.readBytes()
                    if (bytes.size > MAX_IMPORT_BYTES) return@withContext null
                    bytes.toString(Charsets.UTF_8)
                }
            }
                .getOrNull()
        }

    override suspend fun write(uri: String, content: String): Boolean =
        withContext(dispatchers.io) {
            runCatching {
                    context.contentResolver.openOutputStream(Uri.parse(uri), "wt")?.use { stream ->
                        stream.write(content.toByteArray(Charsets.UTF_8))
                        stream.flush()
                        true
                    } ?: false
                }
                .getOrDefault(false)
        }

    private companion object {
        const val MAX_IMPORT_BYTES = 4 * 1024 * 1024
    }
}
