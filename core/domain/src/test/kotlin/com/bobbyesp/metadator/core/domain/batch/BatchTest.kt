/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.batch

import com.bobbyesp.metadator.core.domain.FakeBackupStore
import com.bobbyesp.metadator.core.domain.FakeIndexer
import com.bobbyesp.metadator.core.domain.FakeTagFiles
import com.bobbyesp.metadator.core.domain.FakeWriteAccess
import com.bobbyesp.metadator.core.domain.editor.Position
import com.bobbyesp.metadator.core.domain.save.SaveOutcome
import com.bobbyesp.metadator.core.domain.save.SaveTagChangesUseCase
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.tags.api.TagWriteResult
import com.bobbyesp.metadator.tags.api.TagWriter
import com.bobbyesp.metadator.tags.api.backup.BatchId
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BatchTest {

    @Test
    fun `patterns read tags out of file names`() {
        val pattern = FileNamePattern("{track} - {artist} - {title}")
        assertEquals(
            mapOf(
                "TRACKNUMBER" to listOf("03"),
                "ARTIST" to listOf("AC/DC"),
                "TITLE" to listOf("Back In Black - Live"),
            ),
            pattern.parse("03 - AC/DC - Back In Black - Live.flac"),
        )
        assertNull(pattern.parse("no separators here.mp3"))
    }

    @Test
    fun `patterns format file names from tags`() {
        val tags =
            TagMap.of(
                "ARTIST" to listOf("AC/DC"),
                "TITLE" to listOf("Hells Bells"),
                "TRACKNUMBER" to listOf("1/10"),
            )
        assertEquals(
            "1 - AC_DC - Hells Bells",
            FileNamePattern("{track} - {artist} - {title}").format(tags),
        )
        assertNull(FileNamePattern("{album} - {title}").format(tags))
    }

    @Test
    fun `invalid patterns are recognised`() {
        assertFalse(FileNamePattern("no placeholders").isValid)
        assertFalse(FileNamePattern("{title} {title}").isValid)
        assertFalse(FileNamePattern("{nope}").isValid)
    }

    @Test
    fun `stopping a batch finishes the file being written and leaves the rest alone`() = runTest {
        val refs = (1..3).map { ContentRef("content://$it") }
        val files =
            FakeTagFiles(
                refs.associateWith { TagSnapshot(TagMap.of("TITLE" to listOf("a")), emptyList()) }
            )
        val slowWriter =
            object : TagWriter {
                override suspend fun write(
                    ref: ContentRef,
                    tags: TagMap,
                    pictures: List<EmbeddedPicture>?,
                ): TagWriteResult {
                    delay(100)
                    return files.write(ref, tags, pictures)
                }
            }
        val backups = FakeBackupStore()
        val runner =
            BatchRunner(
                this,
                SaveTagChangesUseCase(files, slowWriter, backups, FakeIndexer(), FakeWriteAccess()),
                backups,
            )

        runner.start(
            refs.map { BatchItem(it, "song.mp3") },
            BatchEdit(fields = mapOf("ALBUM" to listOf("Live"))),
        )
        advanceTimeBy(150)
        runner.cancel()
        advanceUntilIdle()

        val progress = runner.progress.value!!
        assertFalse(progress.isRunning)
        assertTrue(progress.wasCancelled)
        assertEquals(2, progress.saved.size)
        assertEquals(refs.take(2), files.writes)
        assertEquals(2, backups.backups.size)
        assertNull(files.files.getValue(refs[2]).tags["ALBUM"].firstOrNull())
    }

    @Test
    fun `a batch sets common fields, numbers tracks and keeps the rest`() = runTest {
        val refs = (1..3).map { ContentRef("content://$it") }
        val files =
            FakeTagFiles(
                refs.associateWith {
                    TagSnapshot(
                        TagMap.of("TITLE" to listOf(it.uri), "BPM" to listOf("120")),
                        emptyList(),
                    )
                }
            )
        val backups = FakeBackupStore()
        val runner =
            BatchRunner(
                this,
                SaveTagChangesUseCase(files, files, backups, FakeIndexer(), FakeWriteAccess()),
                backups,
            )

        runner.start(
            refs.mapIndexed { index, ref -> BatchItem(ref, "song$index.mp3") },
            BatchEdit(fields = mapOf("ALBUM" to listOf("Live")), numbering = TrackNumbering()),
        )
        advanceUntilIdle()

        val progress = runner.progress.value!!
        assertFalse(progress.isRunning)
        assertEquals(3, progress.saved.size)
        refs.forEachIndexed { index, ref ->
            val tags = files.files.getValue(ref).tags
            assertEquals(listOf("Live"), tags["ALBUM"])
            assertEquals(listOf("${index + 1}/3"), tags["TRACKNUMBER"])
            assertEquals(listOf("120"), tags["BPM"])
            assertEquals(listOf(ref.uri), tags["TITLE"])
        }
    }

    @Test
    fun `each refused file is asked for on its own, and one not granted stays unsaved`() = runTest {
        // Android 10 asks file by file, and only once a write was refused.
        val refs = (1..3).map { ContentRef("content://$it") }
        val files = FakeTagFiles(refs.associateWith { TagSnapshot(TagMap.of(), emptyList()) })
        files.refused += refs
        val access = FakeWriteAccess()
        access.onGranted = { granted ->
            files.refused -= granted.toSet()
            if (access.requests.size == 2) access.answer = AccessResult.Denied
        }
        val backups = FakeBackupStore()
        val save = SaveTagChangesUseCase(files, files, backups, FakeIndexer(), access)
        val runner = BatchRunner(this, save, backups)

        runner.start(
            refs.mapIndexed { index, ref -> BatchItem(ref, "song$index.mp3") },
            BatchEdit(fields = mapOf("ALBUM" to listOf("Live"))),
        )
        advanceUntilIdle()

        val progress = runner.progress.value!!
        assertEquals(refs, access.requests.flatten())
        assertEquals(refs.take(2), progress.saved.map { it.item.ref })
        assertEquals(SaveOutcome.NeedsAccess, progress.results.last().outcome)
    }

    @Test
    fun `backups are released once the finished batch is dismissed`() = runTest {
        val backups = FakeBackupStore()
        val (runner, items) = runnerOfThree(backups)

        runner.start(items, BatchEdit(fields = mapOf("ALBUM" to listOf("Live"))))
        advanceUntilIdle()
        val progress = runner.progress.value!!
        assertEquals(backups.backups.keys.toList(), progress.backups)
        val released = backups.released.size

        runner.clear()
        advanceUntilIdle()
        assertEquals(released + 1, backups.released.size)
    }

    @Test
    fun `backups of a batch dismissed while running are released when it ends`() = runTest {
        val backups = FakeBackupStore()
        val (runner, items) = runnerOfThree(backups)

        runner.start(items, BatchEdit(fields = mapOf("ALBUM" to listOf("Live"))))
        val released = backups.released.size
        runner.clear()
        assertEquals(released, backups.released.size)
        advanceUntilIdle()

        assertEquals(3, runner.progress.value!!.saved.size)
        assertEquals(BatchId(1), backups.released.last())
    }

    @Test
    fun `songs whose backup was dropped do not count as undoable`() = runTest {
        val backups = FakeBackupStore().apply { keptPerBatch = 2 }
        val (runner, items) = runnerOfThree(backups)

        runner.start(items, BatchEdit(fields = mapOf("ALBUM" to listOf("Live"))))
        advanceUntilIdle()

        val progress = runner.progress.value!!
        assertEquals(3, progress.saved.size)
        assertEquals(2, progress.backups.size)
        assertEquals(1, progress.droppedBackups.size)
    }

    private fun TestScope.runnerOfThree(
        backups: FakeBackupStore
    ): Pair<BatchRunner, List<BatchItem>> {
        val refs = (1..3).map { ContentRef("content://$it") }
        val files = FakeTagFiles(refs.associateWith { TagSnapshot(TagMap.of(), emptyList()) })
        val save = SaveTagChangesUseCase(files, files, backups, FakeIndexer(), FakeWriteAccess())
        return BatchRunner(this, save, backups) to refs.map { BatchItem(it, "song.mp3") }
    }

    private fun item(name: String = "song.mp3") = BatchItem(ContentRef("content://$name"), name)

    private fun changes(edit: BatchEdit, tags: TagMap, name: String = "song.mp3") =
        edit.changesFor(item(name), 0, 1, TagSnapshot(tags, emptyList())).fields

    @Test
    fun `find and replace changes each value and writes only what changed`() {
        val tags = TagMap.of("ARTIST" to listOf("Foo feat. Bar", "Baz"), "ALBUM" to listOf("Same"))
        val edit =
            BatchEdit(
                transforms =
                    listOf(FieldTransform.FindReplace(setOf("ARTIST", "ALBUM"), "FEAT.", "ft."))
            )
        assertEquals(mapOf("ARTIST" to listOf("Foo ft. Bar", "Baz")), changes(edit, tags))
    }

    @Test
    fun `regular expressions replace with groups, and a broken one changes nothing`() {
        val tags = TagMap.of("TITLE" to listOf("Song (Remastered 2011)"))
        val strip =
            FieldTransform.FindReplace(
                setOf("TITLE"),
                "\\s*\\(Remastered \\d+\\)",
                "",
                regex = true,
            )
        assertEquals(
            mapOf("TITLE" to listOf("Song")),
            changes(BatchEdit(transforms = listOf(strip)), tags),
        )

        val swap =
            FieldTransform.FindReplace(setOf("TITLE"), "(\\w+) \\((\\w+)", "$2 ($1", regex = true)
        assertEquals(
            listOf("Remastered (Song 2011)"),
            changes(BatchEdit(transforms = listOf(swap)), tags)["TITLE"],
        )

        val broken = FieldTransform.FindReplace(setOf("TITLE"), "(unclosed", "", regex = true)
        assertFalse(broken.isValid)
        assertTrue(BatchEdit(transforms = listOf(broken)).isEmpty)
        assertTrue(changes(BatchEdit(transforms = listOf(broken)), tags).isEmpty())
    }

    @Test
    fun `case changes keep acronyms`() {
        assertEquals("Back In Black (Live)", TextCase.Title.apply("back in black (live)"))
        assertEquals("Highway To Hell By AC/DC", TextCase.Title.apply("highway to hell by AC/DC"))
        assertEquals("Don't stop me now", TextCase.Sentence.apply("DON'T STOP ME NOW"))
        assertEquals("DON'T", TextCase.Upper.apply("don't"))
        val tags = TagMap.of("GENRE" to listOf("hard rock", "Pop"))
        val edit =
            BatchEdit(
                transforms = listOf(FieldTransform.ChangeCase(setOf("GENRE"), TextCase.Title))
            )
        assertEquals(mapOf("GENRE" to listOf("Hard Rock", "Pop")), changes(edit, tags))
    }

    @Test
    fun `copying a field fills only empty ones unless asked otherwise`() {
        val copy = FieldTransform.CopyField("ARTIST", "ALBUMARTIST")
        val empty = TagMap.of("ARTIST" to listOf("A", "B"))
        assertEquals(
            mapOf("ALBUMARTIST" to listOf("A", "B")),
            changes(BatchEdit(transforms = listOf(copy)), empty),
        )
        val filled = empty.with("ALBUMARTIST", listOf("Various"))
        assertTrue(changes(BatchEdit(transforms = listOf(copy)), filled).isEmpty())
        assertEquals(
            listOf("A", "B"),
            changes(BatchEdit(transforms = listOf(copy.copy(onlyIfEmpty = false))), filled)[
                "ALBUMARTIST"],
        )
    }

    @Test
    fun `transforms see the fields set before them`() {
        val edit =
            BatchEdit(
                fields = mapOf("ARTIST" to listOf("new artist")),
                transforms =
                    listOf(
                        FieldTransform.CopyField("ARTIST", "ALBUMARTIST"),
                        FieldTransform.ChangeCase(setOf("ARTIST", "ALBUMARTIST"), TextCase.Title),
                    ),
            )
        assertEquals(
            mapOf("ARTIST" to listOf("New Artist"), "ALBUMARTIST" to listOf("New Artist")),
            changes(edit, TagMap.of("ARTIST" to listOf("old"))),
        )
    }

    @Test
    fun `clean up trims and collapses spaces`() {
        val tags = TagMap.of("ALBUM" to listOf("  Live   at  Wembley "))
        val edit = BatchEdit(transforms = listOf(FieldTransform.CleanUp(setOf("ALBUM"))))
        assertEquals(mapOf("ALBUM" to listOf("Live at Wembley")), changes(edit, tags))
    }

    @Test
    fun `the disc is written the way the format stores positions`() {
        val edit = BatchEdit(disc = Position("1", "2"))
        assertEquals(mapOf("DISCNUMBER" to listOf("1/2")), changes(edit, TagMap.Empty, "a.mp3"))
        assertEquals(
            mapOf("DISCNUMBER" to listOf("1"), "DISCTOTAL" to listOf("2")),
            changes(edit, TagMap.Empty, "a.flac"),
        )
    }

    @Test
    fun `files are numbered by name, number or title`() {
        val files =
            listOf(
                "10 - c.mp3" to
                    TagMap.of(
                        "TRACKNUMBER" to listOf("2"),
                        "DISCNUMBER" to listOf("2"),
                        "TITLE" to listOf("c"),
                    ),
                "2 - b.mp3" to
                    TagMap.of(
                        "TRACKNUMBER" to listOf("5"),
                        "DISCNUMBER" to listOf("1"),
                        "TITLE" to listOf("a"),
                    ),
                "1 - a.mp3" to
                    TagMap.of(
                        "TRACKNUMBER" to listOf("1/9"),
                        "DISCNUMBER" to listOf("1"),
                        "TITLE" to listOf("b"),
                    ),
            )
        fun order(order: NumberingOrder) =
            numberingOrder(files, order, { it.first }, { it.second }).map { it.first }
        assertEquals(listOf("1 - a.mp3", "2 - b.mp3", "10 - c.mp3"), order(NumberingOrder.FileName))
        assertEquals(
            listOf("1 - a.mp3", "2 - b.mp3", "10 - c.mp3"),
            order(NumberingOrder.TrackNumber),
        )
        assertEquals(listOf("2 - b.mp3", "1 - a.mp3", "10 - c.mp3"), order(NumberingOrder.Title))
        assertEquals(files.map { it.first }, order(NumberingOrder.Current))
    }

    @Test
    fun `the summary counts files and keys an edit changes`() {
        val files =
            (0 until 10_000).map { index ->
                item("$index.mp3") to
                    TagMap.of("ALBUM" to listOf(if (index % 2 == 0) "Live" else "Studio"))
            }
        val summary = BatchEdit(fields = mapOf("ALBUM" to listOf("Live"))).summarize(files)
        assertEquals(10_000, summary.songs)
        assertEquals(5_000, summary.changedSongs)
        assertEquals(mapOf("ALBUM" to 5_000), summary.perKey)

        val preview =
            BatchEdit(numbering = TrackNumbering())
                .preview(item(), 1, 3, TagMap.of("TRACKNUMBER" to listOf("7")))
        assertEquals(listOf(FieldChange("TRACKNUMBER", listOf("7"), listOf("2/3"))), preview)
    }

    @Test
    fun `batch progress surfaces songs with unstored fields or cover`() {
        val ok =
            BatchItemResult(
                item("ok.mp3"),
                com.bobbyesp.metadator.core.domain.save.SaveOutcome.Saved(
                    com.bobbyesp.metadator.tags.api.backup.BackupId(1)
                ),
            )
        val missingKey =
            BatchItemResult(
                item("podcast.wav"),
                com.bobbyesp.metadator.core.domain.save.SaveOutcome.Saved(
                    com.bobbyesp.metadator.tags.api.backup.BackupId(2),
                    notStored = setOf("ARTIST"),
                ),
            )
        val missingCover =
            BatchItemResult(
                item("nocover.ogg"),
                com.bobbyesp.metadator.core.domain.save.SaveOutcome.Saved(
                    com.bobbyesp.metadator.tags.api.backup.BackupId(3),
                    coverNotStored = true,
                ),
            )
        val progress =
            BatchProgress(
                total = 3,
                results = listOf(ok, missingKey, missingCover),
                isRunning = false,
            )

        assertEquals(listOf(missingKey, missingCover), progress.partiallyStored)
    }
}
