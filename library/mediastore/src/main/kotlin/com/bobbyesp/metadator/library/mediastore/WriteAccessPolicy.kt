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
            // Android 10 only denies access on write and attaches the prompt to that refusal, so
            // assume writable until a write fails.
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
    /**
     * Non-MediaStore files cannot be requested via a system prompt and keep their initial access.
     */
    None,

    /** `MediaStore.createWriteRequest`, one prompt for many files. */
    WriteRequest,

    /** The prompt each refused write carried, one per file ([RecoverableAccessCache]). */
    RefusalPrompt,

    /** The storage permission, once for every file. */
    StoragePermission,
}
