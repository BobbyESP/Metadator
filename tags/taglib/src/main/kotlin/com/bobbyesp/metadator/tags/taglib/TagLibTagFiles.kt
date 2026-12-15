/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.tags.taglib

import android.os.ParcelFileDescriptor
import android.system.Os
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.WriteMode
import com.bobbyesp.metadator.library.api.AccessMode
import com.bobbyesp.metadator.library.api.AudioFileOpener
import com.bobbyesp.metadator.library.api.OpenResult
import com.bobbyesp.metadator.library.api.OpenedAudioFile
import com.bobbyesp.metadator.tags.api.TagReadResult
import com.bobbyesp.metadator.tags.api.TagReader
import com.bobbyesp.metadator.tags.api.TagWriteResult
import com.bobbyesp.metadator.tags.api.TagWriter
import com.bobbyesp.metadator.tags.api.WriteSafetySettings
import com.bobbyesp.metadator.tags.api.model.AudioProperties
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.model.PictureType
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import com.kyant.taglib.AudioPropertiesReadStyle
import com.kyant.taglib.Picture
import com.kyant.taglib.TagLib
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.withContext

/**
 * Reads and writes tags with TagLib, through file descriptors the [opener] hands out.
 *
 * Every TagLib call takes a fresh duplicate descriptor, because TagLib closes the one it is given.
 * Calls are blocking native code, so they run on the IO dispatcher.
 */
class TagLibTagFiles(
    private val opener: AudioFileOpener,
    private val dispatchers: AppDispatchers,
    private val safetyCache: FileWriteSafetyCache? = null,
    private val writeSettings: suspend () -> WriteSafetySettings = {
        WriteSafetySettings(WriteMode.Fast, 0)
    },
) : TagReader, TagWriter {

    override suspend fun read(ref: ContentRef, includePictures: Boolean): TagReadResult =
        withContext(dispatchers.io) {
            when (val open = opener.open(ref, AccessMode.Read)) {
                OpenResult.NotFound -> TagReadResult.NotFound
                OpenResult.AccessDenied -> TagReadResult.AccessDenied
                is OpenResult.Failed -> TagReadResult.Failed(open.message)
                is OpenResult.Opened ->
                    open.file.use { file ->
                        guarded(onError = { TagReadResult.Failed(it) }) {
                            val metadata =
                                TagLib.getMetadata(file.detachDuplicateFd(), includePictures)
                                    ?: return@guarded TagReadResult.Unsupported
                            TagReadResult.Success(
                                TagSnapshot(
                                    tags = metadata.propertyMap.toTagMap(),
                                    pictures = metadata.pictures.map { it.toEmbeddedPicture() },
                                )
                            )
                        }
                    }
            }
        }

    override suspend fun readAudioProperties(ref: ContentRef): AudioProperties? =
        withContext(dispatchers.io) {
            val open =
                opener.open(ref, AccessMode.Read) as? OpenResult.Opened ?: return@withContext null
            open.file.use { file ->
                guarded(onError = { null }) {
                    TagLib.getAudioProperties(
                            file.detachDuplicateFd(),
                            AudioPropertiesReadStyle.Average,
                        )
                        ?.let {
                            AudioProperties(
                                durationMs = it.length.toLong(),
                                bitrateKbps = it.bitrate,
                                sampleRateHz = it.sampleRate,
                                channels = it.channels,
                            )
                        }
                }
            }
        }

    override suspend fun write(
        ref: ContentRef,
        tags: TagMap,
        pictures: List<EmbeddedPicture>?,
    ): TagWriteResult =
        withContext(dispatchers.io) {
            val safety = writeSettings()
            when (val open = opener.open(ref, AccessMode.ReadWrite)) {
                OpenResult.NotFound -> TagWriteResult.NotFound
                OpenResult.AccessDenied -> TagWriteResult.NeedsAccess
                is OpenResult.Failed -> TagWriteResult.Failed(open.message)
                is OpenResult.Opened ->
                    open.file.use { file ->
                        if (safety.mode == WriteMode.Safe && safetyCache != null) {
                            writeSafely(file, tags, pictures, safety.cacheLimitMb)
                        } else {
                            writeDirect(file, tags, pictures)
                        }
                    }
            }
        }

    private fun writeSafely(
        file: OpenedAudioFile,
        tags: TagMap,
        pictures: List<EmbeddedPicture>?,
        cacheLimitMb: Int,
    ): TagWriteResult {
        val cache = safetyCache ?: return writeDirect(file, tags, pictures)
        val limitBytes = cacheLimitMb.toLong().coerceAtLeast(0L) * BYTES_PER_MB
        val baseline = readProperties(file)
        val backup =
            cache.prepareBackup(file, limitBytes)
                ?: return TagWriteResult.Failed("Could not create a temporary safety copy")

        val result = writeDirect(file, tags, pictures)
        if (result != TagWriteResult.Written) {
            cache.restore(backup, file)
            backup.delete()
            return result
        }

        val after = readProperties(file)
        val damaged =
            after == null ||
                (baseline != null && baseline.durationMs > 0 && after.durationMs <= 0) ||
                (baseline != null && baseline.sampleRateHz > 0 && after.sampleRateHz <= 0)
        if (damaged) {
            cache.restore(backup, file)
            backup.delete()
            return TagWriteResult.Failed("Audio verification failed after writing")
        }

        cache.onWriteSucceeded(backup, limitBytes)
        return TagWriteResult.Written
    }

    private fun readProperties(file: OpenedAudioFile): AudioProperties? =
        guarded(onError = { null }) {
            TagLib.getAudioProperties(file.detachDuplicateFd(), AudioPropertiesReadStyle.Fast)
                ?.let {
                    AudioProperties(
                        durationMs = it.length.toLong(),
                        bitrateKbps = it.bitrate,
                        sampleRateHz = it.sampleRate,
                        channels = it.channels,
                    )
                }
        }

    private fun writeDirect(
        file: OpenedAudioFile,
        tags: TagMap,
        pictures: List<EmbeddedPicture>?,
    ): TagWriteResult =
        guarded(onError = { TagWriteResult.Failed(it) }) {
            val plain = tags.toMap()
            val undescribed = undescribedLyricsFor(file, tags)
            if (!file.savePropertyMap(undescribed ?: plain)) {
                return@guarded TagWriteResult.Failed("TagLib could not save the tags")
            }
            // A file whose extension lied about its format keeps "LYRICS:" as a key of its own.
            if (undescribed != null && file.propertyValues(UndescribedLyricsKey).isNotEmpty()) {
                if (!file.savePropertyMap(plain)) {
                    return@guarded TagWriteResult.Failed("TagLib could not save the tags")
                }
            }
            if (
                pictures != null &&
                    !TagLib.savePictures(
                        file.detachDuplicateFd(),
                        pictures.map { it.toTagLibPicture() }.toTypedArray(),
                    )
            ) {
                return@guarded TagWriteResult.Failed("TagLib could not save the pictures")
            }
            TagWriteResult.Written
        }

    private fun undescribedLyricsFor(file: OpenedAudioFile, tags: TagMap) =
        if (tags[LyricsKey].size == 1 && keepsTagsInId3v2(file.path())) {
            undescribedLyrics(tags, current = file.propertyValues(LyricsKey))
        } else null

    private fun OpenedAudioFile.savePropertyMap(tags: Map<String, List<String>>): Boolean {
        val propertyMap = HashMap<String, Array<String>>()
        tags.forEach { (key, values) -> propertyMap[key] = values.toTypedArray() }
        return TagLib.savePropertyMap(detachDuplicateFd(), propertyMap)
    }

    private fun OpenedAudioFile.propertyValues(key: String): List<String> =
        TagLib.getMetadataPropertyValues(detachDuplicateFd(), key)?.toList().orEmpty()

    /** The path TagLib sees, and picks the format by. */
    private fun OpenedAudioFile.path(): String? =
        try {
            ParcelFileDescriptor.adoptFd(detachDuplicateFd()).use {
                Os.readlink("/proc/self/fd/${it.fd}")
            }
        } catch (_: Exception) {
            null
        }

    /**
     * Converts any native or allocation failure (including [OutOfMemoryError] from an oversized
     * picture) into a per-file error instead of crashing the app.
     */
    private inline fun <T> guarded(onError: (String) -> T, block: () -> T): T =
        try {
            block()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            onError(error.message ?: error::class.java.simpleName)
        }

    private companion object {
        const val BYTES_PER_MB = 1024L * 1024L
    }
}

internal fun Map<String, Array<String>>.toTagMap(): TagMap =
    TagMap.of(mapValues { (_, values) -> values.toList() })

internal fun Picture.toEmbeddedPicture() =
    EmbeddedPicture(
        data = data,
        mimeType = mimeType.ifBlank { "image/jpeg" },
        description = description,
        type = PictureType.parse(pictureType),
    )

internal fun EmbeddedPicture.toTagLibPicture() =
    Picture(data = data, description = description, pictureType = type.label, mimeType = mimeType)
