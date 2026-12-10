/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.model

/**
 * Builds collision-free keys for lazy list items from a namespace and identifying values.
 *
 * Each part is escaped before joining so different part tuples never collide (for example, album
 * "B" by "A:" stays distinct from album ":B" by "A"). Returns a plain `String` because lazy lists
 * save their keys in a `Bundle`.
 *
 * Pass the same values used to distinguish items elsewhere (such as grouping keys) so two items
 * share a key only when they represent the same item.
 */
object ItemKey {
    private const val SEPARATOR = ':'
    private const val ESCAPE = '\\'
    private const val NULL = "$ESCAPE" + "0"

    fun of(namespace: String, vararg parts: String?): String = buildString {
        append(namespace.escaped())
        for (part in parts) {
            append(SEPARATOR)
            append(part?.escaped() ?: NULL)
        }
    }

    private fun String.escaped(): String =
        if (none { it == SEPARATOR || it == ESCAPE }) this
        else
            buildString(length + 4) {
                for (char in this@escaped) {
                    if (char == SEPARATOR || char == ESCAPE) append(ESCAPE)
                    append(char)
                }
            }
}
