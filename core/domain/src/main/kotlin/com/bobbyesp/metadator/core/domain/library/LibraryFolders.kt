/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.library

import com.bobbyesp.metadator.library.api.AudioFolder
import java.text.Collator

/*
 * Folders are told apart by their path relative to the storage volume, as MediaStore spells it
 * (`Music/Podcasts/`). Leaving a folder out leaves its subfolders out too. A path is only a key to
 * compare: it never opens a file.
 */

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
 * [excluded] with [path] left out, or put back. Leaving out a folder makes its excluded subfolders
 * redundant, so they are dropped: putting the folder back then brings back everything below it, as
 * it looks on screen.
 */
fun withFolderExcluded(excluded: Set<String>, path: String, exclude: Boolean): Set<String> =
    if (exclude) excluded.filterTo(mutableSetOf()) { !it.startsWith("$path/") } + path
    else excluded - path

/** How a folder in [FolderEntry] stands in the library. */
enum class FolderExclusion {
    Included,
    Excluded,

    /** A folder above it is excluded: it cannot be put back on its own. */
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
 * The folders to offer for leaving out: those that hold songs, those the user already left out (so
 * they can be put back even when no song is left there), and the places where folders branch. A
 * chain of folders that only lead to one other (`Android/media/…`) is not listed: it would only be
 * rows to scroll past.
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
