/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.database

import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.library.api.CachedTrackTags
import com.bobbyesp.metadator.library.api.FileTrackTags
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class RoomTrackTagCacheTest {
    private class FakeDao : TrackTagsDao {
        val rows = sortedMapOf<Long, TrackTagsEntity>()

        override suspend fun after(id: Long, limit: Int) =
            rows.values.filter { it.trackId > id }.take(limit)

        override suspend fun upsert(rows: List<TrackTagsEntity>) = rows.forEach {
            this.rows[it.trackId] = it
        }

        override suspend fun delete(ids: List<Long>) = ids.forEach { rows.remove(it) }
    }

    private fun entries(count: Int) =
        (1L..count).map { id ->
            CachedTrackTags(
                id = TrackId(id),
                dateModifiedEpochSeconds = id,
                sizeBytes = 10,
                tags = FileTrackTags(artist = String(charArrayOf('A', 'B')), year = 2020),
            )
        }

    @Test
    fun `every entry is read back however many pages they take`() = runBlocking {
        for (count in listOf(0, 1, 2_000, 4_500)) {
            val cache = RoomTrackTagCache(FakeDao())
            cache.put(entries(count))
            assertEquals(entries(count), cache.all())
        }
    }

    @Test
    fun `songs of one artist share its name`() = runBlocking {
        val cache = RoomTrackTagCache(FakeDao())
        cache.put(entries(2))
        val (first, second) = cache.all()
        assertSame(first.tags.artist, second.tags.artist)
    }
}
