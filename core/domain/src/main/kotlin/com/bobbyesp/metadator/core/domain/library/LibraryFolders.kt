/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.library

import com.bobbyesp.metadator.library.api.AudioFolder
import java.text.Collator

// Folders are identified by their volume-relative MediaStore path (`Music/Podcasts/`), and
// excluding a folder excludes its subfolders too. Paths are only comparison keys and never open
// files.

/** [path] without the surrounding slashes, the form folders are compared and stored in. */
fun normalizedFolder(path: String): String = path.trim('/')

/**
 * Whether [folder], or a folder above it, is in [excluded]. A song with no known folder never is.
 */
fun isFolderExcluded(folder: String?, excluded: Set<String>): Boolean {
    if (folder == null || excluded.isEmpty()) return false
    var current = normalizedFolder(folder)
    while (current.isNotEmpty()) {
        if (current in excluded) return true
        current = current.substringBeforeLast('/', missingDelimiterValue = "")
    }
    return false
}

/**
 * Returns [excluded] with [path] added or removed. Excluding a folder drops its already-excluded
 * subfolders because they become redundant, so re-including the folder restores everything below it
 * as shown on screen.
 */
fun withFolderExcluded(excluded: Set<String>, path: String, exclude: Boolean): Set<String> =
    if (exclude) excluded.filterTo(mutableSetOf()) { !it.startsWith("$path/") } + path
    else excluded - path

/** How a folder in [FolderEntry] stands in the library. */
enum class FolderExclusion {
    Included,
    Excluded,

    /** Inherited from an excluded parent folder, so it cannot be re-included on its own. */
    ExcludedByParent,
}

/**
 * A row of the folders list.
 *
 * @property label the path from the nearest listed folder above it, so a list indented by [depth]
 *   reads as a tree.
 * @property trackCount the songs in the folder and everything below it.
 */
data class FolderEntry(
    val path: String,
    val label: String,
    val depth: Int,
    val trackCount: Int,
    val exclusion: FolderExclusion,
)

/**
 * Builds the folder exclusion list from folders containing songs, folders already excluded (so they
 * can still be re-included when empty), and branch points where folders diverge. Single-child
 * intermediate chains like `Android/media/…` are collapsed so users do not scroll past empty rows.
 */
fun folderEntries(folders: List<AudioFolder>, excluded: Set<String>): List<FolderEntry> {
    val root = FolderNode("")
    folders.forEach { folder ->
        val path = normalizedFolder(folder.path)
        if (path.isNotEmpty()) root.nodeAt(path).ownTracks += folder.trackCount
    }
    for (path in excluded) root.nodeAt(path).forced = true
    root.countTracks()
    val collator = Collator.getInstance()
    return buildList { root.listChildren(this, excluded, "", 0, false, collator) }
}

private class FolderNode(val path: String) {
    val children = mutableMapOf<String, FolderNode>()
    var ownTracks = 0
    var forced = false
    var subtreeTracks = 0

    fun nodeAt(fullPath: String): FolderNode {
        var node = this
        var built = ""
        for (name in fullPath.split('/')) {
            built = if (built.isEmpty()) name else "$built/$name"
            node = node.children.getOrPut(name) { FolderNode(built) }
        }
        return node
    }

    fun countTracks(): Int {
        subtreeTracks = ownTracks + children.values.sumOf { it.countTracks() }
        return subtreeTracks
    }

    /** Where the folders branch is a place worth stopping at, even when it holds no song itself. */
    private val isListed: Boolean
        get() = ownTracks > 0 || forced || children.size > 1

    fun listChildren(
        out: MutableList<FolderEntry>,
        excluded: Set<String>,
        listedAbove: String,
        depth: Int,
        excludedAbove: Boolean,
        collator: Collator,
    ) {
        // The tabs sort names with a collator too, so a folder is in the same place in both.
        val ordered =
            children.entries
                .sortedWith(
                    compareBy<Map.Entry<String, FolderNode>, String>(collator) { it.key }
                        .thenBy { it.value.path }
                )
                .map { it.value }
        for (child in ordered) {
            val exclusion =
                when {
                    excludedAbove -> FolderExclusion.ExcludedByParent
                    child.path in excluded -> FolderExclusion.Excluded
                    else -> FolderExclusion.Included
                }
            val listed = child.isListed
            if (listed) {
                val label =
                    if (listedAbove.isEmpty()) child.path
                    else child.path.removePrefix("$listedAbove/")
                out += FolderEntry(child.path, label, depth, child.subtreeTracks, exclusion)
            }
            child.listChildren(
                out,
                excluded,
                if (listed) child.path else listedAbove,
                if (listed) depth + 1 else depth,
                exclusion != FolderExclusion.Included,
                collator,
            )
        }
    }
}
