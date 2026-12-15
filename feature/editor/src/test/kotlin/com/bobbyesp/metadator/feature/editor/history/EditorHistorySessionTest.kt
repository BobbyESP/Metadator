/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.history

import com.bobbyesp.metadator.core.domain.save.EditHistoryEntry
import com.bobbyesp.metadator.core.domain.save.RestoreOutcome
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.feature.editor.EditorEffect
import com.bobbyesp.metadator.feature.editor.EditorState
import com.bobbyesp.metadator.feature.editor.EditorStatus
import com.bobbyesp.metadator.feature.editor.FakeStrings
import com.bobbyesp.metadator.feature.editor.HistoryState
import com.bobbyesp.metadator.feature.editor.R
import com.bobbyesp.metadator.feature.editor.TestRef
import com.bobbyesp.metadator.feature.editor.session.EditorMessages
import com.bobbyesp.metadator.feature.editor.stateOf
import com.bobbyesp.metadator.tags.api.backup.BackupId
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorHistorySessionTest {
    private val strings = FakeStrings()
    private val texts = EditorMessages(strings)
    private val entry = EditHistoryEntry(BackupId(1), 1_000, null, emptyList(), null)

    private var state = stateOf("TITLE" to listOf("Song"))
    private val shown = mutableListOf<UiMessage>()
    private val effects = mutableListOf<EditorEffect>()
    private val undone = mutableListOf<BackupId>()
    private var loads = 0
    private var reloads = 0
    private var history: suspend (TagSnapshot) -> List<EditHistoryEntry> = {
        loads++
        listOf(entry)
    }
    private var restore: suspend (BackupId) -> RestoreOutcome = { RestoreOutcome.Restored(null) }

    private val session =
        EditorHistorySession(
            loadHistory = { history(it) },
            restore = { restore(it) },
            afterRestore = { reloads++ },
            undo = { undone += it },
            messages = texts,
            launch = { onError, block ->
                CoroutineScope(Dispatchers.Unconfined).launch {
                    try {
                        block()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Throwable) {
                        onError(error)
                    }
                }
            },
            current = { state },
            update = { state = state.it() },
            show = { shown += it },
            send = { effects += it },
        )

    private fun text(id: Int) = strings.get(id)

    @Test
    fun `opening lists the saved versions`() {
        session.open()

        assertEquals(listOf(entry), state.history?.entries)
        assertFalse(state.history!!.failed)
    }

    @Test
    fun `opening a file that has not loaded does nothing`() {
        state = EditorState(TestRef)

        session.open()

        assertNull(state.history)
        assertEquals(0, loads)
    }

    @Test
    fun `a history that cannot be read is marked as failed`() {
        history = { error("disk") }

        session.open()

        assertTrue(state.history!!.failed)
        assertNull(state.history!!.entries)
    }

    @Test
    fun `closing hides the sheet`() {
        session.open()

        session.close()

        assertNull(state.history)
    }

    @Test
    fun `a restored version reloads the file, closes the sheet and offers to undo it`() {
        restore = { RestoreOutcome.Restored(BackupId(9)) }
        session.open()

        session.restoreVersion(BackupId(1))

        assertEquals(1, reloads)
        assertNull(state.history?.restoring)
        assertEquals(listOf<EditorEffect>(EditorEffect.CloseHistory), effects)
        val message = shown.single()
        assertEquals(text(R.string.history_restored), message.text)
        assertEquals(text(R.string.undo), message.actionLabel)
        message.onAction!!()
        assertEquals(listOf(BackupId(9)), undone)
    }

    @Test
    fun `a restore that left no earlier version has nothing to undo`() {
        session.open()

        session.restoreVersion(BackupId(1))

        assertNull(shown.single().actionLabel)
        assertNull(shown.single().onAction)
    }

    @Test
    fun `a version that is gone says so and refreshes the list`() {
        restore = { RestoreOutcome.BackupGone }
        session.open()

        session.restoreVersion(BackupId(1))

        assertEquals(text(R.string.undo_unavailable), shown.single().text)
        assertEquals(2, loads)
        assertNull(state.history?.restoring)
        assertTrue(effects.isEmpty())
    }

    @Test
    fun `a file that disappeared closes the sheet and shows the missing file`() {
        restore = { RestoreOutcome.FileGone }
        session.open()

        session.restoreVersion(BackupId(1))

        assertEquals(EditorStatus.NotFound, state.status)
        assertEquals(listOf<EditorEffect>(EditorEffect.CloseHistory), effects)
        assertTrue(shown.isEmpty())
    }

    @Test
    fun `refused writes keep the sheet open and say why`() {
        session.open()
        restore = { RestoreOutcome.NeedsAccess }
        session.restoreVersion(BackupId(1))
        restore = { RestoreOutcome.Refused }
        session.restoreVersion(BackupId(1))
        restore = { RestoreOutcome.Failed("io") }
        session.restoreVersion(BackupId(1))

        assertEquals(
            listOf(
                text(R.string.write_access_denied),
                text(R.string.write_refused),
                text(R.string.history_restore_failed),
            ),
            shown.map { it.text },
        )
        assertNotNull(state.history)
        assertNull(state.history?.restoring)
        assertTrue(effects.isEmpty())
        assertEquals(0, reloads)
    }

    @Test
    fun `an exception while restoring frees the sheet and says it failed`() {
        restore = { error("boom") }
        session.open()

        session.restoreVersion(BackupId(1))

        assertNull(state.history?.restoring)
        assertEquals(text(R.string.history_restore_failed), shown.single().text)
    }

    @Test
    fun `a second restore is ignored while one is running`() {
        state = state.copy(history = HistoryState(entries = listOf(entry), restoring = BackupId(1)))

        session.restoreVersion(BackupId(2))

        assertEquals(BackupId(1), state.history?.restoring)
        assertTrue(shown.isEmpty())
    }
}
