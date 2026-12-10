/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.blur

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.window.DialogProperties

/**
 * Dialog properties that blur the window behind the dialog with a lighter scrim, matching the
 * player overlay. Uses the system's window blur because a dialog renders in its own window and
 * cannot sample app-recorded blur sources. Falls back to Material's default darker scrim below
 * [BlurLevel.Full].
 */
@Composable
@ReadOnlyComposable
fun blurBehindDialogProperties(): DialogProperties =
    if (LocalBlurLevel.current == BlurLevel.Full) BlurredDialog else SharpDialog

private val BlurredDialog =
    DialogProperties(
        blurBehindRadius = BlurDefaults.BehindOverlayRadius,
        scrimAlpha = BlurDefaults.BlurredScrimOpacity,
    )

private val SharpDialog = DialogProperties()
