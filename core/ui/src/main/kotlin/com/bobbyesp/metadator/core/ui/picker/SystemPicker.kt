/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.ui.picker

import android.content.ActivityNotFoundException
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import com.bobbyesp.metadator.core.ui.R
import com.bobbyesp.metadator.core.ui.viewmodel.LocalSnackbarHostState
import kotlinx.coroutines.launch

/**
 * Opens the system's file or photo picker through [launcher], or tells the user when the device has
 * none, as happens on some car units.
 */
@Composable
fun <I> rememberPickerLaunch(launcher: ActivityResultLauncher<I>): (I) -> Unit {
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val missing = stringResource(R.string.file_picker_missing)
    return { input ->
        if (!launcher.launchIfAvailable(input)) scope.launch { snackbar.showSnackbar(missing) }
    }
}

internal fun <I> ActivityResultLauncher<I>.launchIfAvailable(input: I): Boolean =
    try {
        launch(input)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
