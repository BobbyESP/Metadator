/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.state

import com.bobbyesp.metadator.core.domain.batch.BatchItem
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.library.api.AudioFileInfo
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.tags.api.TagReadResult
import com.bobbyesp.metadator.tags.api.TagReader
import com.bobbyesp.metadator.tags.api.model.TagField
import com.bobbyesp.metadator.tags.api.model.TagMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal class ReadFiles(val files: List<BatchFile>, val unreadable: List<String>)

/** Reads the tags of every song in a batch, keeping only what the batch screens need in memory. */
internal class BatchFileReader(
    private val reader: TagReader,
    private val library: AudioLibrary,
    private val fileInfo: AudioFileInfo,
) {
    /** Reads [refs] a few at a time and reports how many are done every [PROGRESS_STEP] files. */
    suspend fun readAll(refs: List<String>, onProgress: (Int) -> Unit): ReadFiles {
        val gate = Semaphore(PARALLEL_READS)
        val done = AtomicInteger()
        val unreadable = java.util.Collections.synchronizedList(mutableListOf<String>())
        val files = coroutineScope {
            refs
                .map { uri ->
                    async {
                        gate.withPermit {
                            val file = read(uri) { unreadable += it }
                            val read = done.incrementAndGet()
                            if (read % PROGRESS_STEP == 0) onProgress(read)
                            file
                        }
                    }
                }
                .awaitAll()
                .filterNotNull()
        }
        return ReadFiles(files, unreadable.toList())
    }

    private suspend fun read(uri: String, onUnreadable: (String) -> Unit): BatchFile? {
        val ref = ContentRef(uri)
        val track = library.findByRef(ref)
        val name =
            track?.displayName ?: fileInfo.describe(ref)?.displayName ?: uri.substringAfterLast('/')
        val tags =
            (reader.read(ref, includePictures = false) as? TagReadResult.Success)?.snapshot?.tags
        if (tags == null) {
            onUnreadable(name)
            return null
        }
        return BatchFile(
            item = BatchItem(ref, name),
            title = tags.first(TagField.Title.key) ?: track?.title ?: name,
            artist = tags[TagField.Artist.key].joinToString().ifEmpty { track?.artist },
            artwork = track?.artworkRef?.uri,
            tags = tags.slim(),
        )
    }

    private fun TagMap.slim(): TagMap =
        TagMap.of(
            toMap().filter { (key, values) ->
                key != TagField.Lyrics.key && values.sumOf { it.length } <= MAX_KEPT_LENGTH
            }
        )

    private companion object {
        const val PARALLEL_READS = 4
        const val PROGRESS_STEP = 8
        const val MAX_KEPT_LENGTH = 2_048
    }
}
