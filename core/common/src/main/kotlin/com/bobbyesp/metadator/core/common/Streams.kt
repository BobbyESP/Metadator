/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.common

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * The rest of this stream, or null once it passes [limit] bytes. Reading stops there, so a file the
 * user picks by mistake (a video, a disk image) is never held whole to be refused afterwards.
 */
fun InputStream.readAtMost(limit: Int): ByteArray? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(BUFFER_SIZE)
    var total = 0L
    while (true) {
        val read = read(buffer)
        if (read < 0) break
        total += read
        if (total > limit) return null
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

private const val BUFFER_SIZE = 64 * 1024
