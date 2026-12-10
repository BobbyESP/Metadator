/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.model

/**
 * Reference to an audio file stored as a `content://` URI string.
 *
 * Never holds a file path because scoped storage makes paths unstable and often unreadable, and a
 * file may arrive through MediaStore or another app's document URI. Uses `String` instead of
 * `android.net.Uri` so domain modules remain plain Kotlin.
 */
@JvmInline
value class ContentRef(val uri: String) {
    override fun toString(): String = uri
}
