/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics.editor

import com.bobbyesp.metadator.core.domain.FakeBackupStore
import com.bobbyesp.metadator.core.domain.FakeIndexer
import com.bobbyesp.metadator.core.domain.FakeSettings
import com.bobbyesp.metadator.core.domain.FakeTagFiles
import com.bobbyesp.metadator.core.domain.FakeWriteAccess
import com.bobbyesp.metadator.core.domain.lyrics.LyricsEditorBridge
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.RestoreOutcome
import com.bobbyesp.metadator.core.domain.save.SaveOutcome
import com.bobbyesp.metadator.core.domain.save.SaveTagChangesUseCase
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import com.bobbyesp.metadator.lyrics.api.format.LrcExportOptions
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SaveEditedLyricsUseCaseTest {
    private val ref = ContentRef("content://media/1")
    private val files =
        FakeTagFiles(
            mapOf(
                ref to
                    TagSnapshot(
                        TagMap.of("TITLE" to listOf("Title"), "LYRICS" to listOf("Old")),
                        emptyList(),
                    )
            )
        )
    private val backups = FakeBackupStore()
    private val access = FakeWriteAccess()
    private val bridge = LyricsEditorBridge()
    private val settings = FakeSettings(UserSettings(successfulSaves = 4))
    private val lyrics =
        SaveEditedLyricsUseCase(
            SaveTagChangesUseCase(files, files, backups, FakeIndexer(), access),
            RestoreBackupUseCase(backups, files, files, FakeIndexer(), access),
            access,
            bridge,
            settings,
        )
    private val synced = SongLyrics.parseToDocument("[00:01.00]New line")

    private suspend fun save(doc: LyricsDocument) =
        lyrics.save(ref, doc, LyricsFormat.StandardLrc, LrcExportOptions())

    private fun TestScope.nextSavedFile() = async {
        bridge.savedFiles.first()
    }
        .also { runCurrent() }

    @Test
    fun `saving writes only the lyrics, counts the save and tells the player`() = runTest {
        val saved = nextSavedFile()
        val result = save(synced) as LyricsSaveResult.Done

        assertTrue(result.outcome is SaveOutcome.Saved)
        assertEquals(4, result.previousSaves)
        assertEquals(5, settings.settings.value.successfulSaves)
        assertEquals(listOf("[00:01.00]New line"), files.files.getValue(ref).tags["LYRICS"])
        assertEquals(listOf("Title"), files.files.getValue(ref).tags["TITLE"])
        assertEquals(ref, saved.await())
    }

    @Test
    fun `lyrics that write out empty remove the tag`() = runTest {
        save(LyricsDocument())
        assertFalse("LYRICS" in files.files.getValue(ref).tags.toMap())
    }

    @Test
    fun `nothing is written without write access`() = runTest {
        access.answer = AccessResult.Denied

        assertEquals(LyricsSaveResult.NotAllowed(AccessResult.Denied), save(synced))
        assertTrue(files.writes.isEmpty())
        assertEquals(4, settings.settings.value.successfulSaves)
    }

    @Test
    fun `an unchanged file is not counted as a save`() = runTest {
        save(synced)
        val again = save(synced) as LyricsSaveResult.Done

        assertEquals(SaveOutcome.NothingToSave, again.outcome)
        assertEquals(null, again.previousSaves)
        assertEquals(5, settings.settings.value.successfulSaves)
    }

    @Test
    fun `undo restores the lyrics the save replaced`() = runTest {
        val outcome = (save(synced) as LyricsSaveResult.Done).outcome as SaveOutcome.Saved

        assertTrue(lyrics.undo(ref, outcome.backupId) is RestoreOutcome.Restored)
        assertEquals(listOf("Old"), files.files.getValue(ref).tags["LYRICS"])
    }

    @Test
    fun `applying hands the lyrics to the Tag Editor without writing`() = runTest {
        val delivered = async { bridge.editorResults.first() }.also { runCurrent() }
        lyrics.apply(ref, synced, LyricsFormat.StandardLrc, LrcExportOptions())

        assertEquals("[00:01.00]New line", delivered.await().formattedLyrics)
        assertTrue(files.writes.isEmpty())
    }
}
