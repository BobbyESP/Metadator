/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain

import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.library.api.AccessResult
import com.bobbyesp.metadator.library.api.AudioFileInfo
import com.bobbyesp.metadator.library.api.AudioFolder
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.library.api.CachedTrackTags
import com.bobbyesp.metadator.library.api.FileDescription
import com.bobbyesp.metadator.library.api.MediaIndexer
import com.bobbyesp.metadator.library.api.TrackTagCache
import com.bobbyesp.metadator.library.api.WriteAccess
import com.bobbyesp.metadator.lyrics.api.LyricsProvider
import com.bobbyesp.metadator.lyrics.api.LyricsQuery
import com.bobbyesp.metadator.lyrics.api.LyricsResult
import com.bobbyesp.metadator.tags.api.TagReadResult
import com.bobbyesp.metadator.tags.api.TagReader
import com.bobbyesp.metadator.tags.api.TagWriteResult
import com.bobbyesp.metadator.tags.api.TagWriter
import com.bobbyesp.metadator.tags.api.backup.BackupId
import com.bobbyesp.metadator.tags.api.backup.BackupSummary
import com.bobbyesp.metadator.tags.api.backup.BatchId
import com.bobbyesp.metadator.tags.api.backup.PictureSummary
import com.bobbyesp.metadator.tags.api.backup.TagBackup
import com.bobbyesp.metadator.tags.api.backup.TagBackupStore
import com.bobbyesp.metadator.tags.api.model.AudioProperties
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import com.bobbyesp.metadator.tags.api.model.isEditable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update

/**
 * In-memory files mirroring TagLib semantics, where each write replaces the full property map and
 * keys unsupported by the format are silently dropped.
 */
class FakeTagFiles(
    initial: Map<ContentRef, TagSnapshot> = emptyMap(),
    private val unsupportedKeys: Set<String> = emptySet(),
) : TagReader, TagWriter {
    val files = initial.toMutableMap()
    var writeResult: TagWriteResult? = null
    var failNextWrites = 0

    /** Files whose writes are refused until access is granted. */
    val refused = mutableSetOf<ContentRef>()
    val writes = mutableListOf<ContentRef>()
    val reads = mutableListOf<ContentRef>()

    override suspend fun read(ref: ContentRef, includePictures: Boolean): TagReadResult {
        reads += ref
        val snapshot = files[ref] ?: return TagReadResult.NotFound
        return TagReadResult.Success(
            if (includePictures) snapshot else snapshot.copy(pictures = emptyList())
        )
    }

    override suspend fun readAudioProperties(ref: ContentRef) = AudioProperties(1000, 320, 44100, 2)

    override suspend fun write(
        ref: ContentRef,
        tags: TagMap,
        pictures: List<EmbeddedPicture>?,
    ): TagWriteResult {
        writeResult?.let {
            return it
        }
        if (ref in refused) return TagWriteResult.NeedsAccess
        if (failNextWrites > 0) {
            failNextWrites--
            return TagWriteResult.Failed("disk on fire")
        }
        val current = files[ref] ?: return TagWriteResult.NotFound
        writes += ref
        val stored = TagMap.of(tags.toMap().filterKeys { it !in unsupportedKeys })
        files[ref] = TagSnapshot(stored, pictures ?: current.pictures)
        return TagWriteResult.Written
    }
}

class FakeBackupStore : TagBackupStore {
    val backups = mutableMapOf<BackupId, TagBackup>()
    private var nextId = 1L

    override suspend fun save(
        ref: ContentRef,
        snapshot: TagSnapshot,
        createdAtMillis: Long,
        batch: BatchId?,
    ): BackupId {
        val id = BackupId(nextId++)
        backups[id] = TagBackup(id, ref, snapshot, createdAtMillis)
        if (batch != null) {
            val kept = batches.getOrPut(batch, ::mutableSetOf)
            kept += id
            if (kept.size > keptPerBatch) kept.first().let { if (kept.remove(it)) delete(it) }
        }
        return id
    }

    /** The batches released, in order. */
    val released = mutableListOf<BatchId>()
    private val batches = mutableMapOf<BatchId, MutableSet<BackupId>>()

    /** What a store short of space does with the oldest backups of a batch. */
    var keptPerBatch = Int.MAX_VALUE

    override suspend fun kept(batch: BatchId) = batches[batch].orEmpty().toSet()

    override suspend fun release(batch: BatchId) {
        batches.remove(batch)
        released += batch
    }

    override suspend fun load(id: BackupId) = backups[id]

    override suspend fun history(ref: ContentRef) =
        backups.values
            .filter { it.ref == ref }
            .map { backup ->
                BackupSummary(
                    id = backup.id,
                    ref = backup.ref,
                    tags = backup.snapshot.tags,
                    pictures = backup.snapshot.pictures.map(PictureSummary::of),
                    createdAtMillis = backup.createdAtMillis,
                    coverPreview = backup.snapshot.frontCover,
                )
            }

    override suspend fun delete(id: BackupId) {
        backups.remove(id)
    }

    override suspend fun clear() = backups.clear()
}

class FakeIndexer : MediaIndexer {
    val rescanned = mutableListOf<ContentRef>()

    override suspend fun rescan(refs: List<ContentRef>) {
        rescanned += refs
    }
}

/**
 * The user's answers to write-access prompts. [onGranted] is what a granted prompt changes about
 * the files, as Android 10's per-file prompt lets a refused write through.
 */
class FakeWriteAccess(var answer: AccessResult = AccessResult.Granted) : WriteAccess {
    val requests = mutableListOf<List<ContentRef>>()
    var onGranted: (List<ContentRef>) -> Unit = {}

    override suspend fun canWrite(refs: List<ContentRef>) = false

    override suspend fun request(refs: List<ContentRef>): AccessResult {
        requests += refs
        val given = answer
        if (given == AccessResult.Granted) onGranted(refs)
        return given
    }
}

class FakeLibrary(initial: List<Track> = emptyList()) : AudioLibrary {
    val tracks = MutableStateFlow(initial)

    /** How many times a list of songs was asked for. */
    var trackCollections = 0
        private set

    override fun observeTracks(): Flow<List<Track>> = tracks.onStart { trackCollections++ }

    override fun observeFolders(): Flow<List<AudioFolder>> = tracks.map { all ->
        all.groupBy { it.folder }
            .mapNotNull { (path, songs) ->
                path?.let { AudioFolder(it, songs.size, songs.count { song -> song.isEditable }) }
            }
    }

    override suspend fun track(id: TrackId) = tracks.value.firstOrNull { it.id == id }

    override suspend fun findByRef(ref: ContentRef) = tracks.value.firstOrNull { it.ref == ref }

    override suspend fun refresh() = Unit
}

class FakeTrackTagCache(initial: List<CachedTrackTags> = emptyList()) : TrackTagCache {
    val entries = initial.associateByTo(mutableMapOf()) { it.id }

    override suspend fun all() = entries.values.toList()

    override suspend fun put(entries: List<CachedTrackTags>) {
        entries.forEach { this.entries[it.id] = it }
    }

    override suspend fun remove(ids: Collection<TrackId>) {
        ids.forEach(entries::remove)
    }
}

class FakeSettings(initial: UserSettings = UserSettings()) : SettingsRepository {
    override val settings = MutableStateFlow(initial)

    override suspend fun update(transform: (UserSettings) -> UserSettings) {
        settings.update(transform)
    }
}

/** Answers each query from [answers], taking [latencyMs] of virtual time to do so. */
class FakeLyricsProvider(
    private val latencyMs: Long = 0,
    private val answers: (LyricsQuery) -> LyricsResult,
) : LyricsProvider {
    override val displayName = "Fake"
    val queries = mutableListOf<LyricsQuery>()
    var maxInFlight = 0
        private set

    private var inFlight = 0

    override suspend fun find(query: LyricsQuery): LyricsResult {
        queries += query
        maxInFlight = maxOf(maxInFlight, ++inFlight)
        try {
            delay(latencyMs)
        } finally {
            inFlight--
        }
        return answers(query)
    }
}

class FakeFileInfo(private val names: Map<ContentRef, String> = emptyMap()) : AudioFileInfo {
    override suspend fun describe(ref: ContentRef) =
        names[ref]?.let { FileDescription(it, null, null, null, null) }
}
