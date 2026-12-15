/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api.edit

import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import com.bobbyesp.metadator.lyrics.api.LyricSegment
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsType

internal fun keepsSegments(doc: LyricsDocument, line: LyricLineEntry): Boolean =
    doc.type == LyricsType.WordSynced || line.segments.isNotEmpty()

internal fun reconcileSegments(
    existing: List<LyricSegment>,
    newText: String,
    nextId: () -> Long,
): List<LyricSegment> {
    if (newText.isEmpty()) return emptyList()
    val tokenized = LyricsTokenizer.tokenizeLine(newText, nextId = nextId)
    if (existing.isEmpty()) return tokenized
    val matchMap =
        lcsMatchIndices(
            existing.map { it.text.trim() },
            tokenized.map { it.text.trim() },
        )
    return tokenized.mapIndexed { idx, fresh ->
        val matchedOld = matchMap[idx]?.let { existing[it] }
        if (matchedOld != null) {
            fresh.copy(startMs = matchedOld.startMs, endMs = matchedOld.endMs)
        } else {
            fresh
        }
    }
}

internal fun lcsMatchIndices(oldItems: List<String>, newItems: List<String>): Map<Int, Int> {
    val m = oldItems.size
    val n = newItems.size
    if (m == 0 || n == 0) return emptyMap()
    val dp = Array(m + 1) { IntArray(n + 1) }
    for (i in m - 1 downTo 0) {
        for (j in n - 1 downTo 0) {
            dp[i][j] =
                if (oldItems[i] == newItems[j]) 1 + dp[i + 1][j + 1]
                else maxOf(dp[i + 1][j], dp[i][j + 1])
        }
    }
    val matches = HashMap<Int, Int>()
    var i = 0
    var j = 0
    while (i < m && j < n) {
        if (oldItems[i] == newItems[j]) {
            matches[j] = i
            i++
            j++
        } else if (dp[i + 1][j] >= dp[i][j + 1]) {
            i++
        } else {
            j++
        }
    }
    return matches
}

internal fun syncPlainFallback(doc: LyricsDocument): LyricsDocument {
    val plain = doc.lines.joinToString("\n") { it.text }.takeIf { it.isNotBlank() }
    return doc.copy(plainText = plain)
}
