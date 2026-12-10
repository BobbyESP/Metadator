/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.navigation

import java.security.MessageDigest
import kotlinx.serialization.Serializable

/**
 * Ordered list of file URIs stored compactly for navigation keys. Because navigation keys are saved
 * in instance state across a 1 MB Binder transaction limit—and a batch selection can cover the
 * entire library—consecutive URIs differing only by numeric ID share a single prefix.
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
     * Produces a short digest that still differs for distinct file lists, because Navigation 3 uses
     * a key's string representation to name saved state entries and listing every URI would bloat
     * saved state again.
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
                // Require canonical decimal formatting so leading-zero segments like "007"
                // round-trip verbatim.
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
