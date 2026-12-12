/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.library.mediastore

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import androidx.core.net.toUri
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.library.api.MediaIndexer
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Asks MediaStore to read written files again. Without it the library, and every music player,
 * keeps showing the old title until the system happens to rescan.
 */
class MediaStoreIndexer(
    private val context: Context,
    private val dispatchers: AppDispatchers,
    private val onRescanned: () -> Unit = {},
) : MediaIndexer {

    override suspend fun rescan(refs: List<ContentRef>) {
        val paths =
            withContext(dispatchers.io) {
                refs.mapNotNull { ref -> pathOf(ref.uri.toUri()) }
            }
        refs.forEach { context.contentResolver.notifyChange(it.uri.toUri(), null) }
        if (paths.isNotEmpty()) {
            withTimeoutOrNull(SCAN_TIMEOUT_MS.milliseconds) {
                suspendCancellableCoroutine { continuation ->
                    var pending = paths.size
                    MediaScannerConnection.scanFile(context, paths.toTypedArray(), null) { _, _ ->
                        pending--
                        if (pending == 0 && continuation.isActive) continuation.resume(Unit)
                    }
                }
            }
        }
        onRescanned()
    }

    /**
     * Looks up the filesystem path required by [MediaScannerConnection]. MediaStore still exposes
     * this column for its own rows, and paths are used only here rather than for opening files.
     */
    private fun pathOf(uri: Uri): String? {
        val mediaId = mediaIdOf(context, uri) ?: return null
        val mediaUri =
            MediaStoreAudioLibrary.AudioCollection.buildUpon()
                .appendPath(mediaId.toString())
                .build()
        return runCatching {
            context.contentResolver
                .query(mediaUri, arrayOf(MediaStoreAudioLibrary.DATA_COLUMN), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }
            .getOrNull()
    }

    private companion object {
        const val SCAN_TIMEOUT_MS = 10_000L
    }
}
