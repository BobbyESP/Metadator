/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.editor

import com.bobbyesp.metadator.core.model.MultiValueMode
import com.bobbyesp.metadator.tags.api.model.TagChanges
import com.bobbyesp.metadator.tags.api.model.TagField

/**
 * Formats modified multi-value fields according to the user's [mode] just before writing, either
 * keeping values separate or joining them with [separator] for players that only read the first
 * entry. Untouched fields are left unchanged so existing tags are never silently reformatted.
 */
fun TagChanges.withMultiValueMode(mode: MultiValueMode, separator: String): TagChanges {
    if (mode == MultiValueMode.Separate) return this
    return copy(
        fields =
            fields.mapValues { (key, values) ->
                if (TagField.forKey(key)?.multiValue == true && values.size > 1) {
                    listOf(values.joinToString(separator))
                } else values
            }
    )
}

/** Splits a typed value into several on [separator], for pasting "A; B" into a chip field. */
fun splitValues(text: String, separator: String): List<String> {
    val trimmed = separator.trim()
    if (trimmed.isEmpty()) return listOf(text.trim()).filter { it.isNotEmpty() }
    return text.split(trimmed).map { it.trim() }.filter { it.isNotEmpty() }
}
