/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.database

import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.tags.api.backup.BackupId
import com.bobbyesp.metadator.tags.api.backup.BatchId
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RoomTagBackupStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private val ref = ContentRef("content://media/1")
    private val batch = BatchId(1)
    private val dao = FakeTagBackupDao()
    private var now = 0L

    @Test
    fun `the newest ordinary backups are kept`() = runTest {
        val store = store()
        val ids = (1..5).map { store.save(it) }

        assertEquals(ids.takeLast(3), storedIds())
    }

    @Test
    fun `a batch and ordinary saves do not push each other out`() = runTest {
        val store = store()
        val before = (1..3).map { store.save(it) }
        val inBatch = (1..10).map { store.save(it, batch) }
        assertEquals(before + inBatch, storedIds())

        val after = (1..5).map { store.save(it) }

        assertEquals(inBatch + after.takeLast(3), storedIds())
        assertEquals(inBatch.toSet(), store.kept(batch))
    }

    @Test
    fun `a released batch shrinks to the history limit with its pictures`() = runTest {
        val store = store()
        val ids = (1..10).map { store.save(it, batch) }
        assertEquals(10, pictureFiles().size)

        store.release(batch)

        assertEquals(ids.takeLast(3), storedIds())
        assertEquals(3, pictureFiles().size)
        assertEquals(emptySet<BackupId>(), store.kept(batch))
    }

    @Test
    fun `releasing a batch leaves the backups of the next one`() = runTest {
        val store = store()
        repeat(5) { store.save(it, batch) }
        val next = (1..5).map { store.save(it, BatchId(2)) }

        store.release(batch)

        assertEquals(next.toSet(), store.kept(BatchId(2)))
    }

    @Test
    fun `identical pictures are stored once and go with their last backup`() = runTest {
        val store = store()
        val ids = (1..4).map { store.save(picture = 7, batch) }
        assertEquals(1, pictureFiles().size)

        ids.dropLast(1).forEach { store.delete(it) }
        assertEquals(1, pictureFiles().size)
        assertEquals(snapshot(7), store.load(ids.last())?.snapshot)

        store.delete(ids.last())
        assertTrue(pictureFiles().isEmpty())
    }

    @Test
    fun `a batch over the space limit drops its oldest backups but never below the history`() =
        runTest {
            val store = store(maxBytes = 5L * PICTURE_BYTES + 1_000)
            val ids = (1..10).map { store.save(it, batch) }
            assertEquals(ids.takeLast(5).toSet(), store.kept(batch))

            val tiny = store(maxBytes = 1)
            val more = (1..10).map { tiny.save(it, batch) }
            assertEquals(more.takeLast(3).toSet(), tiny.kept(batch))
        }

    @Test
    fun `backups never take more than the space left free`() = runTest {
        val store = store(freeSpace = 4L * PICTURE_BYTES + 1_000)
        val ids = (1..10).map { store.save(it, batch) }

        assertEquals(ids.takeLast(4).toSet(), store.kept(batch))
    }

    @Test
    fun `what a dead process left behind goes with the next save`() = runTest {
        val dead = store()
        repeat(10) { dead.save(it, batch) }
        File(folder.root, "pictures/orphan").writeBytes(ByteArray(1))

        val id = store().save(picture = 42)

        assertEquals(3, dao.rows.size)
        assertEquals(id, storedIds().last())
        assertEquals(3, pictureFiles().size)
        assertFalse(File(folder.root, "pictures/orphan").exists())
    }

    @Test
    fun `backups made with their own copies still load and are deleted`() = runTest {
        val own = File(folder.root, "1").apply { mkdirs() }
        File(own, "0").writeBytes(pictureBytes(3))
        dao.insert(
            TagBackupEntity(
                uri = ref.uri,
                createdAt = ++now,
                tagsJson = """{"TITLE":["Song"]}""",
                picturesJson =
                    """[{"file":"0","mimeType":"image/jpeg","description":"","type":"FrontCover"}]""",
            )
        )
        val store = store()

        assertEquals(snapshot(3), store.load(BackupId(1))?.snapshot)
        store.delete(BackupId(1))
        assertNull(store.load(BackupId(1)))
        assertFalse(own.exists())
    }

    @Test
    fun `clearing the history leaves nothing and saving goes on`() = runTest {
        val store = store()
        repeat(5) { store.save(it, batch) }

        store.clear()
        assertTrue(dao.rows.isEmpty())
        assertEquals(emptySet<BackupId>(), store.kept(batch))

        assertNotNull(store.load(store.save(picture = 1, batch)))
    }

    private fun store(maxBytes: Long = Long.MAX_VALUE, freeSpace: Long = Long.MAX_VALUE) =
        RoomTagBackupStore(
            dao,
            TagBackupFiles(folder.root),
            AppDispatchers(io = Dispatchers.Unconfined, default = Dispatchers.Unconfined),
            maxBackups = 3,
            maxBytes = maxBytes,
            freeSpace = { freeSpace },
        )

    private suspend fun RoomTagBackupStore.save(picture: Int, batch: BatchId? = null) =
        save(ref, snapshot(picture), ++now, batch)

    private fun snapshot(picture: Int) =
        TagSnapshot(
            TagMap.of("TITLE" to listOf("Song")),
            listOf(EmbeddedPicture(pictureBytes(picture), "image/jpeg")),
        )

    private fun pictureBytes(picture: Int) = ByteArray(PICTURE_BYTES) { picture.toByte() }

    private fun storedIds() = dao.rows.keys.map(::BackupId)

    private fun pictureFiles() = File(folder.root, "pictures").listFiles().orEmpty().toList()

    private companion object {
        const val PICTURE_BYTES = 10_000
    }
}
