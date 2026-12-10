/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.data

import com.bobbyesp.metadator.core.domain.lyrics.LyricsDraft
import com.bobbyesp.metadator.core.domain.lyrics.LyricsDrafts
import java.io.File
import java.io.RandomAccessFile
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * [LyricsDrafts] in two files per session in [dir], the app's cache: a journal of one line per
 * record, and the lyrics themselves one after the other, each read on its own by where it starts.
 * Reading a session back costs its journal, a line per song; the lyrics stay on disk until a song
 * is previewed or written.
 *
 * Nothing is synced to the disk on purpose: the records are there to outlive the process, which the
 * system's file cache does, and a line cut short by a power loss is skipped when read.
 */
class FileLyricsDrafts(
    private val dir: File,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val maxAge: Duration = 3.days,
) : LyricsDrafts {
    private val lock = Mutex()

    /** Where each song's lyrics start and how long they are, per session read or written. */
    private val offsets = HashMap<String, HashMap<String, LongRange>>()

    init {
        // Sessions nobody came back to: the process ended, and the screen was never restored.
        scope.launch(io) {
            val oldest = System.currentTimeMillis() - maxAge.inWholeMilliseconds
            dir.listFiles()?.filter { it.lastModified() < oldest }?.forEach { it.delete() }
        }
    }

    override suspend fun answer(session: String, uri: String, outcome: String, lyrics: String?) =
        withContext(io) {
            lock.withLock {
                dir.mkdirs()
                var range: LongRange? = null
                if (lyrics != null) {
                    val texts = texts(session)
                    val start = texts.length()
                    val bytes = lyrics.toByteArray(Charsets.UTF_8)
                    texts.appendBytes(bytes)
                    range = start until start + bytes.size
                    index(session)[uri] = range
                }
                val at = range?.let { "${it.first}\t${it.last - it.first + 1}" } ?: "-1\t0"
                journal(session).appendText("A\t$uri\t$outcome\t$at\n")
            }
        }

    override suspend fun choose(session: String, uri: String?, chosen: Boolean) =
        withContext(io) {
            lock.withLock {
                dir.mkdirs()
                journal(session).appendText("C\t${uri ?: ALL}\t${if (chosen) 1 else 0}\n")
            }
        }

    override suspend fun read(session: String): List<LyricsDraft> =
        withContext(io) {
            lock.withLock {
                val journal = journal(session)
                if (!journal.exists()) return@withLock emptyList()
                val texts = texts(session).length()
                val index = HashMap<String, LongRange>()
                val drafts = mutableListOf<LyricsDraft>()
                journal.forEachLine { line ->
                    val parts = line.split('\t')
                    when {
                        parts.size == 5 && parts[0] == "A" -> {
                            val start = parts[3].toLongOrNull() ?: return@forEachLine
                            val length = parts[4].toIntOrNull() ?: return@forEachLine
                            // Lyrics written past what the file holds were cut short.
                            val stored = start >= 0 && start + length <= texts
                            if (stored) index[parts[1]] = start until start + length
                            drafts += LyricsDraft.Answer(parts[1], parts[2], hasLyrics = stored)
                        }
                        parts.size == 3 && parts[0] == "C" ->
                            drafts +=
                                LyricsDraft.Choice(
                                    uri = parts[1].takeIf { it != ALL },
                                    chosen = parts[2] == "1",
                                )
                    }
                }
                offsets[session] = index
                drafts
            }
        }

    override suspend fun lyrics(session: String, uri: String): String? =
        withContext(io) {
            val range = lock.withLock { offsets[session]?.get(uri) } ?: return@withContext null
            val file = texts(session)
            if (!file.exists()) return@withContext null
            RandomAccessFile(file, "r").use { access ->
                if (range.last >= access.length()) return@use null
                val bytes = ByteArray((range.last - range.first + 1).toInt())
                access.seek(range.first)
                access.readFully(bytes)
                String(bytes, Charsets.UTF_8)
            }
        }

    override fun discard(session: String) {
        scope.launch(io) {
            lock.withLock {
                offsets.remove(session)
                journal(session).delete()
                texts(session).delete()
            }
        }
    }

    private fun index(session: String) = offsets.getOrPut(session) { HashMap() }

    private fun journal(session: String) = File(dir, "${safe(session)}.log")

    private fun texts(session: String) = File(dir, "${safe(session)}.txt")

    /** A session is the screen's own id; it never names a path, whatever it holds. */
    private fun safe(session: String) = session.filter { it.isLetterOrDigit() || it == '-' }

    private companion object {
        const val ALL = "*"
    }
}
