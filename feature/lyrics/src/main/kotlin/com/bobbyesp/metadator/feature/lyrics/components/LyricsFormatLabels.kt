/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.components

import androidx.annotation.StringRes
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.LyricsType

@StringRes
internal fun LyricsFormat.labelRes(): Int =
    when (this) {
        LyricsFormat.Plain -> CoreUiR.string.lyrics_format_plain
        LyricsFormat.StandardLrc -> CoreUiR.string.lyrics_format_standard_lrc
        LyricsFormat.EnhancedLrc -> CoreUiR.string.lyrics_format_enhanced_lrc
        LyricsFormat.Ttml -> CoreUiR.string.lyrics_format_ttml
        LyricsFormat.Lyricsfile -> CoreUiR.string.lyrics_format_lyricsfile
    }

@StringRes
internal fun LyricsType.labelRes(): Int =
    when (this) {
        LyricsType.Plain -> CoreUiR.string.lyrics_type_plain
        LyricsType.LineSynced -> CoreUiR.string.lyrics_type_line_synced
        LyricsType.WordSynced -> CoreUiR.string.lyrics_type_word_synced
    }
