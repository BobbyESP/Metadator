/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.analytics

import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.AudioFormat
import com.bobbyesp.metadator.analytics.api.BatchOperation
import com.bobbyesp.metadator.analytics.api.BatchResult
import com.bobbyesp.metadator.analytics.api.Field
import com.bobbyesp.metadator.analytics.api.SaveKind
import com.bobbyesp.metadator.analytics.api.SaveLevel
import com.bobbyesp.metadator.analytics.api.SaveResult
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.analytics.api.UserProperty
import com.bobbyesp.metadator.analytics.api.ValueOrigin
import com.bobbyesp.metadator.core.domain.FakeBackupStore
import com.bobbyesp.metadator.core.domain.FakeIndexer
import com.bobbyesp.metadator.core.domain.FakeSettings
import com.bobbyesp.metadator.core.domain.FakeTagFiles
import com.bobbyesp.metadator.core.domain.FakeWriteAccess
import com.bobbyesp.metadator.core.domain.batch.BatchEdit
import com.bobbyesp.metadator.core.domain.batch.BatchItem
import com.bobbyesp.metadator.core.domain.batch.BatchProgress
import com.bobbyesp.metadator.core.domain.batch.BatchRunner
import com.bobbyesp.metadator.core.domain.batch.FileNamePattern
import com.bobbyesp.metadator.core.domain.batch.TrackNumbering
import com.bobbyesp.metadator.core.domain.editor.LoadedTrack
import com.bobbyesp.metadator.core.domain.editor.TagDraft
import com.bobbyesp.metadator.core.domain.save.SaveOutcome
import com.bobbyesp.metadator.core.domain.save.SaveTagChangesUseCase
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.tags.api.backup.BackupId
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SaveReportsTest {
    private val analytics = FakeAnalytics()
    private val usage = FakeUsageStore()
    private val settings = FakeSettings()
    private val time = TestTimeSource()

    private val TestScope.saves
        get() = SaveRecorder(analytics, usage, settings, this)

    private fun draft(album: String = "Album") =
        TagDraft(
            TagSnapshot(
                TagMap.of("ALBUM" to listOf(album), "ALBUMARTIST" to listOf("Artist")),
                emptyList(),
            )
        )

    private fun EditReporter.open(id: Long, draft: TagDraft): EditReporter.Visit {
        val ref = ContentRef("content://$id")
        return visit(ref, Source.Library).apply {
            opened(LoadedTrack(ref, track(id, "song.flac"), null, draft.original, null))
        }
    }

    private val saved = SaveOutcome.Saved(BackupId(1))

    @Test
    fun `the first save is reported once, whatever made it`() = runTest {
        val saves = saves
        saves.record(SaveKind.BatchTags, songs = 12)
        runCurrent()
        saves.record(SaveKind.Editor, songs = 1, previousSaves = 0)
        runCurrent()

        assertEquals(
            listOf(AnalyticsEvent.FirstSave(SaveKind.BatchTags)),
            analytics.all<AnalyticsEvent.FirstSave>(),
        )
        assertEquals(UserProperty.Saves(SaveLevel.UpTo5), analytics.properties.last())
    }

    @Test
    fun `a user who saved before there were reports has no first save`() = runTest {
        settings.update { UserSettings(successfulSaves = 30) }
        saves.record(SaveKind.BatchTags, songs = 12)
        runCurrent()

        assertTrue(analytics.all<AnalyticsEvent.FirstSave>().isEmpty())
        assertEquals(UserProperty.Saves(SaveLevel.UpTo100), analytics.properties.single())
    }

    @Test
    fun `a count that cannot be written does not lose the save`() = runTest {
        usage.failing = true
        saves.record(SaveKind.Editor, songs = 1, previousSaves = 0)
        runCurrent()

        assertEquals(
            listOf<AnalyticsEvent>(AnalyticsEvent.SaveComplete(SaveKind.Editor, 1)),
            analytics.events,
        )
    }

    @Test
    fun `a build that reports nothing counts nothing`() = runTest {
        SaveRecorder(FakeAnalytics(isAvailable = false), usage, settings, this)
            .record(SaveKind.Editor, songs = 1)
        runCurrent()

        assertEquals(0, usage.saves)
    }

    @Test
    fun `a saved value is a lookup's only while it is what the lookup gave`() = runTest {
        val reporter = EditReporter(analytics, saves, time)
        val draft = draft()
        val visit = reporter.open(1, draft)
        val found =
            mapOf(
                "TITLE" to listOf("Found"),
                "GENRE" to listOf("Found"),
                "TRACKNUMBER" to listOf("1"),
                "TRACKTOTAL" to listOf("9"),
            )
        visit.suggested(found, ValueOrigin.Lookup)
        val edited = draft.setAll(found).set("GENRE", listOf("Mine")).set("MOOD", listOf("Calm"))

        visit.saved(edited, saved, previousSaves = 0)

        assertEquals(
            mapOf(
                Field.Title to ValueOrigin.Lookup,
                Field.Genre to ValueOrigin.Manual,
                Field.Track to ValueOrigin.Lookup,
                Field.Custom to ValueOrigin.Manual,
            ),
            analytics.all<AnalyticsEvent.FieldSave>().associate { it.field to it.origin },
        )
        assertEquals(4, analytics.all<AnalyticsEvent.TagSave>().single().fields)
    }

    @Test
    fun `what the format could not hold was not saved`() = runTest {
        val draft = draft()
        val visit = EditReporter(analytics, saves, time).open(1, draft)

        visit.saved(
            draft.set("TITLE", listOf("A")).set("MOOD", listOf("Calm")),
            saved.copy(notStored = setOf("MOOD")),
            previousSaves = 0,
        )

        assertEquals(
            SaveResult.PartlyStored,
            analytics.all<AnalyticsEvent.TagSave>().single().result,
        )
        assertEquals(Field.Title, analytics.all<AnalyticsEvent.FieldSave>().single().field)
    }

    @Test
    fun `a failed save is reported, but saves nothing`() = runTest {
        val draft = draft()
        val visit = EditReporter(analytics, saves, time).open(1, draft)
        val edited = draft.set("TITLE", listOf("A"))
        time += 20.seconds

        visit.saved(edited, SaveOutcome.Failed("disk on fire", restored = true), 0)
        visit.notAllowed(edited, AccessResult.ReadOnly)
        visit.saved(edited, SaveOutcome.NothingToSave, 0)
        runCurrent()

        val attempts = analytics.all<AnalyticsEvent.TagSave>()
        assertEquals(
            listOf(SaveResult.FailedRestored, SaveResult.ReadOnly),
            attempts.map { it.result },
        )
        assertEquals(20.seconds, attempts.first().duration)
        assertEquals(AudioFormat.Flac, attempts.first().format)
        assertTrue(analytics.all<AnalyticsEvent.SaveComplete>().isEmpty())
        assertTrue(analytics.all<AnalyticsEvent.FieldSave>().isEmpty())
    }

    @Test
    fun `songs of one album edited one by one are told`() = runTest {
        val reporter = EditReporter(analytics, saves, time)
        fun save(id: Long, album: String) {
            val draft = draft(album)
            reporter.open(id, draft).saved(draft.set("TITLE", listOf("New $id")), saved, 0)
        }
        save(1, "One")
        save(2, "one ")
        // The same song again is not another song of its album.
        save(2, "One")
        save(3, "Other")

        assertEquals(
            listOf(false, true, false, false),
            analytics.all<AnalyticsEvent.TagSave>().map { it.sameAlbum },
        )
    }

    @Test
    fun `reloading a song does not open it again, and a save starts the clock over`() = runTest {
        val reporter = EditReporter(analytics, saves, time)
        val draft = draft()
        val visit = reporter.open(1, draft)
        time += 5.seconds
        visit.saved(draft.set("TITLE", listOf("A")), saved, 0)
        visit.opened(LoadedTrack(ContentRef("content://1"), null, null, TagSnapshot.Empty, null))
        visit.discarded(draft.set("TITLE", listOf("B")))

        assertEquals(1, analytics.all<AnalyticsEvent.EditorOpen>().size)
        assertEquals(Duration.ZERO, analytics.all<AnalyticsEvent.EditDiscard>().single().duration)
    }

    @Test
    fun `a batch reports what it writes and where each value comes from`() {
        val batch =
            ReportedBatch.tags(
                BatchEdit(
                    fields = mapOf("ARTIST" to listOf("A")),
                    numbering = TrackNumbering(),
                    fileNamePattern = FileNamePattern("{track} - {artist} - {title}"),
                ),
                Source.Album,
                songs = 2,
            )

        assertEquals(
            mapOf(
                Field.Track to ValueOrigin.Numbering,
                Field.Artist to ValueOrigin.Manual,
                Field.Title to ValueOrigin.FileName,
            ),
            batch.fields,
        )
        assertEquals(
            setOf(BatchOperation.Fields, BatchOperation.Numbering, BatchOperation.FileNames),
            batch.operations,
        )
    }

    private fun TestScope.runBatch(
        files: FakeTagFiles,
        refs: List<ContentRef>,
        whileRunning: (BatchRunner) -> Unit = {},
    ): BatchRunner {
        val edit = BatchEdit(fields = mapOf("ALBUM" to listOf("Live")))
        val save =
            SaveTagChangesUseCase(
                files,
                files,
                FakeBackupStore(),
                FakeIndexer(),
                FakeWriteAccess(),
            )
        val runner = BatchRunner(this, save)
        val run =
            BatchReporter(analytics, saves, time = time)
                .start(ReportedBatch.tags(edit, Source.Selection, refs.size))
        runner.start(refs.map { BatchItem(it, "song.mp3") }, edit, run.writing())
        whileRunning(runner)
        advanceUntilIdle()
        return runner
    }

    @Test
    fun `the wait for the user's permission is not part of a batch's duration`() = runTest {
        val reporter = BatchReporter(analytics, saves, time = time)
        val batch = ReportedBatch.lyrics(Source.Album, songs = 2)

        val denied = reporter.start(batch)
        time += 30.seconds
        denied.notAllowed()
        val run = reporter.start(batch)
        time += 30.seconds
        val finished = run.writing()
        time += 2.seconds
        finished(BatchProgress(total = 2, isRunning = false))

        assertEquals(
            listOf(Duration.ZERO, 2.seconds),
            analytics.all<AnalyticsEvent.BatchFinish>().map { it.duration },
        )
    }

    private val refs = List(3) { ContentRef("content://$it") }

    @Test
    fun `a batch reports how it ended, once`() = runTest {
        val files = FakeTagFiles(refs.associateWith { TagSnapshot.Empty })
        runBatch(files, refs + ContentRef("content://gone"))

        val finish = analytics.all<AnalyticsEvent.BatchFinish>().single()
        assertEquals(BatchResult.Partial, finish.result)
        assertEquals(3, finish.saved)
        assertEquals(1, finish.failed)
        assertEquals(
            AnalyticsEvent.SaveComplete(SaveKind.BatchTags, 3),
            analytics.all<AnalyticsEvent.SaveComplete>().single(),
        )
        assertEquals(1, analytics.all<AnalyticsEvent.FieldSave>().size)
    }

    @Test
    fun `a batch stopped before its first song is cancelled, not completed`() = runTest {
        val files = FakeTagFiles(refs.associateWith { TagSnapshot.Empty })
        val runner = runBatch(files, refs) { it.cancel() }

        assertEquals(
            BatchResult.Cancelled,
            analytics.all<AnalyticsEvent.BatchFinish>().single().result,
        )
        assertTrue(analytics.all<AnalyticsEvent.SaveComplete>().isEmpty())
        assertFalse(runner.progress.value!!.isRunning)
    }
}
