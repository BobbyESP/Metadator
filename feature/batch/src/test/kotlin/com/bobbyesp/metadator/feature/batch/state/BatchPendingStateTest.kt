/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.state

import androidx.lifecycle.SavedStateHandle
import com.bobbyesp.metadator.core.domain.batch.NumberingOrder
import com.bobbyesp.metadator.core.domain.batch.TrackNumbering
import com.bobbyesp.metadator.feature.batch.edit.CoverReader
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchPendingStateTest {
    private val refs = listOf("content://a", "content://b", "content://c")
    private val savedState = SavedStateHandle()
    private val images = FakeCoverReader()

    private fun pending() = BatchPendingState(refs, savedState, images)

    @Test
    fun `edits, custom keys, tools and stage come back after the process dies`() {
        val tools = BatchTools(numbering = TrackNumbering(2, true, NumberingOrder.Title))
        val state =
            BatchState(
                edits = mapOf("ALBUM" to listOf("Album"), "GENRE" to listOf("Pop", "Rock")),
                customKeys = listOf("MOOD"),
                tools = tools,
            )
        pending().apply {
            saveFields(state)
            saveStage(BatchStage.Review)
        }

        val restored = pending().restore()

        assertEquals(state.edits, restored.edits)
        assertEquals(listOf("MOOD"), restored.customKeys)
        assertEquals(tools, restored.tools)
        assertEquals(BatchStage.Review, restored.stage)
    }

    @Test
    fun `nothing saved restores nothing`() {
        val restored = pending().restore()

        assertTrue(restored.edits.isEmpty())
        assertTrue(restored.customKeys.isEmpty())
        assertNull(restored.tools)
        assertTrue(restored.excluded.isEmpty())
        assertNull(restored.stage)
        assertFalse(restored.coverRemoved)
        assertNull(restored.coverMime)
    }

    @Test
    fun `excluded songs are kept as indices and come back as their URIs`() {
        pending().saveExcluded(setOf("content://c", "content://a", "content://gone"))

        assertArrayEquals(intArrayOf(0, 2), savedState.get<IntArray>("batch_excluded"))
        assertEquals(setOf("content://a", "content://c"), pending().restore().excluded)

        pending().saveExcluded(emptySet())
        assertTrue(pending().restore().excluded.isEmpty())
    }

    @Test
    fun `an unreadable saved value is dropped instead of crashing`() {
        savedState["batch_edits"] = "{not json"
        savedState["batch_stage"] = "Gone"

        val restored = pending().restore()

        assertTrue(restored.edits.isEmpty())
        assertNull(restored.stage)
    }

    @Test
    fun `a picked cover is kept on disk and restored with its type`() = runTest {
        pending().keepCover(byteArrayOf(1, 2, 3), "image/png")

        val restored = pending().restore()
        val picture = pending().restoreCover(restored.coverMime!!)

        assertEquals("image/png", restored.coverMime)
        assertFalse(restored.coverRemoved)
        assertArrayEquals(byteArrayOf(1, 2, 3), picture?.data)
        assertEquals("image/png", picture?.mimeType)
    }

    @Test
    fun `a cover whose cached file was evicted is forgotten`() = runTest {
        pending().keepCover(byteArrayOf(1), "image/png")
        images.evict()

        assertNull(pending().restoreCover("image/png"))
        assertNull(pending().restore().coverMime)
    }

    @Test
    fun `removing the covers is remembered and drops the picked one`() {
        pending().forgetCover(removed = true)

        assertTrue(pending().restore().coverRemoved)
        assertEquals(1, images.forgotten.size)

        pending().forgetCover(removed = false)
        assertFalse(pending().restore().coverRemoved)
    }

    @Test
    fun `clearing forgets everything the batch had pending`() {
        pending().apply {
            saveFields(BatchState(edits = mapOf("ALBUM" to listOf("Album"))))
            saveExcluded(setOf("content://b"))
            saveStage(BatchStage.Review)
            forgetCover(removed = true)
        }

        pending().clear()
        val restored = pending().restore()

        assertTrue(restored.edits.isEmpty())
        assertTrue(restored.excluded.isEmpty())
        assertNull(restored.stage)
        assertFalse(restored.coverRemoved)
    }

    @Test
    fun `the cache files belong to one session that survives the process`() {
        pending().release()
        pending().release()

        assertEquals(2, images.forgotten.size)
        assertEquals(1, images.forgotten.toSet().size)
    }
}

private class FakeCoverReader : CoverReader {
    private val kept = mutableMapOf<String, ByteArray>()
    val forgotten = mutableListOf<String>()

    override suspend fun read(uri: String): Pair<ByteArray, String>? = null

    override suspend fun keep(session: String, bytes: ByteArray) {
        kept[session] = bytes
    }

    override suspend fun kept(session: String): ByteArray? = kept[session]

    override fun forget(session: String) {
        forgotten += session
        kept.remove(session)
    }

    fun evict() = kept.clear()
}
