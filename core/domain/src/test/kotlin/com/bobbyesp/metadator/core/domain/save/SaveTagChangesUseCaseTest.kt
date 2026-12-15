/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.save

import com.bobbyesp.metadator.core.domain.FakeBackupStore
import com.bobbyesp.metadator.core.domain.FakeIndexer
import com.bobbyesp.metadator.core.domain.FakeTagFiles
import com.bobbyesp.metadator.core.domain.FakeWriteAccess
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.tags.api.TagWriteResult
import com.bobbyesp.metadator.tags.api.model.ArtworkChange
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.model.PictureType
import com.bobbyesp.metadator.tags.api.model.TagChanges
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveTagChangesUseCaseTest {
    private val ref = ContentRef("content://media/external/audio/media/1")
    private val front =
        EmbeddedPicture(byteArrayOf(1, 2), "image/jpeg", type = PictureType.FrontCover)
    private val back = EmbeddedPicture(byteArrayOf(3), "image/jpeg", type = PictureType.BackCover)
    private val original =
        TagSnapshot(
            TagMap.of(
                "TITLE" to listOf("Halo"),
                "ARTIST" to listOf("Beyoncé"),
                "REPLAYGAIN_TRACK_GAIN" to listOf("-7.2 dB"),
                "MUSICBRAINZ_TRACKID" to listOf("abc"),
            ),
            listOf(front, back),
        )

    private val files = FakeTagFiles(mapOf(ref to original))
    private val backups = FakeBackupStore()
    private val indexer = FakeIndexer()
    private val access = FakeWriteAccess()
    private val save = SaveTagChangesUseCase(files, files, backups, indexer, access, clock = { 42 })

    @Test
    fun `saving one field keeps every other tag and every picture`() = runTest {
        val outcome = save(ref, TagChanges(fields = mapOf("TITLE" to listOf("Halo (Live)"))))

        assertTrue(outcome is SaveOutcome.Saved)
        val stored = files.files.getValue(ref)
        assertEquals(listOf("Halo (Live)"), stored.tags["TITLE"])
        assertEquals(listOf("-7.2 dB"), stored.tags["REPLAYGAIN_TRACK_GAIN"])
        assertEquals(listOf("abc"), stored.tags["MUSICBRAINZ_TRACKID"])
        assertEquals(listOf(front, back), stored.pictures)
    }

    @Test
    fun `the original is backed up and the file rescanned`() = runTest {
        val outcome =
            save(ref, TagChanges(fields = mapOf("TITLE" to listOf("x")))) as SaveOutcome.Saved

        assertEquals(original, backups.backups.getValue(outcome.backupId).snapshot)
        assertEquals(listOf(ref), indexer.rescanned)
    }

    @Test
    fun `changes apply to the file as it is now, not as the editor read it`() = runTest {
        // Someone else changed the album after the editor opened.
        files.files[ref] =
            original.copy(tags = original.tags.with("ALBUM", listOf("I Am... Sasha Fierce")))

        save(ref, TagChanges(fields = mapOf("TITLE" to listOf("x"))))

        assertEquals(listOf("I Am... Sasha Fierce"), files.files.getValue(ref).tags["ALBUM"])
    }

    @Test
    fun `replacing the cover keeps the back cover`() = runTest {
        val cover = EmbeddedPicture(byteArrayOf(9), "image/png")
        save(ref, TagChanges(artwork = ArtworkChange.Replace(cover)))

        val pictures = files.files.getValue(ref).pictures
        assertEquals(2, pictures.size)
        assertTrue(pictures.first().data.contentEquals(byteArrayOf(9)))
        assertEquals(back, pictures[1])
    }

    @Test
    fun `nothing changed means nothing written`() = runTest {
        assertEquals(SaveOutcome.NothingToSave, save(ref, TagChanges()))
        assertEquals(
            SaveOutcome.NothingToSave,
            save(ref, TagChanges(fields = mapOf("TITLE" to listOf("Halo")))),
        )
        assertTrue(files.writes.isEmpty())
        assertTrue(backups.backups.isEmpty())
    }

    @Test
    fun `needing access the user does not grant writes nothing and keeps no backup`() = runTest {
        files.writeResult = TagWriteResult.NeedsAccess
        access.answer = AccessResult.Denied

        assertEquals(
            SaveOutcome.NeedsAccess,
            save(ref, TagChanges(fields = mapOf("TITLE" to listOf("x")))),
        )
        assertEquals(listOf(ref), access.requests.flatten())
        assertTrue(files.writes.isEmpty())
        assertTrue(backups.backups.isEmpty())
    }

    @Test
    fun `a refused write asks for access and is saved once granted`() = runTest {
        // Android 10 only shows the permission prompt after a refused write.
        files.writeResult = TagWriteResult.NeedsAccess
        access.onGranted = { files.writeResult = null }

        val outcome = save(ref, TagChanges(fields = mapOf("TITLE" to listOf("x"))))

        assertTrue(outcome is SaveOutcome.Saved)
        assertEquals(listOf("x"), files.files.getValue(ref).tags["TITLE"])
        assertEquals(listOf(ref), access.requests.flatten())
        assertEquals(1, backups.backups.size)
    }

    @Test
    fun `a write refused with access granted is refused, not a missing permission`() = runTest {
        files.writeResult = TagWriteResult.NeedsAccess

        val outcome = save(ref, TagChanges(fields = mapOf("TITLE" to listOf("x"))))

        assertEquals(SaveOutcome.Refused, outcome)
        assertEquals(1, access.requests.size)
        assertEquals(original, files.files.getValue(ref))
        assertTrue(backups.backups.isEmpty())
    }

    @Test
    fun `a write that succeeds asks for nothing`() = runTest {
        save(ref, TagChanges(fields = mapOf("TITLE" to listOf("x"))))

        assertTrue(access.requests.isEmpty())
    }

    @Test
    fun `a failed write puts the original back`() = runTest {
        files.failNextWrites = 1

        val outcome = save(ref, TagChanges(fields = mapOf("TITLE" to listOf("x"))))

        assertEquals(SaveOutcome.Failed("disk on fire", restored = true), outcome)
        assertEquals(original, files.files.getValue(ref))
        assertTrue(backups.backups.isEmpty())
    }

    @Test
    fun `a failed write that cannot be undone keeps the backup`() = runTest {
        files.failNextWrites = 2

        val outcome = save(ref, TagChanges(fields = mapOf("TITLE" to listOf("x"))))

        assertEquals(SaveOutcome.Failed("disk on fire", restored = false), outcome)
        assertEquals(1, backups.backups.size)
    }

    @Test
    fun `keys the format drops are reported, the rest stands`() = runTest {
        val limited = FakeTagFiles(mapOf(ref to original), unsupportedKeys = setOf("MOOD"))
        val saveLimited = SaveTagChangesUseCase(limited, limited, backups, indexer, access)

        val outcome =
            saveLimited(
                ref,
                TagChanges(fields = mapOf("MOOD" to listOf("calm"), "TITLE" to listOf("y"))),
            )
                as SaveOutcome.Saved

        assertEquals(setOf("MOOD"), outcome.notStored)
        assertEquals(listOf("y"), limited.files.getValue(ref).tags["TITLE"])
    }

    @Test
    fun `a missing file is reported, not thrown`() = runTest {
        val outcome =
            save(ContentRef("content://gone"), TagChanges(fields = mapOf("TITLE" to listOf("x"))))
        assertEquals(SaveOutcome.FileGone, outcome)
    }

    @Test
    fun `undo restores tags and pictures`() = runTest {
        val outcome =
            save(
                ref,
                TagChanges(
                    fields = mapOf("TITLE" to listOf("x"), "REPLAYGAIN_TRACK_GAIN" to emptyList()),
                    artwork = ArtworkChange.Remove,
                ),
            )
                as SaveOutcome.Saved

        val restore = RestoreBackupUseCase(backups, files, files, indexer, access)
        assertTrue(restore(outcome.backupId) is RestoreOutcome.Restored)
        assertEquals(original, files.files.getValue(ref))
        assertTrue(outcome.backupId !in backups.backups)
    }

    @Test
    fun `reports when a format does not store a cover change`() = runTest {
        val ref = ContentRef("content://audio/9")
        val initial = TagSnapshot(TagMap.of("TITLE" to listOf("Song")), emptyList())
        val files = FakeTagFiles(mutableMapOf(ref to initial))
        val droppingWriter =
            object : com.bobbyesp.metadator.tags.api.TagWriter {
                override suspend fun write(
                    ref: ContentRef,
                    tags: TagMap,
                    pictures: List<EmbeddedPicture>?,
                ): TagWriteResult {
                    // Simulate a format that stores tags but drops pictures silently.
                    files.files[ref] = TagSnapshot(tags, emptyList())
                    return TagWriteResult.Written
                }
            }
        val save =
            SaveTagChangesUseCase(
                files,
                droppingWriter,
                FakeBackupStore(),
                FakeIndexer(),
                FakeWriteAccess(),
            )
        val cover =
            EmbeddedPicture(byteArrayOf(1, 2, 3), "image/jpeg", type = PictureType.FrontCover)

        val outcome = save(ref, TagChanges(artwork = ArtworkChange.Replace(cover)))

        assertTrue(outcome is SaveOutcome.Saved && outcome.coverNotStored)
    }

    @Test
    fun `a failed tag-only write rolls back tags without rewriting pictures`() = runTest {
        val writtenPictures = mutableListOf<List<EmbeddedPicture>?>()
        var attempts = 0
        val recordingWriter =
            object : com.bobbyesp.metadator.tags.api.TagWriter {
                override suspend fun write(
                    ref: ContentRef,
                    tags: TagMap,
                    pictures: List<EmbeddedPicture>?,
                ): TagWriteResult {
                    writtenPictures += pictures
                    return if (attempts++ == 0) TagWriteResult.Failed("io")
                    else TagWriteResult.Written
                }
            }
        val save =
            SaveTagChangesUseCase(
                files,
                recordingWriter,
                FakeBackupStore(),
                FakeIndexer(),
                FakeWriteAccess(),
            )

        val outcome = save(ref, TagChanges(fields = mapOf("TITLE" to listOf("New"))))

        assertEquals(SaveOutcome.Failed("io", restored = true), outcome)
        assertEquals(listOf(null, null), writtenPictures)
    }
}
