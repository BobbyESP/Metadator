/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyboardShortcutGroup
import android.view.Menu
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import com.bobbyesp.metadator.analytics.api.Screen
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.core.designsystem.theme.MetadatorTheme
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.navigation.Editor
import com.bobbyesp.metadator.core.navigation.LyricsEditor
import com.bobbyesp.metadator.core.navigation.MetadatorNavDisplay
import com.bobbyesp.metadator.core.navigation.overlay.rememberOverlaySceneStrategy
import com.bobbyesp.metadator.core.navigation.rememberNavigator
import com.bobbyesp.metadator.core.ui.snackbar.BottomControls
import com.bobbyesp.metadator.core.ui.snackbar.LocalBottomControls
import com.bobbyesp.metadator.core.ui.snackbar.MetadatorSnackbarHost
import com.bobbyesp.metadator.core.ui.viewmodel.LocalSnackbarHostState
import com.bobbyesp.metadator.feature.editor.editorSection
import com.bobbyesp.metadator.feature.lyrics.lyricsSection
import com.bobbyesp.metadator.library.mediastore.ActivityResultHost
import org.koin.android.ext.android.inject

/**
 * "Open with Metadator" from a file manager or a player. It runs in its own task with just the
 * editor, needs no library permission, and closing it returns to the app that opened it.
 */
class ExternalEditorActivity : ComponentActivity() {
    private val settingsRepository: SettingsRepository by inject()
    private val resultHost: ActivityResultHost by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val uri = intent.audioUri()
        if (uri == null) {
            finish()
            return
        }
        resultHost.attach(this)

        setContent {
            val loaded by
                settingsRepository.settings.collectAsStateWithLifecycle(initialValue = null)
            val settings = loaded ?: return@setContent
            val snackbar = remember { SnackbarHostState() }
            val bottomControls = remember { BottomControls() }
            val backStack = rememberNavBackStack(Editor(uri.toString(), Source.ExternalApp))
            val navigator = rememberNavigator(backStack, onExit = ::finish)
            val overlay = rememberOverlaySceneStrategy<NavKey>()
            val strategies = remember(overlay) { listOf(overlay) }
            val entries =
                remember(navigator) {
                    entryProvider {
                        editorSection(navigator)
                        lyricsSection(navigator)
                    }
                }
            CompositionLocalProvider(
                LocalSnackbarHostState provides snackbar,
                LocalBottomControls provides bottomControls,
            ) {
                MetadatorTheme(settings) {
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        Box(Modifier.fillMaxSize()) {
                            TrackScreens {
                                if (backStack.lastOrNull() is LyricsEditor) Screen.LyricsEditor
                                else Screen.ExternalEditor
                            }
                            MetadatorNavDisplay(
                                backStack = backStack,
                                navigator = navigator,
                                sceneStrategies = strategies,
                                entryProvider = entries,
                            )
                            MetadatorSnackbarHost(
                                snackbar,
                                Modifier.align(Alignment.BottomCenter),
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onProvideKeyboardShortcuts(
        data: MutableList<KeyboardShortcutGroup>?,
        menu: Menu?,
        deviceId: Int,
    ) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        data?.add(editorShortcutGroup())
    }

    private fun Intent.audioUri(): Uri? =
        when (action) {
            Intent.ACTION_SEND ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION") getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                }

            else -> data
        }
}
