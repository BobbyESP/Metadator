/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.input

import android.content.ActivityNotFoundException
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bobbyesp.metadator.MainActivity
import com.bobbyesp.metadator.core.ui.R
import com.bobbyesp.metadator.core.ui.picker.rememberPickerLaunch
import com.bobbyesp.metadator.core.ui.viewmodel.LocalSnackbarHostState
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MissingPickerTest {

    @Test
    fun aDeviceWithoutAFilePickerShowsAMessage() {
        val snackbar = SnackbarHostState()
        val noPicker =
            object : ActivityResultRegistryOwner {
                override val activityResultRegistry =
                    object : ActivityResultRegistry() {
                        override fun <I, O> onLaunch(
                            requestCode: Int,
                            contract: ActivityResultContract<I, O>,
                            input: I,
                            options: ActivityOptionsCompat?,
                        ) = throw ActivityNotFoundException()
                    }
            }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    CompositionLocalProvider(
                        LocalSnackbarHostState provides snackbar,
                        LocalActivityResultRegistryOwner provides noPicker,
                    ) {
                        val pick =
                            rememberPickerLaunch(
                                rememberLauncherForActivityResult(
                                    ActivityResultContracts.OpenDocument()
                                ) {}
                            )
                        LaunchedEffect(Unit) { pick(arrayOf("audio/*")) }
                        SnackbarHost(snackbar)
                    }
                }
            }
            Thread.sleep(1_000)
            scenario.onActivity { activity ->
                assertEquals(
                    activity.getString(R.string.file_picker_missing),
                    snackbar.currentSnackbarData?.visuals?.message,
                )
            }
        }
    }
}
