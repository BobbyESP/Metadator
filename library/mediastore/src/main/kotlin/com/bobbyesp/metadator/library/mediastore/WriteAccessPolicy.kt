/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.library.mediastore

import android.os.Build

/** How each Android version lets the app change a file it did not create. */
internal object WriteAccessPolicy {

    /**
     * Whether the file can be written without asking. Everything is about the URI the write goes
     * through ([writeTargetOf]).
     */
    fun canWriteWithoutAsking(
        sdk: Int,
        isMediaStore: Boolean,
        hasWriteGrant: Boolean,
        hasRefusalPrompt: Boolean,
        hasStoragePermission: Boolean,
    ): Boolean =
        when {
            hasWriteGrant -> true
            !isMediaStore -> false
            sdk >= Build.VERSION_CODES.R -> false
            // Android 10 only says no when writing, and the refusal carries the prompt: until a
            // write is refused, assume yes.
            sdk == Build.VERSION_CODES.Q -> !hasRefusalPrompt
            else -> hasStoragePermission
        }

    /** How to ask for files that cannot be written yet. */
    fun promptFor(sdk: Int, allMediaStore: Boolean): WritePrompt =
        when {
            !allMediaStore -> WritePrompt.None
            sdk >= Build.VERSION_CODES.R -> WritePrompt.WriteRequest
            sdk == Build.VERSION_CODES.Q -> WritePrompt.RefusalPrompt
            else -> WritePrompt.StoragePermission
        }
}

internal enum class WritePrompt {
    /** Only MediaStore files can be asked for: anything else stays as it was handed over. */
    None,

    /** `MediaStore.createWriteRequest`, one prompt for every file. */
    WriteRequest,

    /** The prompt each refused write carried, one per file ([RecoverableAccessCache]). */
    RefusalPrompt,

    /** The storage permission, once for every file. */
    StoragePermission,
}
