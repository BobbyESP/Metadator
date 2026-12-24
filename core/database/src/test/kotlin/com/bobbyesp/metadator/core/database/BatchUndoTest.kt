/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.database

import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.domain.batch.BatchEdit
import com.bobbyesp.metadator.core.domain.batch.BatchItem
import com.bobbyesp.metadator.core.domain.batch.BatchProgress
import com.bobbyesp.metadator.core.domain.batch.BatchRunner
import com.bobbyesp.metadator.core.domain.lyrics.batch.ExistingLyrics
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsEntry
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsOutcome
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsStatus
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsTarget
import com.bobbyesp.metadator.core.domain.lyrics.batch.startWritingLyrics
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.SaveTagChangesUseCase
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.tags.api.backup.BackupId
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.model.PictureType
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Batches larger than the history limit, run and undone over the real backup store. */
@OptIn(ExperimentalCoroutinesApi::class)
class BatchUndoTest {
    @get:Rule val folder = TemporaryFolder()

    private val refs = (1..SONGS).map { ContentRef("content://media/$it") }
    private val originals = refs.associateWith { ref ->
        val album = refs.indexOf(ref) / 10
        TagSnapshot(
            TagMap.of("TITLE" to listOf(ref.uri), "ALBUM" to listOf("Album $album")),
            listOf(
                EmbeddedPicture(
                    ByteArray(1_000) { album.toByte() },
                    "image/jpeg",
                    type = PictureType.FrontCover,
                )
            ),
        )
    }

    @Test
    fun `undoing a tag batch larger than the history restores every song`() = runTest {
        val h = Harness(this)

        h.runner.start(
            refs.map { BatchItem(it, "song.mp3") },
            BatchEdit(fields = mapOf("ALBUM" to listOf("Changed"))),
        )
        advanceUntilIdle()

        h.assertUndoRestoresEverything()
    }

    @Test
    fun `undoing a lyrics batch larger than the history restores every song`() = runTest {
        val h = Harness(this)

        h.runner.startWritingLyrics(
            refs.map {
                LyricsEntry(
                    LyricsTarget(
                        item = BatchItem(it, "song.mp3"),
                        title = it.uri,
                        artist = null,
                        query = null,
                        existing = ExistingLyrics.None,
                    ),
                    LyricsStatus.Done(LyricsOutcome.FoundPlain),
                )
            },
            lyricsOf = { "words" },
        )
        advanceUntilIdle()

        h.assertUndoRestoresEverything()
    }

    private inner class Harness(scope: TestScope) {
        private val io = StandardTestDispatcher(scope.testScheduler)
        private var now = 0L
        val files = FakeTagFiles(originals)
        val store =
            RoomTagBackupStore(
                FakeTagBackupDao(),
                TagBackupFiles(folder.root),
                AppDispatchers(io = io, default = io),
            )
        val runner =
            BatchRunner(
                scope as CoroutineScope,
                SaveTagChangesUseCase(files, files, store, NoIndexer, GrantedAccess) { ++now },
                store,
            )
        private val restore =
            RestoreBackupUseCase(store, files, files, NoIndexer, GrantedAccess) { ++now }

        suspend fun assertUndoRestoresEverything() {
            val progress: BatchProgress = runner.progress.value!!
            assertEquals(SONGS, progress.saved.size)
            refs.forEach { assertNotEquals(originals[it], files.files[it]) }

            assertEquals(emptySet<BackupId>(), progress.droppedBackups)

            progress.backups.forEach { restore(it) }

            val notRestored = refs.count { files.files[it] != originals[it] }
            assertEquals("songs not restored", 0, notRestored)
        }
    }

    private companion object {
        const val SONGS = 250
    }
}
