/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.common

import java.text.Normalizer
import java.util.Locale

/**
 * Returns a comparison form in lowercase with accents and punctuation removed and spaces collapsed,
 * so `"Beyoncé – Halo (Remastered)"` matches `"beyonce halo remastered"`.
 */
fun String.normalizedForComparison(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(DIACRITICS, "")
        .lowercase(Locale.ROOT)
        .replace(NON_ALPHANUMERIC, " ")
        .trim()
        .replace(WHITESPACE, " ")

/**
 * Normalizes an artist or album name for grouping by trimming, applying Unicode NFC, and
 * lowercasing. Preserves accents and punctuation because `"Café"` and `"Cafe"` can be distinct.
 */
fun String.groupingKey(): String =
    Normalizer.normalize(trim(), Normalizer.Form.NFC).lowercase(Locale.ROOT)

private val DIACRITICS = Regex("\\p{Mn}+")
private val NON_ALPHANUMERIC = Regex("[^\\p{L}\\p{N}]+")
private val WHITESPACE = Regex("\\s+")

/** Similarity between 0 (nothing in common) and 1 (equal), on normalized text. */
fun similarity(a: String, b: String): Double {
    val x = a.normalizedForComparison()
    val y = b.normalizedForComparison()
    if (x.isEmpty() && y.isEmpty()) return 1.0
    if (x.isEmpty() || y.isEmpty()) return 0.0
    if (x == y) return 1.0
    val distance = levenshtein(x, y)
    return 1.0 - distance.toDouble() / maxOf(x.length, y.length)
}

private fun levenshtein(a: String, b: String): Int {
    var previous = IntArray(b.length + 1) { it }
    var current = IntArray(b.length + 1)
    for (i in 1..a.length) {
        current[0] = i
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            current[j] = minOf(current[j - 1] + 1, previous[j] + 1, previous[j - 1] + cost)
        }
        val swap = previous
        previous = current
        current = swap
    }
    return previous[b.length]
}

/** Formats milliseconds as `"3:07"`, or `"1:02:03"` when an hour or longer. */
fun formatDuration(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    else String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
}

/** Formats a byte count in human-readable units (for example, `"4.2 MB"`). */
fun formatFileSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB")
    var value = bytes / 1024.0
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return String.format(Locale.getDefault(), "%.1f %s", value, units[unit])
}
