/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.library.mediastore

import android.Manifest
import android.app.RecoverableSecurityException
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.library.api.WriteAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Write access to other apps' files, the way each Android version asks for it
 * ([WriteAccessPolicy]):
 * - up to 9, the storage permission, once;
 * - 10, a prompt per file, which only a refused write produces ([RecoverableAccessCache]);
 * - 11 and later, one prompt for every [MaxUrisPerRequest] files, all asked before writing.
 *
 * A document another app handed over with write access needs nothing. One handed over read-only is
 * asked for through MediaStore's entry for the same file ([writeTargetOf]); without one, it cannot
 * be asked for at all and is reported as [AccessResult.ReadOnly].
 */
class MediaStoreWriteAccess(
    private val context: Context,
    private val host: ActivityResultHost,
    private val recoverable: RecoverableAccessCache,
    private val dispatchers: AppDispatchers,
) : WriteAccess {

    override suspend fun canWrite(refs: List<ContentRef>): Boolean =
        withContext(dispatchers.io) { missing(refs).isEmpty() }

    override suspend fun request(refs: List<ContentRef>): AccessResult {
        val (missing, targets) =
            withContext(dispatchers.io) {
                val missing = missing(refs)
                val targets = missing.map { writeTargetOf(context, it.uri.toUri()) }
                missing to targets
            }
        if (missing.isEmpty()) return AccessResult.Granted

        // The policy picks each prompt only where it exists; the version checks are for lint.
        return when (
            WriteAccessPolicy.promptFor(Build.VERSION.SDK_INT, targets.all(::isMediaStoreUri))
        ) {
            WritePrompt.None -> AccessResult.ReadOnly
            WritePrompt.WriteRequest ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    for (chunk in targets.chunked(MaxUrisPerRequest)) {
                        // createWriteRequest performs a synchronous Binder IPC into MediaProvider
                        // that can take several seconds for large batches, so keep it off Main.
                        val request =
                            withContext(dispatchers.io) {
                                MediaStore.createWriteRequest(context.contentResolver, chunk)
                            }
                        val answer =
                            withContext(Dispatchers.Main.immediate) {
                                host.launch(request.intentSender)
                            }
                        if (answer != true) return answer.toAccessResult()
                    }
                    AccessResult.Granted
                } else AccessResult.Denied

            WritePrompt.RefusalPrompt -> {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return AccessResult.Denied
                for (ref in missing) {
                    val exception =
                        recoverable.take(ref) as? RecoverableSecurityException
                            ?: return AccessResult.Denied
                    val answer =
                        withContext(Dispatchers.Main.immediate) {
                            host.launch(exception.userAction.actionIntent.intentSender)
                        }
                    if (answer != true) return answer.toAccessResult()
                }
                AccessResult.Granted
            }

            WritePrompt.StoragePermission ->
                withContext(Dispatchers.Main.immediate) {
                        host.requestPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    }
                    .toAccessResult()
        }
    }

    private fun missing(refs: List<ContentRef>): List<ContentRef> = refs.filterNot { ref ->
        val target = writeTargetOf(context, ref.uri.toUri())
        WriteAccessPolicy.canWriteWithoutAsking(
            sdk = Build.VERSION.SDK_INT,
            isMediaStore = isMediaStoreUri(target),
            hasWriteGrant = hasWriteGrant(context, target),
            hasRefusalPrompt = recoverable.has(ref),
            hasStoragePermission =
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ) == PackageManager.PERMISSION_GRANTED,
        )
    }

    private fun Boolean?.toAccessResult(): AccessResult =
        when (this) {
            true -> AccessResult.Granted
            false -> AccessResult.Denied
            null -> AccessResult.Unavailable
        }
}

/** MediaStore rejects write requests with more than this many URIs. */
private const val MaxUrisPerRequest = 2000
