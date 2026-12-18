/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.state

import com.bobbyesp.metadator.core.domain.batch.BatchItem
import com.bobbyesp.metadator.core.domain.batch.NumberingOrder
import com.bobbyesp.metadator.core.domain.batch.TrackNumbering
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.feature.batch.review.orderedTargets
import com.bobbyesp.metadator.tags.api.model.ArtworkChange
import com.bobbyesp.metadator.tags.api.model.TagMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchStateTest {
    private fun file(name: String) =
        BatchFile(BatchItem(ContentRef("content://$name"), name), name, null, null, TagMap.of())

    private val one = file("1.mp3")
    private val two = file("2.mp3")
    private val ten = file("10.mp3")
    private val files = listOf(ten, two, one)

    private val state = BatchState(loading = false, files = files, targets = files)
    private val ordered = BatchTools(numbering = TrackNumbering(1, true, NumberingOrder.FileName))

    @Test
    fun `excluding a song takes it out of the targets`() {
        val result = state.withExcluded(two.key, isExcluded = true)

        assertEquals(setOf(two.key), result.excluded)
        assertEquals(listOf(ten, one), result.targets)
    }

    @Test
    fun `including a song again puts it back where it was selected`() {
        val result =
            state.withExcluded(two.key, isExcluded = true).withExcluded(two.key, isExcluded = false)

        assertTrue(result.excluded.isEmpty())
        assertEquals(files, result.targets)
    }

    @Test
    fun `with a numbering order an included song waits for the reorder to take its place`() {
        val sorted = state.copy(tools = ordered, targets = listOf(one, two, ten))

        val excluded = sorted.withExcluded(two.key, isExcluded = true)
        val included = excluded.withExcluded(two.key, isExcluded = false)

        assertEquals(listOf(one, ten), excluded.targets)
        assertEquals(listOf(one, ten), included.targets)
        assertTrue(included.excluded.isEmpty())
    }

    @Test
    fun `excluding every song and including them all again`() {
        val none = state.withAllIncluded(false)

        assertEquals(files.map { it.key }.toSet(), none.excluded)
        assertTrue(none.targets.isEmpty())

        val all = none.withAllIncluded(true)

        assertTrue(all.excluded.isEmpty())
        assertEquals(files, all.targets)
        assertEquals(
            listOf(one),
            state.copy(tools = ordered, targets = listOf(one)).withAllIncluded(true).targets,
        )
    }

    @Test
    fun `resetting drops the edits but keeps the pattern that was typed`() {
        val edited =
            state.copy(
                edits = mapOf("ALBUM" to listOf("Album")),
                cover = ArtworkChange.Remove,
                tools = ordered.copy(pattern = "%artist% - %title%", usePattern = true),
                excluded = setOf(one.key),
                targets = listOf(ten, two),
            )

        val result = edited.reset()

        assertTrue(result.edits.isEmpty())
        assertEquals(ArtworkChange.Unchanged, result.cover)
        assertEquals(BatchTools(pattern = "%artist% - %title%"), result.tools)
        assertTrue(result.excluded.isEmpty())
        assertEquals(files, result.targets)
    }

    @Test
    fun `targets leave out the excluded songs and follow the numbering order`() {
        assertEquals(files, orderedTargets(files, emptySet(), null))
        assertEquals(listOf(ten, one), orderedTargets(files, setOf(two.key), null))
        assertEquals(
            listOf(one, two, ten),
            orderedTargets(files, emptySet(), NumberingOrder.FileName),
        )
        assertEquals(
            listOf(one, ten),
            orderedTargets(files, setOf(two.key), NumberingOrder.FileName),
        )
    }
}
