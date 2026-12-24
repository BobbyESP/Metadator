/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.library

import com.bobbyesp.metadator.core.common.StringPool
import com.bobbyesp.metadator.core.domain.editor.TrackPositions
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.library.api.AudioFolder
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.library.api.CachedTrackTags
import com.bobbyesp.metadator.library.api.FileTrackTags
import com.bobbyesp.metadator.library.api.TrackTagCache
import com.bobbyesp.metadator.tags.api.TagReadResult
import com.bobbyesp.metadator.tags.api.TagReader
import com.bobbyesp.metadator.tags.api.model.TagField
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.isEditable
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Wraps [source] to fill in tag fields that Android's media scanner omits (such as FLAC `DATE` as
 * year), so a field only counts as missing once the file itself lacks it.
 *
 * Cached entries are evicted only when a track disappears from [source], so [source] must expose
 * all device songs while user exclusions stay above this wrapper in [ScopedAudioLibrary].
 *
 * During tag reads, emissions are throttled to at most once per [emitInterval] plus a final
 * emission when done, avoiding hundreds of downstream filter, sort, and group passes on large
 * initial scans.
 */
class TagCompletedAudioLibrary(
    private val source: AudioLibrary,
    private val reader: TagReader,
    private val cache: TrackTagCache,
    private val timeSource: TimeSource = TimeSource.Monotonic,
    private val emitInterval: Duration = 1.seconds,
) : AudioLibrary {

    private val known = ConcurrentHashMap<TrackId, KnownTags>()

    private class KnownTags(val cached: CachedTrackTags) {
        /**
         * Reuses the completed [Track] across emissions so unchanged songs do not duplicate memory
         * while the previous list is still displayed.
         */
        @Volatile var completion: Completion? = null
    }

    private class Completion(@Volatile var source: Track, val completed: Track)

    private val restoring = Mutex()
    private var restored = false

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeTracks(): Flow<List<Track>> =
        source.observeTracks().transformLatest { tracks ->
            restore()
            // An empty library is more often a permission not granted yet than every song gone.
            if (tracks.isNotEmpty() && known.isNotEmpty()) {
                val present = HashSet<TrackId>(tracks.size * 2)
                for (track in tracks) present.add(track.id)
                val stale = known.keys.filterTo(ArrayList()) { it !in present }
                if (stale.isNotEmpty()) forget(stale)
            }
            emit(mapCompleted(tracks))
            val unread = tracks.filter(::isUnread)
            if (unread.isEmpty()) return@transformLatest
            var lastEmit = timeSource.markNow()
            var behind = false
            unread.chunked(READ_CHUNK).forEach { chunk ->
                read(chunk)
                behind = true
                if (lastEmit.elapsedNow() >= emitInterval) {
                    emit(mapCompleted(tracks))
                    lastEmit = timeSource.markNow()
                    behind = false
                }
            }
            if (behind) emit(mapCompleted(tracks))
        }

    override fun observeFolders(): Flow<List<AudioFolder>> = source.observeFolders()

    override suspend fun track(id: TrackId): Track? = source.track(id)?.let { completedNow(it) }

    override suspend fun findByRef(ref: ContentRef): Track? =
        source.findByRef(ref)?.let { completedNow(it) }

    override suspend fun refresh() = source.refresh()

    private suspend fun completedNow(track: Track): Track {
        restore()
        if (isUnread(track)) read(listOf(track))
        return completed(track)
    }

    private suspend fun restore() = restoring.withLock {
        if (!restored) {
            cache.all().forEach { known.putIfAbsent(it.id, KnownTags(it)) }
            restored = true
        }
    }

    private fun mapCompleted(tracks: List<Track>): List<Track> =
        ArrayList<Track>(tracks.size).apply {
            for (track in tracks) add(completed(track))
        }

    /**
     * A format the app cannot edit is one TagLib cannot read either, so its file is never opened.
     */
    private fun isUnread(track: Track): Boolean =
        track.isEditable && track.missingFields.isNotEmpty() && tagsOf(track) == null

    private fun tagsOf(track: Track): FileTrackTags? =
        known[track.id]?.cached?.takeIf { it.matches(track) }?.tags

    private fun CachedTrackTags.matches(track: Track): Boolean =
        dateModifiedEpochSeconds == track.dateModifiedEpochSeconds && sizeBytes == track.sizeBytes

    private fun completed(track: Track): Track {
        val entry = known[track.id] ?: return track
        if (!entry.cached.matches(track)) {
            entry.completion = null
            return track
        }
        val reused = entry.completion
        if (reused != null && reused.source == track) {
            // Update the reference to the latest source Track so older query lists can be
            // garbage-collected.
            reused.source = track
            return reused.completed
        }
        val filled = fill(track, entry.cached.tags)
        entry.completion = if (filled === track) null else Completion(track, filled)
        return filled
    }

    private fun fill(track: Track, tags: FileTrackTags): Track {
        val artist = track.artist ?: tags.artist
        val album = track.album ?: tags.album
        val albumArtist = track.albumArtist ?: tags.albumArtist
        val year = track.year ?: tags.year
        val trackNumber = track.trackNumber ?: tags.trackNumber
        val discNumber = track.discNumber ?: tags.discNumber
        val genre = track.genre ?: tags.genre
        if (
            artist == track.artist &&
                album == track.album &&
                albumArtist == track.albumArtist &&
                year == track.year &&
                trackNumber == track.trackNumber &&
                discNumber == track.discNumber &&
                genre == track.genre
        ) {
            return track
        }
        return track.copy(
            artist = artist,
            album = album,
            albumArtist = albumArtist,
            year = year,
            trackNumber = trackNumber,
            discNumber = discNumber,
            genre = genre,
        )
    }

    private suspend fun read(tracks: List<Track>) {
        val settled = mutableListOf<CachedTrackTags>()
        val pool = StringPool()
        for (track in tracks) {
            val result = reader.read(track.ref, includePictures = false)
            val tags = (result as? TagReadResult.Success)?.snapshot?.tags?.toFileTrackTags(pool)
            val entry =
                CachedTrackTags(
                    id = track.id,
                    dateModifiedEpochSeconds = track.dateModifiedEpochSeconds,
                    sizeBytes = track.sizeBytes,
                    tags = tags ?: FileTrackTags(),
                )
            known[track.id] = KnownTags(entry)
            // A file that could not be opened is only remembered until the app restarts.
            if (tags != null || result == TagReadResult.Unsupported) settled += entry
        }
        if (settled.isNotEmpty()) cache.put(settled)
    }

    private suspend fun forget(ids: Collection<TrackId>) {
        if (ids.isEmpty()) return
        ids.forEach { known.remove(it) }
        cache.remove(ids)
    }

    private companion object {
        const val READ_CHUNK = 50
    }
}

internal fun TagMap.toFileTrackTags(pool: StringPool = StringPool()): FileTrackTags =
    FileTrackTags(
        artist = pool.of(joined(TagField.Artist)),
        album = pool.of(first(TagField.Album.key)?.trim()?.ifEmpty { null }),
        albumArtist = pool.of(joined(TagField.AlbumArtist)),
        year =
            (get(TagField.Date.key) + get(YEAR_KEY)).firstNotNullOfOrNull { date ->
                YearPattern.find(date)?.value?.toIntOrNull()?.takeIf { it > 0 }
            },
        trackNumber = position(TagField.TrackNumber),
        discNumber = position(TagField.DiscNumber),
        genre = pool.of(joined(TagField.Genre)),
    )

/** One line for a list row, the way MediaStore reports several values. */
private fun TagMap.joined(field: TagField): String? =
    get(field.key).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { null }

private fun TagMap.position(field: TagField): Int? =
    TrackPositions.read(this, field).number.toIntOrNull()?.takeIf { it > 0 }

private const val YEAR_KEY = "YEAR"
private val YearPattern = Regex("""\d{4}""")
