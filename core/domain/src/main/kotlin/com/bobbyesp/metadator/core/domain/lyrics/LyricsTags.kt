/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics

import com.bobbyesp.metadator.lyrics.api.Lyrics
import com.bobbyesp.metadator.tags.api.TagField

/**
 * The tag fields that store found lyrics in a file. The editor and the batch both write lyrics
 * through this, so how lyrics are stored is decided here and nowhere else. Empty when there is
 * nothing to store (an instrumental).
 */
fun Lyrics.tagFields(): Map<String, List<String>> =
    preferred?.let { mapOf(TagField.Lyrics.key to listOf(it)) }.orEmpty()
