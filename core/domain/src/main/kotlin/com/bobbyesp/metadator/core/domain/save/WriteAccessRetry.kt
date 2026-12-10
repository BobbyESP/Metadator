/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.save

import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.library.api.WriteAccess

/**
 * Runs [write] and, if the system refuses it, requests write access and retries once. Android 10
 * only shows its permission prompt after a refused write, so the prompt happens here. On other
 * versions access was already requested upfront, so a second refusal returns [refused] instead of
 * asking the user to grant access again.
 */
internal suspend fun <T> WriteAccess.retryingRefused(
    ref: ContentRef,
    needsAccess: T,
    refused: T,
    write: suspend () -> T,
): T {
    val first = write()
    if (first != needsAccess) return first
    if (request(listOf(ref)) != AccessResult.Granted) return needsAccess
    val second = write()
    return if (second == needsAccess) refused else second
}
