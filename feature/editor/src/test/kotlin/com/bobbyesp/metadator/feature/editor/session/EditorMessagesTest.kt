/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.session

import com.bobbyesp.metadator.core.domain.save.RestoreOutcome
import com.bobbyesp.metadator.core.domain.save.SaveOutcome
import com.bobbyesp.metadator.feature.editor.FakeStrings
import com.bobbyesp.metadator.feature.editor.R
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.lyrics.api.Lyrics
import com.bobbyesp.metadator.lyrics.api.LyricsResult
import com.bobbyesp.metadator.tags.api.backup.BackupId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorMessagesTest {
    private val strings = FakeStrings()
    private val messages = EditorMessages(strings)

    private fun text(id: Int, vararg args: Any) = strings.get(id, *args)

    @Test
    fun `a clean save offers to undo`() {
        var undone = false

        val message = messages.saved(SaveOutcome.Saved(BackupId(1))) { undone = true }

        assertEquals(text(R.string.saved), message.text)
        assertEquals(text(R.string.undo), message.actionLabel)
        message.onAction!!()
        assertTrue(undone)
    }

    @Test
    fun `a save that dropped fields names them`() {
        val message =
            messages.saved(
                SaveOutcome.Saved(BackupId(1), notStored = setOf("MOOD"), coverNotStored = true)
            ) {}

        assertTrue(
            message.text.startsWith(text(R.string.saved_some_unsupported).substringBefore("|"))
        )
        assertTrue("MOOD" in message.text)
    }

    @Test
    fun `a save that wrote nothing says nothing unless something went wrong`() {
        assertNull(messages.notSaved(SaveOutcome.NothingToSave) {})
        assertNull(messages.notSaved(SaveOutcome.Saved(BackupId(1))) {})
        assertEquals(
            text(R.string.write_access_denied),
            messages.notSaved(SaveOutcome.NeedsAccess) {}?.text,
        )
        assertEquals(text(R.string.write_refused), messages.notSaved(SaveOutcome.Refused) {}?.text)
        assertEquals(
            text(R.string.format_unsupported),
            messages.notSaved(SaveOutcome.Unsupported) {}?.text,
        )
    }

    @Test
    fun `a file that is gone can be retried`() {
        var retried = false

        val message = messages.notSaved(SaveOutcome.FileGone) { retried = true }!!

        assertEquals(text(R.string.retry), message.actionLabel)
        message.onAction!!()
        assertTrue(retried)
    }

    @Test
    fun `a failed save says whether the file was put back`() {
        assertEquals(
            text(R.string.save_failed_restored, "io"),
            messages.notSaved(SaveOutcome.Failed("io", restored = true)) {}?.text,
        )
        assertEquals(
            text(R.string.save_failed, "io"),
            messages.notSaved(SaveOutcome.Failed("io", restored = false)) {}?.text,
        )
    }

    @Test
    fun `read only storage has its own message`() {
        assertEquals(
            text(R.string.write_access_read_only),
            messages.notAllowed(AccessResult.ReadOnly).text,
        )
        assertEquals(
            text(R.string.write_access_denied),
            messages.notAllowed(AccessResult.Denied).text,
        )
    }

    @Test
    fun `every undo outcome has a message`() {
        assertEquals(text(R.string.undone), messages.undone(RestoreOutcome.Restored(null)).text)
        assertEquals(
            text(R.string.undo_unavailable),
            messages.undone(RestoreOutcome.BackupGone).text,
        )
        assertEquals(text(R.string.undo_failed), messages.undone(RestoreOutcome.Failed("io")).text)
    }

    @Test
    fun `lyrics found tell if they are synced and can be reverted`() {
        var reverted = false

        val synced =
            messages.lyricsFound(LyricsResult.Found(Lyrics("a", "[00:01.00]a"))) { reverted = true }
        val plain = messages.lyricsFound(LyricsResult.Found(Lyrics("a", null))) {}

        assertEquals(text(R.string.lyrics_found_synced), synced.text)
        assertEquals(text(R.string.lyrics_found_plain), plain.text)
        synced.onAction!!()
        assertTrue(reverted)
    }

    @Test
    fun `lyrics that were not found say why, and found ones say nothing`() {
        assertNull(messages.lyricsMissing(LyricsResult.Found(Lyrics("a", null))))
        assertEquals(
            text(R.string.lyrics_not_found),
            messages.lyricsMissing(LyricsResult.NotFound)?.text,
        )
        assertEquals(text(R.string.offline), messages.lyricsMissing(LyricsResult.Offline)?.text)
        assertNotNull(messages.lyricsMissing(LyricsResult.Failed("x")))
    }
}
