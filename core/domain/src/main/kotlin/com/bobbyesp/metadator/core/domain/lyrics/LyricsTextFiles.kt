/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics

/**
 * Port for reading and writing sidecar lyrics text files (`.lrc`, `.ttml`, `.lyricsfile.yaml`,
 * `.txt`).
 */
interface LyricsTextFiles {
    suspend fun read(uri: String): String?

    suspend fun write(uri: String, content: String): Boolean
}
