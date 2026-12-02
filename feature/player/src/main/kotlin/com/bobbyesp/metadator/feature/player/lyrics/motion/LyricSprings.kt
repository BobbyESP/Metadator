/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics.motion

import androidx.compose.animation.core.spring

/*
 * Springs of their own rather than the motion scheme's: a line coming into focus has to arrive on
 * the beat with a small bump, and one leaving must not bounce at all.
 */

internal val LyricFocusEnterSpring = spring<Float>(dampingRatio = 0.74f, stiffness = 380f)

internal val LyricFocusExitSpring = spring<Float>(dampingRatio = 1.0f, stiffness = 210f)
