/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.tags.taglib

import com.bobbyesp.metadator.tags.api.TagField
import com.bobbyesp.metadator.tags.api.TagMap
import java.util.Locale

/*
 * For the key "LYRICS", TagLib 2 creates an ID3v2 USLT frame whose description is "LYRICS"
 * (`FrameFactory::createFrameForProperty`), and players such as Symfonium show a lyrics frame's
 * description above its text. The key "LYRICS:" creates the same frame with no description, as
 * other taggers write it, and reads back as "LYRICS". Only ID3v2 frames have descriptions: any
 * other format would keep "LYRICS:" as a key of its own.
 */

internal val LyricsKey = TagField.Lyrics.key

internal const val UndescribedLyricsKey = "LYRICS:"

/** The extensions TagLib opens as a format that keeps its tags in ID3v2 (`fileref_ext.cpp`). */
private val Id3v2Extensions =
    setOf("MP3", "MP2", "AAC", "WAV", "AIF", "AIFF", "AFC", "AIFC", "DSF", "DFF", "DSDIFF")

/** Whether TagLib, which picks the format by the extension first, writes ID3v2 to [path]. */
internal fun keepsTagsInId3v2(path: String?): Boolean {
    val name = path?.substringAfterLast('/') ?: return false
    return name.substringAfterLast('.', "").uppercase(Locale.ROOT) in Id3v2Extensions
}

/**
 * [tags] with their lyrics under [UndescribedLyricsKey], or null when they are better left as they
 * are: when a frame already holds that text ([current] is what the file holds now), TagLib keeps
 * that frame untouched, language and all; and several values go to a TXXX frame, which has no other
 * key.
 */
internal fun undescribedLyrics(tags: TagMap, current: List<String>): Map<String, List<String>>? {
    val lyrics = tags[LyricsKey].singleOrNull() ?: return null
    if (lyrics in current) return null
    return tags.toMap() - LyricsKey + (UndescribedLyricsKey to listOf(lyrics))
}
