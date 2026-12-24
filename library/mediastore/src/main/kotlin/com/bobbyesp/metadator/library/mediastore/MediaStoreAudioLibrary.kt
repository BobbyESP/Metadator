/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.library.mediastore

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.database.Cursor
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.MediaStore
import androidx.core.net.toUri
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.common.StringPool
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.library.api.AudioFolder
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.library.api.AudioQuery
import com.bobbyesp.metadator.tags.api.model.EditableFormats
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Queries and observes the device's audio library through MediaStore. Changes to [query] re-emit
 * immediately without waiting for a MediaStore update.
 *
 * @param onCounted receives how many songs a list is about to hold, before any of them is read.
 */
class MediaStoreAudioLibrary(
    private val context: Context,
    private val dispatchers: AppDispatchers,
    private val query: Flow<AudioQuery> = flowOf(AudioQuery()),
    private val onCounted: (Int) -> Unit = {},
) : AudioLibrary {

    private val resolver: ContentResolver
        get() = context.contentResolver

    override fun observeTracks(): Flow<List<Track>> =
        whenChanged()
            .runningFold(null as List<Track>?) { previous, query ->
                queryAllTracks(audioSelection(query), previous.orEmpty())
            }
            .filterNotNull()
            .distinctUntilChanged { old, new -> old === new }
            .flowOn(dispatchers.io)
            .conflate()

    override fun observeFolders(): Flow<List<AudioFolder>> =
        whenChanged()
            .map { query -> queryFolders(audioSelection(query)) }
            .flowOn(dispatchers.io)
            .conflate()

    @OptIn(FlowPreview::class)
    private fun whenChanged(): Flow<AudioQuery> =
        combine(
                query,
                callbackFlow {
                        val observer =
                            object : ContentObserver(Handler(Looper.getMainLooper())) {
                                override fun onChange(selfChange: Boolean) {
                                    trySend(Unit)
                                }
                            }
                        resolver.registerContentObserver(AudioCollection, true, observer)
                        trySend(Unit)
                        awaitClose { resolver.unregisterContentObserver(observer) }
                    }
                    // Debounce bursts from saves or media scans so multiple row updates trigger a
                    // single query.
                    .debounce(DEBOUNCE_MS.milliseconds),
            ) { query, _ ->
                query
            }
            .conflate()

    override suspend fun track(id: TrackId): Track? =
        withContext(dispatchers.io) {
            queryTracks("${MediaStore.Audio.Media._ID} = ?", arrayOf(id.value.toString())) {
                cursor,
                readTrack ->
                if (cursor.moveToFirst()) readTrack() else null
            }
        }

    override suspend fun findByRef(ref: ContentRef): Track? =
        withContext(dispatchers.io) {
            val id = mediaIdOf(context, ref.uri.toUri()) ?: return@withContext null
            track(TrackId(id))
        }

    override suspend fun refresh() {
        val folders =
            listOf(Environment.DIRECTORY_MUSIC, Environment.DIRECTORY_DOWNLOADS)
                .map { Environment.getExternalStoragePublicDirectory(it).absolutePath }
                .toTypedArray()
        withTimeoutOrNull(SCAN_TIMEOUT_MS.milliseconds) {
            suspendCancellableCoroutine { continuation ->
                var pending = folders.size
                MediaScannerConnection.scanFile(context, folders, null) { _, _ ->
                    pending--
                    if (pending == 0 && continuation.isActive) continuation.resume(Unit)
                }
            }
        }
    }

    /**
     * Projects only the columns needed for folder counts (folder path, display name, and MIME type)
     * and applies the same editability rule used by the track list.
     */
    private fun queryFolders(selection: String): List<AudioFolder> {
        val projection = buildList {
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.MIME_TYPE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            } else {
                add(DATA_COLUMN)
            }
        }
        val all = mutableMapOf<String, Int>()
        val editable = mutableMapOf<String, Int>()
        val rootPrefix = legacyStorageRootPrefix()
        resolver.query(AudioCollection, projection.toTypedArray(), selection, null, null)?.use {
            cursor ->
            val columns = FolderColumns(cursor)
            while (cursor.moveToNext()) {
                val folder =
                    cursor.folder(columns.relativePath, columns.data, rootPrefix) ?: continue
                all.merge(folder, 1, Int::plus)
                val name = cursor.stringAt(columns.displayName).orEmpty()
                val mimeType = cursor.stringAt(columns.mimeType)
                if (EditableFormats.canEditFile(name, mimeType))
                    editable.merge(folder, 1, Int::plus)
            }
        }
        return all.map { (path, count) -> AudioFolder(path, count, editable[path] ?: 0) }
    }

    private fun queryAllTracks(selection: String, previous: List<Track>): List<Track> =
        queryTracks(selection, args = null) { cursor, readTrack ->
                onCounted(cursor.count)
                val tracks = TrackListBuilder(previous, expectedSize = cursor.count)
                while (cursor.moveToNext()) tracks.add(readTrack())
                tracks.build()
            }
            .orEmpty()

    /** Runs [read] on the matching rows in id order, with a function that reads the current one. */
    private inline fun <T> queryTracks(
        selection: String,
        args: Array<String>?,
        read: (cursor: Cursor, readTrack: () -> Track) -> T?,
    ): T? {
        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.TRACK)
            add(MediaStore.Audio.Media.YEAR)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            } else {
                add(DATA_COLUMN)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.Audio.Media.ALBUM_ARTIST)
                add(MediaStore.Audio.Media.GENRE)
                add(MediaStore.Audio.Media.DISC_NUMBER)
            }
        }
        val rootPrefix = legacyStorageRootPrefix()
        return resolver
            .query(
                AudioCollection,
                projection.toTypedArray(),
                selection,
                args,
                "${MediaStore.Audio.Media._ID} ASC",
            )
            ?.use { cursor ->
                val columns = TrackColumns(cursor)
                val pool = StringPool()
                read(cursor) { cursor.toTrack(columns, rootPrefix, pool) }
            }
    }

    private fun Cursor.toTrack(
        columns: TrackColumns,
        rootPrefix: String?,
        pool: StringPool,
    ): Track {
        val id = longAt(columns.id)!!
        val albumId = longAt(columns.albumId) ?: 0
        // MediaStore packs the disc number in the thousands place (for example, 2005 is disc 2,
        // track 5).
        val packedTrack = intAt(columns.track)
        val discColumn = stringAt(columns.discNumber)?.substringBefore('/')?.toIntOrNull()
        val displayName = stringAt(columns.displayName).orEmpty()
        return Track(
            id = TrackId(id),
            ref = ContentRef("$AudioCollectionPrefix$id"),
            title =
                stringAt(columns.title)?.ifBlank { null } ?: displayName.substringBeforeLast('.'),
            artist = pool.of(stringAt(columns.artist).known()),
            album = pool.of(stringAt(columns.album).known()),
            albumArtist = pool.of(stringAt(columns.albumArtist).known()),
            albumId = albumId,
            durationMs = longAt(columns.duration) ?: 0,
            trackNumber = packedTrack?.rem(1000)?.takeIf { it > 0 },
            discNumber = discColumn ?: packedTrack?.div(1000)?.takeIf { it > 0 },
            year = intAt(columns.year)?.takeIf { it > 0 },
            genre = pool.of(stringAt(columns.genre).known()),
            mimeType = pool.of(stringAt(columns.mimeType)),
            sizeBytes = longAt(columns.size) ?: 0,
            displayName = displayName,
            folder = pool.of(folder(columns.relativePath, columns.data, rootPrefix)),
            dateAddedEpochSeconds = longAt(columns.dateAdded) ?: 0,
            dateModifiedEpochSeconds = longAt(columns.dateModified) ?: 0,
            artworkRef = pool.of("$ALBUM_ART_COLLECTION_PREFIX$albumId")?.let(::ContentRef),
        )
    }

    private fun Cursor.folder(relativePathCol: Int, dataCol: Int, rootPrefix: String?): String? =
        stringAt(relativePathCol)
            ?: stringAt(dataCol)?.let { relativeFolder(it, rootPrefix.orEmpty()) }

    private fun Cursor.stringAt(column: Int): String? =
        if (column >= 0 && !isNull(column)) getString(column) else null

    private fun Cursor.longAt(column: Int): Long? =
        if (column >= 0 && !isNull(column)) getLong(column) else null

    private fun Cursor.intAt(column: Int): Int? =
        if (column >= 0 && !isNull(column)) getInt(column) else null

    /** MediaStore spells "no value" as `<unknown>`. */
    private fun String?.known(): String? =
        this?.takeIf { it.isNotBlank() && it != MediaStore.UNKNOWN_STRING }

    private fun legacyStorageRootPrefix(): String? =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Environment.getExternalStorageDirectory().absolutePath.trimEnd('/') + "/"
        } else {
            null
        }

    private fun relativeFolder(path: String, rootPrefix: String): String =
        path.removePrefix(rootPrefix).substringBeforeLast('/', "") + "/"

    private class FolderColumns(cursor: Cursor) {
        val displayName = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
        val mimeType = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
        val relativePath =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            } else -1
        val data =
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(DATA_COLUMN)
            } else -1
    }

    private class TrackColumns(cursor: Cursor) {
        val id = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
        val title = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
        val artist = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
        val album = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
        val albumId = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
        val duration = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
        val track = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK)
        val year = cursor.getColumnIndex(MediaStore.Audio.Media.YEAR)
        val mimeType = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
        val size = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
        val displayName = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
        val dateAdded = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
        val dateModified = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
        val relativePath =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            } else -1
        val data =
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(DATA_COLUMN)
            } else -1
        val albumArtist =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST)
            } else -1
        val genre =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                cursor.getColumnIndex(MediaStore.Audio.Media.GENRE)
            } else -1
        val discNumber =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                cursor.getColumnIndex(MediaStore.Audio.Media.DISC_NUMBER)
            } else -1
    }

    companion object {
        val AudioCollection: Uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        private val AudioCollectionPrefix: String = "$AudioCollection/"
        private const val ALBUM_ART_COLLECTION_PREFIX: String =
            "content://media/external/audio/albumart/"

        /** Deprecated file path column, read only on API < 29 where RELATIVE_PATH is absent. */
        internal const val DATA_COLUMN = "_data"
        private const val DEBOUNCE_MS = 300L
        private const val SCAN_TIMEOUT_MS = 30_000L
    }
}

/**
 * Resolves the MediaStore ID for [uri], either directly from a MediaStore URI or via
 * `MediaStore.getMediaUri` on Android 10+ for document URIs handed over by other apps.
 */
internal fun mediaIdOf(context: Context, uri: Uri): Long? {
    if (uri.authority == MediaStore.AUTHORITY) {
        return runCatching { ContentUris.parseId(uri) }.getOrNull()?.takeIf { it >= 0 }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val mediaUri =
            runCatching { MediaStore.getMediaUri(context, uri) }.getOrNull() ?: return null
        return runCatching { ContentUris.parseId(mediaUri) }.getOrNull()
    }
    return null
}

internal fun isMediaStoreUri(uri: Uri): Boolean = uri.authority == MediaStore.AUTHORITY

internal fun hasWriteGrant(context: Context, uri: Uri): Boolean =
    context.checkUriPermission(
        uri,
        Process.myPid(),
        Process.myUid(),
        Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
    ) == PackageManager.PERMISSION_GRANTED

/**
 * The URI to write [uri] through. A document handed over with write access is written as itself.
 * One handed over read-only, or one from the media documents provider, which refuses every write
 * ("Media is read-only"), is written through MediaStore's entry for the same file (Android 10+),
 * since MediaStore can ask the user to let the app change it.
 */
internal fun writeTargetOf(context: Context, uri: Uri): Uri {
    if (isMediaStoreUri(uri)) return uri
    if (uri.authority != MEDIA_DOCUMENTS_AUTHORITY && hasWriteGrant(context, uri)) return uri
    val id = mediaIdOf(context, uri) ?: return uri
    return ContentUris.withAppendedId(MediaStoreAudioLibrary.AudioCollection, id)
}

private const val MEDIA_DOCUMENTS_AUTHORITY = "com.android.providers.media.documents"
