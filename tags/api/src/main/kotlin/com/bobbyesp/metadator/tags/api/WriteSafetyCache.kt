/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.tags.api

import com.bobbyesp.metadator.core.model.WriteMode

/** Active write-safety configuration read before modifying an audio file. */
data class WriteSafetySettings(val mode: WriteMode, val cacheLimitMb: Int)

/**
 * Inspects and clears the temporary safety cache holding audio copies created in [WriteMode.Safe].
 */
interface WriteSafetyCache {
    /** Total bytes currently stored in the temporary safety cache. */
    suspend fun usedBytes(): Long

    /** Deletes every cached audio safety copy. */
    suspend fun clear()
}
