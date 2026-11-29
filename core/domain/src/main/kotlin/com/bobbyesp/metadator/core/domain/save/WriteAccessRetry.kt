/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.save

import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.library.api.WriteAccess

/**
 * Runs [write] and, when the system refuses it, asks for access and runs it once more. Android 10
 * offers its prompt only after refusing a write, so this is where it is shown. On other versions
 * access was asked for before writing and there is nothing left to ask: a second refusal is then
 * [refused], so the user is not told to grant what they already granted.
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
