/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.motion

import androidx.compose.animation.core.spring

/*
 * Custom springs instead of the theme motion scheme because an entering lyric line needs a slight
 * beat-synced overshoot, while an exiting line must settle without bouncing.
 */

internal val LyricFocusEnterSpring = spring<Float>(dampingRatio = 0.74f, stiffness = 380f)

internal val LyricFocusExitSpring = spring<Float>(dampingRatio = 1.0f, stiffness = 210f)
