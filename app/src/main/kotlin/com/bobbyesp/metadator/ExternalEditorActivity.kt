/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.bobbyesp.metadator.analytics.api.Screen
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.core.designsystem.theme.MetadatorTheme
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.ui.snackbar.BottomControls
import com.bobbyesp.metadator.core.ui.snackbar.LocalBottomControls
import com.bobbyesp.metadator.core.ui.snackbar.MetadatorSnackbarHost
import com.bobbyesp.metadator.core.ui.viewmodel.LocalSnackbarHostState
import com.bobbyesp.metadator.feature.editor.EditorDestination
import com.bobbyesp.metadator.feature.lyrics.LyricsEditorDestination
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
            CompositionLocalProvider(
                LocalSnackbarHostState provides snackbar,
                LocalBottomControls provides bottomControls,
            ) {
                MetadatorTheme(settings) {
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        var editingLyrics by rememberSaveable { mutableStateOf(false) }
                        NavigationBackHandler(
                            state =
                                rememberNavigationEventState(
                                    currentInfo = NavigationEventInfo.None
                                ),
                            isBackEnabled = editingLyrics,
                            onBackCompleted = { editingLyrics = false },
                        )
                        Box(Modifier.fillMaxSize()) {
                            TrackScreens {
                                if (editingLyrics) Screen.LyricsEditor else Screen.ExternalEditor
                            }
                            AnimatedContent(
                                targetState = editingLyrics,
                                label = "ExternalEditorDestination",
                            ) { inLyricsEditor ->
                                if (inLyricsEditor) {
                                    LyricsEditorDestination(
                                        uri = uri.toString(),
                                        source = Source.ExternalApp,
                                        returnToEditor = true,
                                        onClose = { editingLyrics = false },
                                    )
                                } else {
                                    EditorDestination(
                                        uri = uri.toString(),
                                        source = Source.ExternalApp,
                                        onClose = ::finish,
                                        onOpenLyricsEditor = { editingLyrics = true },
                                    )
                                }
                            }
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
