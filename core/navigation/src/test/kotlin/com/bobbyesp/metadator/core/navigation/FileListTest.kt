/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.navigation

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FileListTest {

    private val media = "content://media/external/audio/media/"

    @Test
    fun `every uri comes back, in order, after serialization`() {
        val uris =
            listOf(
                "${media}12",
                "${media}3",
                "content://media/1234-5678/audio/media/3",
                "content://documents/document/audio%3A7",
                "${media}007",
                "${media}0",
                "${media}12",
            )

        val saved = Json.encodeToString(BatchEditor(uris))

        assertEquals(uris, Json.decodeFromString<BatchEditor>(saved).uris)
    }

    @Test
    fun `keys of the same files are equal, and others differ, also in their text`() {
        val key = BatchEditor(listOf("${media}1", "${media}2"))
        val same = BatchEditor(listOf("${media}1", "${media}2"))
        val reordered = BatchEditor(listOf("${media}2", "${media}1"))

        assertEquals(key, same)
        assertEquals(key.toString(), same.toString())
        assertNotEquals(key, reordered)
        assertNotEquals(key.toString(), reordered.toString())
    }

    @Test
    fun `a large library stays small, saved and as text`() {
        val key = BatchEditor(List(20_000) { "$media${1_000_000_000L + it}" })

        assertTrue(Json.encodeToString(key).length < 250_000)
        assertTrue(key.toString().length < 120)
    }
}
