/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.blur

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.window.DialogProperties

/**
 * A dialog's properties, for the screen behind it to go out of focus as it does behind the player,
 * with the lighter scrim that blur allows. The blur is the system's, behind the dialog's window,
 * since a dialog is a window of its own and nothing the app records reaches under it. Below
 * [BlurLevel.Full] these are Material's own: the plain, darker scrim.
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
