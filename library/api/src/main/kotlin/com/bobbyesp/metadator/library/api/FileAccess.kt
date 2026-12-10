/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.library.api

import com.bobbyesp.metadator.core.model.ContentRef

/** Opens audio files for native code, which reads and writes through a file descriptor. */
interface AudioFileOpener {
    fun open(ref: ContentRef, mode: AccessMode): OpenResult
}

enum class AccessMode {
    Read,
    ReadWrite,
}

sealed interface OpenResult {
    data class Opened(val file: OpenedAudioFile) : OpenResult

    data object NotFound : OpenResult

    /** Writing needs the user's permission first ([WriteAccess]). */
    data object AccessDenied : OpenResult

    data class Failed(val message: String) : OpenResult
}

/** An open file. Close it when done; the descriptors it hands out are the caller's to close. */
interface OpenedAudioFile : AutoCloseable {
    /**
     * Returns a duplicated file descriptor detached from this handle; native code takes ownership
     * and closes it.
     */
    fun detachDuplicateFd(): Int
}

/**
 * Requests user permission to modify files this app did not create. Uses the storage runtime
 * permission on Android 9 and below, per-file prompts on Android 10, and a single batch prompt on
 * Android 11+.
 */
interface WriteAccess {
    /** Whether [refs] can be written now, without asking. */
    suspend fun canWrite(refs: List<ContentRef>): Boolean

    /** Asks for whatever is missing. Suspends while the system prompt is on screen. */
    suspend fun request(refs: List<ContentRef>): AccessResult
}

enum class AccessResult {
    Granted,
    Denied,

    /**
     * The file was provided read-only and cannot be upgraded because it is neither a MediaStore
     * entry nor mapped to one.
     */
    ReadOnly,

    /** No screen could show the prompt (the app is in the background). */
    Unavailable,
}

/** Makes the system index files again after they were written, so every app sees the new tags. */
interface MediaIndexer {
    suspend fun rescan(refs: List<ContentRef>)
}
