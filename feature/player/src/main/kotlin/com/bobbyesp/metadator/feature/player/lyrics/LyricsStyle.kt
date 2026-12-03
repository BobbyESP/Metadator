/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.designsystem.theme.resizedTo
import com.bobbyesp.metadator.core.domain.lyrics.TrackLyrics
import com.bobbyesp.metadator.lyrics.api.SongLyrics

/** How much room the lyrics have, which picks their type scale and spacing. */
internal enum class LyricsDisplayMode {
    /** A short window, such as a phone on its side. */
    Compact,

    /** A phone held upright, or the lyrics beside the song on a wider window. */
    Standard,

    /** Full screen, with the player's controls hidden. */
    Immersive,
}

/**
 * How synced lines are set.
 *
 * @param text the line being sung. Every line is measured at this size and the others are drawn
 *   smaller with [restScale], so that a line wraps where it will when sung and never wraps again
 *   while it grows.
 */
@Immutable
internal data class LyricsStyle(val text: TextStyle, val spacing: Dp, val restScale: Float)

@Composable
internal fun LyricsDisplayMode.syncedStyle(): LyricsStyle {
    val typography = MaterialTheme.typography
    return remember(this, typography) {
        when (this) {
            LyricsDisplayMode.Compact ->
                LyricsStyle(
                    text = typography.headlineSmallEmphasized.resizedTo(28.sp),
                    spacing = Spacing.extraSmall,
                    restScale = 0.80f,
                )
            LyricsDisplayMode.Standard ->
                LyricsStyle(
                    text = typography.headlineMediumEmphasized.resizedTo(32.sp),
                    spacing = Spacing.small,
                    restScale = 0.78f,
                )
            LyricsDisplayMode.Immersive ->
                LyricsStyle(
                    text = typography.headlineLargeEmphasized.resizedTo(37.sp),
                    spacing = Spacing.medium,
                    restScale = 0.77f,
                )
        }
    }
}

@Composable
internal fun LyricsDisplayMode.plainStyle(): TextStyle =
    when (this) {
        LyricsDisplayMode.Compact -> MaterialTheme.typography.titleMedium
        LyricsDisplayMode.Standard -> MaterialTheme.typography.titleLarge
        LyricsDisplayMode.Immersive -> MaterialTheme.typography.headlineSmall
    }

/** The synced lines, when there are any to follow. */
internal val TrackLyrics?.syncedLines: SongLyrics.Synced?
    get() =
        ((this as? TrackLyrics.Available)?.lyrics as? SongLyrics.Synced)?.takeIf {
            it.lines.isNotEmpty()
        }

internal val TrackLyrics?.hasSyncedLines: Boolean
    get() = syncedLines != null

/**
 * [hasSyncedLines], keeping the last answer while the next song's lyrics are read. Between two
 * songs that both have them, what depends on it then stays as it is.
 */
@Composable
internal fun rememberHasSyncedLines(lyrics: TrackLyrics?): Boolean {
    var last by remember { mutableStateOf(lyrics.hasSyncedLines) }
    if (lyrics == null) return last
    SideEffect { last = lyrics.hasSyncedLines }
    return lyrics.hasSyncedLines
}
