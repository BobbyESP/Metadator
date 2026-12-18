/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics.editor

import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.LyricsType

/** Which format the lyrics editor writes, as the lyrics it holds change. */
object LyricsOutputFormat {

    /** Timed lyrics keep the format they were stored in; anything else takes the preferred one. */
    fun onOpen(text: String, preferred: LyricsFormat): LyricsFormat {
        val detected = LyricsFormat.detect(text)
        return if (text.isNotBlank() && detected != LyricsFormat.Plain) detected else preferred
    }

    /** Moves to a format that can hold [type], keeping [current] when it already can. */
    fun afterTypeChange(type: LyricsType, current: LyricsFormat): LyricsFormat =
        when (type) {
            LyricsType.Plain -> LyricsFormat.Plain
            LyricsType.LineSynced ->
                if (current == LyricsFormat.Plain || current == LyricsFormat.EnhancedLrc) {
                    LyricsFormat.StandardLrc
                } else current
            LyricsType.WordSynced ->
                if (current == LyricsFormat.Plain || current == LyricsFormat.StandardLrc) {
                    LyricsFormat.EnhancedLrc
                } else current
        }

    fun afterImport(detected: LyricsFormat, current: LyricsFormat): LyricsFormat =
        if (detected == LyricsFormat.Plain) LyricsFormat.Plain
        else current.takeIf { it != LyricsFormat.Plain } ?: detected
}
