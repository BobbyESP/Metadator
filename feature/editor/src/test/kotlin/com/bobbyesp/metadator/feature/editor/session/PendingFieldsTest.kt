/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.session

import androidx.lifecycle.SavedStateHandle
import com.bobbyesp.metadator.core.domain.editor.TagDraft
import com.bobbyesp.metadator.feature.editor.snapshotOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PendingFieldsTest {
    private val savedState = SavedStateHandle()
    private val pending = PendingFields(savedState)
    private val snapshot = snapshotOf("TITLE" to listOf("Old"))

    @Test
    fun `the edited fields come back as lists, multi-value included`() {
        val draft =
            TagDraft(snapshot)
                .setAll(mapOf("TITLE" to listOf("New"), "GENRE" to listOf("Pop", "Rock")))

        pending.save(draft)

        assertEquals(
            mapOf("TITLE" to listOf("New"), "GENRE" to listOf("Pop", "Rock")),
            PendingFields(savedState).restore(),
        )
    }

    @Test
    fun `a draft with no edits saves nothing`() {
        pending.save(TagDraft(snapshot).setAll(mapOf("TITLE" to listOf("New"))))
        pending.save(TagDraft(snapshot))

        assertNull(pending.restore())
    }

    @Test
    fun `clearing forgets the edits`() {
        pending.save(TagDraft(snapshot).setAll(mapOf("TITLE" to listOf("New"))))

        pending.clear()

        assertNull(pending.restore())
    }

    @Test
    fun `unreadable saved text is ignored`() {
        savedState["pending_fields"] = "{broken"

        assertNull(pending.restore())
    }
}
