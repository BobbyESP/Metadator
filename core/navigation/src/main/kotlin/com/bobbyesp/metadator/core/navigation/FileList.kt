/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.navigation

import java.security.MessageDigest
import kotlinx.serialization.Serializable

/**
 * The files a key points to, in order, stored compactly: a key is saved instance state, which
 * crosses a Binder transaction of at most 1 MB, and a selection can be the whole library.
 * Consecutive URIs that differ only in their numeric id share one prefix.
 */
@Serializable
class FileList private constructor(private val runs: List<Run>) {

    /** [ids] under [prefix], or, with no ids, [prefix] as a whole URI. */
    @Serializable internal class Run(val prefix: String, val ids: LongArray)

    val uris: List<String> by lazy {
        runs.flatMap { run ->
            if (run.ids.isEmpty()) listOf(run.prefix) else run.ids.map { run.prefix + it }
        }
    }

    override fun equals(other: Any?): Boolean = other is FileList && other.uris == uris

    override fun hashCode(): Int = uris.hashCode()

    /**
     * Short, but different for different files: Navigation 3 names an entry's saved state after its
     * key's text, so listing the files here would save them again.
     */
    override fun toString(): String {
        val digest = MessageDigest.getInstance("SHA-256")
        uris.forEach { digest.update("$it\n".encodeToByteArray()) }
        return "FileList(${uris.size}, ${digest.digest().toHexString()})"
    }

    companion object {
        fun of(uris: List<String>): FileList {
            val runs = mutableListOf<Run>()
            var prefix = ""
            val ids = mutableListOf<Long>()
            fun endRun() {
                if (ids.isNotEmpty()) runs += Run(prefix, ids.toLongArray())
                ids.clear()
            }
            for (uri in uris) {
                val start = uri.lastIndexOf('/') + 1
                val segment = uri.substring(start)
                // Only an id that reads back as the same text: not "007".
                val id = segment.toLongOrNull()?.takeIf { it.toString() == segment }
                if (id == null) {
                    endRun()
                    runs += Run(uri, LongArray(0))
                } else {
                    val next = uri.substring(0, start)
                    if (next != prefix) endRun()
                    prefix = next
                    ids += id
                }
            }
            endRun()
            return FileList(runs)
        }
    }
}
