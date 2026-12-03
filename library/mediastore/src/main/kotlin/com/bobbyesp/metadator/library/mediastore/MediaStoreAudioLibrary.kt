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
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.library.api.AudioFolder
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.library.api.AudioQuery
import com.bobbyesp.metadator.tags.api.EditableFormats
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The device's songs, from MediaStore. [query] says which audio counts as a song and can change
 * while the library is observed: the list follows it without waiting for MediaStore to change.
 */
class MediaStoreAudioLibrary(
    private val context: Context,
    private val dispatchers: AppDispatchers,
    private val query: Flow<AudioQuery> = flowOf(AudioQuery()),
) : AudioLibrary {

    private val resolver: ContentResolver
        get() = context.contentResolver

    override fun observeTracks(): Flow<List<Track>> =
        whenChanged().map { query -> queryTracks(selection = audioSelection(query), args = null) }

    override fun observeFolders(): Flow<List<AudioFolder>> =
        whenChanged().map { query -> queryFolders(audioSelection(query)) }

    /** The query again, each time it changes or MediaStore does. */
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
                    // A save or a scan changes many rows at once: one query for the burst is
                    // enough.
                    .debounce(DEBOUNCE_MS.milliseconds),
            ) { query, _ ->
                query
            }
            .conflate()
            .flowOn(dispatchers.io)

    override suspend fun track(id: TrackId): Track? =
        withContext(dispatchers.io) {
            queryTracks("${MediaStore.Audio.Media._ID} = ?", arrayOf(id.value.toString()))
                .firstOrNull()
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
     * Reads only what a count needs: the folder, and the name and MIME type that say whether the
     * app can edit the file, by the same rule the song lists follow.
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
        resolver.query(AudioCollection, projection.toTypedArray(), selection, null, null)?.use {
            cursor ->
            while (cursor.moveToNext()) {
                val folder = cursor.folder() ?: continue
                all.merge(folder, 1, Int::plus)
                val name = cursor.string(MediaStore.Audio.Media.DISPLAY_NAME).orEmpty()
                val mimeType = cursor.string(MediaStore.Audio.Media.MIME_TYPE)
                if (EditableFormats.canEditFile(name, mimeType))
                    editable.merge(folder, 1, Int::plus)
            }
        }
        return all.map { (path, count) -> AudioFolder(path, count, editable[path] ?: 0) }
    }

    private fun queryTracks(selection: String, args: Array<String>?): List<Track> {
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
        return resolver
            .query(AudioCollection, projection.toTypedArray(), selection, args, null)
            ?.use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.toTrack()) } }
            .orEmpty()
    }

    private fun Cursor.toTrack(): Track {
        val id = long(MediaStore.Audio.Media._ID)!!
        val albumId = long(MediaStore.Audio.Media.ALBUM_ID) ?: 0
        // MediaStore packs the disc into the thousands: 2005 is disc 2, track 5.
        val packedTrack = int(MediaStore.Audio.Media.TRACK)
        val discColumn =
            string(MediaStore.Audio.Media.DISC_NUMBER)?.substringBefore('/')?.toIntOrNull()
        val displayName = string(MediaStore.Audio.Media.DISPLAY_NAME).orEmpty()
        return Track(
            id = TrackId(id),
            ref = ContentRef(ContentUris.withAppendedId(AudioCollection, id).toString()),
            title =
                string(MediaStore.Audio.Media.TITLE)?.ifBlank { null }
                    ?: displayName.substringBeforeLast('.'),
            artist = string(MediaStore.Audio.Media.ARTIST).known(),
            album = string(MediaStore.Audio.Media.ALBUM).known(),
            albumArtist = string(MediaStore.Audio.Media.ALBUM_ARTIST).known(),
            albumId = albumId,
            durationMs = long(MediaStore.Audio.Media.DURATION) ?: 0,
            trackNumber = packedTrack?.rem(1000)?.takeIf { it > 0 },
            discNumber = discColumn ?: packedTrack?.div(1000)?.takeIf { it > 0 },
            year = int(MediaStore.Audio.Media.YEAR)?.takeIf { it > 0 },
            genre = string(MediaStore.Audio.Media.GENRE).known(),
            mimeType = string(MediaStore.Audio.Media.MIME_TYPE),
            sizeBytes = long(MediaStore.Audio.Media.SIZE) ?: 0,
            displayName = displayName,
            folder = folder(),
            dateAddedEpochSeconds = long(MediaStore.Audio.Media.DATE_ADDED) ?: 0,
            dateModifiedEpochSeconds = long(MediaStore.Audio.Media.DATE_MODIFIED) ?: 0,
            artworkRef =
                ContentRef(ContentUris.withAppendedId(AlbumArtCollection, albumId).toString()),
        )
    }

    private fun Cursor.folder(): String? =
        string(MediaStore.Audio.Media.RELATIVE_PATH)
            ?: string(DATA_COLUMN)?.let { relativeFolder(it) }

    private fun Cursor.index(column: String): Int? =
        getColumnIndex(column).takeIf { it >= 0 && !isNull(it) }

    private fun Cursor.string(column: String): String? = index(column)?.let { getString(it) }

    private fun Cursor.long(column: String): Long? = index(column)?.let { getLong(it) }

    private fun Cursor.int(column: String): Int? = index(column)?.let { getInt(it) }

    /** MediaStore spells "no value" as `<unknown>`. */
    private fun String?.known(): String? =
        this?.takeIf { it.isNotBlank() && it != MediaStore.UNKNOWN_STRING }

    private fun relativeFolder(path: String): String {
        val root = Environment.getExternalStorageDirectory().absolutePath.trimEnd('/') + "/"
        return path.removePrefix(root).substringBeforeLast('/', "") + "/"
    }

    companion object {
        val AudioCollection: Uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        private val AlbumArtCollection: Uri = "content://media/external/audio/albumart".toUri()

        /** The file path column: deprecated, and only read where nothing replaces it (API < 29). */
        internal const val DATA_COLUMN = "_data"
        private const val DEBOUNCE_MS = 300L
        private const val SCAN_TIMEOUT_MS = 30_000L
    }
}

/**
 * The MediaStore id of [uri]: its own for a MediaStore URI, and the one of the same file for a
 * document another app handed over, when the system can tell (Android 10+).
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
