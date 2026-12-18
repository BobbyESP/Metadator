/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library.chrome

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.bobbyesp.metadator.analytics.api.PermissionResult

/** The permission that lets the app list audio files. */
internal val AudioPermission: String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

internal enum class PermissionStatus {
    Granted,

    /** Never requested, or denied once while the system can still show the permission dialog. */
    Askable,

    /** Permanently denied, so the user must grant access from the app's system settings page. */
    PermanentlyDenied,
}

internal fun PermissionStatus.reported(): PermissionResult =
    when (this) {
        PermissionStatus.Granted -> PermissionResult.Granted
        PermissionStatus.Askable -> PermissionResult.Denied
        PermissionStatus.PermanentlyDenied -> PermissionResult.Blocked
    }

@Stable
internal class AudioPermissionState(
    status: PermissionStatus,
    private val onRequest: () -> Unit,
    private val onOpenSettings: () -> Unit,
) {
    var status by mutableStateOf(status)
        internal set

    fun request() =
        if (status == PermissionStatus.PermanentlyDenied) onOpenSettings() else onRequest()
}

/**
 * Tracks audio library permission state and rechecks it on resume in case the user granted it in
 * system settings.
 */
@Composable
internal fun rememberAudioPermissionState(
    onAnswer: (PermissionStatus) -> Unit
): AudioPermissionState {
    val currentOnAnswer by rememberUpdatedState(onAnswer)
    val context = LocalContext.current
    val activity = LocalActivity.current
    var askedOnce by rememberSaveable { mutableStateOf(false) }

    lateinit var state: AudioPermissionState
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            askedOnce = true
            state.status = currentStatus(context, activity, askedOnce)
            currentOnAnswer(state.status)
        }
    state = remember {
        AudioPermissionState(
            status = currentStatus(context, activity, askedOnce),
            onRequest = { launcher.launch(AudioPermission) },
            onOpenSettings = {
                context.startActivity(
                    Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null),
                        )
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            },
        )
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        state.status = currentStatus(context, activity, askedOnce)
    }
    return state
}

private fun currentStatus(
    context: Context,
    activity: Activity?,
    askedOnce: Boolean,
): PermissionStatus =
    when {
        ContextCompat.checkSelfPermission(context, AudioPermission) ==
            PackageManager.PERMISSION_GRANTED -> PermissionStatus.Granted
        // If already requested and Android no longer shows rationale, future prompts are
        // suppressed.
        askedOnce && activity?.shouldShowRequestPermissionRationale(AudioPermission) == false ->
            PermissionStatus.PermanentlyDenied

        else -> PermissionStatus.Askable
    }
