/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.store

import android.app.Instrumentation
import android.content.ContentUris
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.bobbyesp.metadator.core.domain.save.SaveOutcome
import com.bobbyesp.metadator.core.domain.save.SaveTagChangesUseCase
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.library.api.MediaIndexer
import com.bobbyesp.metadator.library.api.WriteAccess
import com.bobbyesp.metadator.lyrics.api.format.Lrc
import com.bobbyesp.metadator.tags.api.TagReadResult
import com.bobbyesp.metadator.tags.api.TagReader
import com.bobbyesp.metadator.tags.api.TagWriteResult
import com.bobbyesp.metadator.tags.api.TagWriter
import com.bobbyesp.metadator.tags.api.backup.TagBackupStore
import com.bobbyesp.metadator.tags.api.model.EditableFormats
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.model.TagChanges
import com.bobbyesp.metadator.tags.api.model.TagField
import com.bobbyesp.metadator.tags.api.model.TagMap
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.koin.core.Koin

/** One of the songs on screen, with the tags its file has once the library is ready. */
internal data class SampleSong(
    val ref: ContentRef,
    val fileName: String,
    val tags: TagMap,
    val lyrics: String?,
    val cover: EmbeddedPicture?,
    val durationMs: Long,
) {
    val title: String
        get() = tags.first(TagField.Title.key).orEmpty()

    val album: String?
        get() = tags.first(TagField.Album.key)
}

/**
 * The developer's songs from `store-music/`, copied into the device's library. Nothing about them
 * is invented, so a screenshot shows what the files hold.
 *
 * @property featured the song shown in the editor and the player
 * @property album the songs of the album edited together
 * @property untaggedTitle what the library calls one of the songs left without tags, for it to have
 *   something to fix
 */
internal class SampleLibrary
private constructor(
    private val koin: Koin,
    private val instrumentation: Instrumentation,
    val featured: SampleSong,
    val album: List<SampleSong>,
    val untaggedTitle: String,
    private val inserted: List<ContentRef>,
) {
    private val reader: TagReader = koin.get()
    private val writer: TagWriter = koin.get()
    private val indexer: MediaIndexer = koin.get()

    /** The songs of the album the lyrics search can find words for. */
    val songsWithLyricsToFind: List<SampleSong>
        get() = album.filter { it.ref != featured.ref && it.lyrics != null }

    fun lyricsOf(title: String): String? =
        (listOf(featured) + album).firstOrNull { it.title.equals(title, ignoreCase = true) }?.lyrics

    /** The library's entries for [songs], in their order. */
    suspend fun tracks(songs: List<SampleSong>): List<Track> {
        val all = koin.get<AudioLibrary>().observeTracks().first()
        return songs.map { song -> all.first { it.id.value == song.ref.mediaId } }
    }

    /**
     * Leaves the featured song as a badly tagged download would be, for the online search to have
     * something to propose.
     */
    suspend fun untidyFeatured() {
        koin.get<TagBackupStore>().clear()
        val untidy =
            UNTIDY_KEYS.fold(featured.tags) { tags, key -> tags.without(key) }
                .with(TagField.Title.key, featured.title.lowercase())
        write(featured.ref, untidy, pictures = null)
        indexer.rescan(listOf(featured.ref))
    }

    /** Puts the featured song back with two real saves, which are what its history shows. */
    suspend fun tidyFeatured() {
        saveFeatured(
            LocalTime.of(9, 12),
            listOf(TagField.Title.key, TagField.AlbumArtist.key, TagField.TrackNumber.key) +
                TagField.TrackTotalKeys,
        )
        saveFeatured(LocalTime.of(9, 36), listOf(TagField.Date.key, TagField.Genre.key))
    }

    private suspend fun saveFeatured(time: LocalTime, keys: List<String>) {
        // A fixed time of day, so that two runs show the same history.
        val at = LocalDate.now().atTime(time).atZone(ZoneId.systemDefault()).toInstant()
        val save =
            SaveTagChangesUseCase(
                reader,
                writer,
                koin.get<TagBackupStore>(),
                indexer,
                koin.get<WriteAccess>(),
                clock = at::toEpochMilli,
            )
        val changes = keys.filter { it in featured.tags }.associateWith { featured.tags[it] }
        val outcome = save(featured.ref, TagChanges(changes))
        check(outcome is SaveOutcome.Saved || outcome == SaveOutcome.NothingToSave) {
            "Couldn't save ${featured.fileName}: $outcome"
        }
    }

    fun remove() {
        val resolver = instrumentation.targetContext.contentResolver
        inserted.forEach { resolver.delete(Uri.parse(it.uri), null, null) }
    }

    private suspend fun write(ref: ContentRef, tags: TagMap, pictures: List<EmbeddedPicture>?) {
        val result = writer.write(ref, tags, pictures)
        check(result == TagWriteResult.Written) { "Couldn't write $ref: $result" }
    }

    companion object {
        private val UNTIDY_KEYS =
            listOf(
                TagField.AlbumArtist.key,
                TagField.Date.key,
                TagField.Genre.key,
                TagField.TrackNumber.key,
            ) + TagField.TrackTotalKeys

        private const val UNTAGGED_SONGS = 3

        suspend fun create(koin: Koin, instrumentation: Instrumentation): SampleLibrary {
            val assets = instrumentation.context.assets
            val files = assets.list("").orEmpty().sorted()
            val songFiles = files.filter {
                it.substringAfterLast('.').lowercase() in EditableFormats.extensions
            }
            require(songFiles.isNotEmpty()) {
                "store-music/ has no songs. See scripts/store/README.md."
            }

            val reader: TagReader = koin.get()
            val writer: TagWriter = koin.get()
            val inserted = mutableListOf<ContentRef>()

            fun insert(asset: String, name: String): ContentRef {
                val resolver = instrumentation.targetContext.contentResolver
                val collection =
                    MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val values =
                    ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MUSIC)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                val uri = checkNotNull(resolver.insert(collection, values)) { "Couldn't add $name" }
                assets.open(asset).use { input ->
                    checkNotNull(resolver.openOutputStream(uri)).use { input.copyTo(it) }
                }
                return ContentRef(uri.toString()).also { inserted += it }
            }

            suspend fun read(ref: ContentRef, name: String): SampleSong {
                val result = reader.read(ref)
                check(result is TagReadResult.Success) { "Couldn't read $name: $result" }
                val lrc = name.substringBeforeLast('.') + ".lrc"
                return SampleSong(
                    ref = ref,
                    fileName = name,
                    tags = result.snapshot.tags,
                    lyrics =
                        if (lrc in files) assets.open(lrc).use { it.reader().readText() }
                        else result.snapshot.tags.first(TagField.Lyrics.key),
                    cover = result.snapshot.frontCover,
                    durationMs = reader.readAudioProperties(ref)?.durationMs ?: 0,
                )
            }

            val songs = songFiles.map { read(insert(it, it), it) }
            val choice =
                if ("store.json" in files) {
                    JSONObject(assets.open("store.json").use { it.reader().readText() })
                } else {
                    JSONObject()
                }

            val albumName =
                choice.optString("album").ifEmpty {
                    songs
                        .filter { it.album != null }
                        .groupBy { it.album.orEmpty() }
                        .entries
                        .maxWithOrNull(
                            compareBy(
                                { it.value.size },
                                { entry -> entry.value.sumOf { it.cover?.data?.size ?: 0 } },
                            )
                        )
                        ?.key
                        .orEmpty()
                }
            val album =
                songs
                    .filter { it.album == albumName }
                    .sortedBy {
                        it.tags.first(TagField.TrackNumber.key)?.substringBefore('/')?.toIntOrNull()
                    }
            require(album.size >= 2) { "store-music/ needs an album with two songs or more." }

            val chosen = choice.optString("song")
            val featured =
                if (chosen.isNotEmpty()) {
                    requireNotNull(songs.firstOrNull { it.fileName == chosen }) {
                        "store.json names a song that is not in store-music/: $chosen"
                    }
                } else {
                    val candidates = songs.filter {
                        it.cover != null && it.lyrics?.let(Lrc::isSynced) == true
                    }
                    val color = candidates.associateWith { checkNotNull(it.cover).colorfulness() }
                    // A cover with color, for the screens about it. Then the fullest tags, since
                    // the online search puts them back, and a song from outside the album, whose
                    // songs then all have lyrics to look for.
                    candidates.maxWithOrNull(
                        compareBy(
                            { color.getValue(it) >= COLORFUL },
                            { song -> UNTIDY_KEYS.count { it in song.tags } },
                            { it.album != albumName },
                            { color.getValue(it) },
                        )
                    )
                }
            require(
                featured != null &&
                    featured.cover != null &&
                    featured.lyrics?.let(Lrc::isSynced) == true &&
                    featured.title.isNotEmpty()
            ) {
                "The featured song needs a title, a cover and synced lyrics (a .lrc beside it)."
            }
            require(album.any { it.ref != featured.ref && it.lyrics != null }) {
                "Another song of \"$albumName\" needs lyrics, for the album's lyrics search to find."
            }

            // The album's other songs go without lyrics, so that there are some to look for.
            val prepared = songs.map { song ->
                val lyrics = song.lyrics
                val tags =
                    when {
                        song.album == albumName && song.ref != featured.ref ->
                            song.tags.without(TagField.Lyrics.key)
                        lyrics != null -> song.tags.with(TagField.Lyrics.key, lyrics)
                        else -> song.tags
                    }
                if (tags != song.tags) {
                    check(writer.write(song.ref, tags, null) == TagWriteResult.Written) {
                        "Couldn't write ${song.fileName}"
                    }
                }
                song.copy(tags = tags)
            }

            // Songs the screens have no other use for lose their tags, and are listed by file name.
            // Those whose names sort first show at the top of the library.
            val untagged =
                songs
                    .filter { it.ref != featured.ref && it.album != albumName }
                    .take(UNTAGGED_SONGS)
            require(untagged.isNotEmpty()) {
                "store-music/ needs a song from outside \"$albumName\", to show without tags."
            }
            untagged.forEach {
                check(writer.write(it.ref, TagMap.Empty, emptyList()) == TagWriteResult.Written) {
                    "Couldn't blank the tags of ${it.fileName}"
                }
            }

            // Published only now, so that the media scanner reads each file as it will stay. It
            // skips one rewritten within a second of the last look that kept its size.
            val published = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            inserted.forEach {
                instrumentation.targetContext.contentResolver.update(
                    Uri.parse(it.uri),
                    published,
                    null,
                    null,
                )
            }
            withTimeout(60_000) {
                koin.get<AudioLibrary>().observeTracks().first { tracks ->
                    val listed = tracks.map { it.id.value }.toSet()
                    inserted.all { it.mediaId in listed }
                }
            }

            val byRef = prepared.associateBy { it.ref }
            return SampleLibrary(
                koin = koin,
                instrumentation = instrumentation,
                featured = byRef.getValue(featured.ref),
                album = album.map { byRef.getValue(it.ref) },
                untaggedTitle = untagged.first().fileName.substringBeforeLast('.'),
                inserted = inserted,
            )
        }

        private const val COLORFUL = 0.15
        private const val SHARP_WIDTH = 600
        private const val SAMPLE_SIDE = 32

        /** How colorful a cover is, from 0 to 1. One too small to stay sharp counts as 0. */
        private fun EmbeddedPicture.colorfulness(): Double {
            val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size)
            if (bitmap == null || bitmap.width < SHARP_WIDTH) return 0.0
            val pixels = IntArray(SAMPLE_SIDE * SAMPLE_SIDE)
            Bitmap.createScaledBitmap(bitmap, SAMPLE_SIDE, SAMPLE_SIDE, true)
                .getPixels(pixels, 0, SAMPLE_SIDE, 0, 0, SAMPLE_SIDE, SAMPLE_SIDE)
            val hsv = FloatArray(3)
            return pixels
                .map {
                    Color.colorToHSV(it, hsv)
                    // Saturation alone calls a nearly black pixel colorful.
                    (hsv[1] * hsv[2]).toDouble()
                }
                .average()
        }

        private val ContentRef.mediaId: Long
            get() = ContentUris.parseId(Uri.parse(uri))
    }
}
