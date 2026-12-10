/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Layout modes for the full player. Because the player is not a navigation destination, it does not
 * measure the window itself; the shell measures the window and passes the matching layout.
 */
enum class PlayerLayout {
    /** Single-column layout with the cover, controls, and queue for portrait phones. */
    Stacked,

    /** Song details and controls on the left, with lyrics or the queue on the right. */
    SideBySide,

    /**
     * [SideBySide] variant for short landscape windows (such as a phone on its side) where controls
     * cannot fit under the cover and instead float in a bar over the lyrics.
     */
    SideBySideCompact;

    companion object {
        /** Returns the layout that fits a window of the given [width] and [height]. */
        fun forWindow(width: Dp, height: Dp): PlayerLayout =
            when {
                width < SideBySideMinWidth || width <= height -> Stacked
                height < ControlsMinHeight -> SideBySideCompact
                else -> SideBySide
            }

        private val SideBySideMinWidth = 600.dp
        private val ControlsMinHeight = 600.dp
    }
}

/**
 * Tracks how far open the player sheet is, from 0 (mini bar) to 1 (full screen), so background
 * content can step back as it opens. Read [fraction] during the draw phase because it tracks drag
 * gestures frame by frame.
 */
@Stable
class PlayerSheetExpansion internal constructor() {
    internal var source: (() -> Float)? by mutableStateOf(null)

    val fraction: Float
        get() = source?.invoke() ?: 0f
}

@Composable
fun rememberPlayerSheetExpansion(): PlayerSheetExpansion = remember { PlayerSheetExpansion() }
