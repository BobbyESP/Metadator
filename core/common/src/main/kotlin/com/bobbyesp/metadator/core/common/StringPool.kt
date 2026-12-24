/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.common

/**
 * Hands out one instance of each distinct text. A database cursor creates a new string for every
 * row, so without it a library keeps the name of an album once per song.
 */
class StringPool {
    private val texts = HashMap<String, String>()

    fun of(text: String?): String? = if (text == null) null else texts.getOrPut(text) { text }
}
