/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics

import android.content.ClipData
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.core.designsystem.theme.MetadatorAccentTheme
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.navigation.LyricsEditor
import com.bobbyesp.metadator.core.navigation.Navigator
import com.bobbyesp.metadator.core.navigation.pane.LocalPaneContext
import com.bobbyesp.metadator.core.ui.viewmodel.CollectEffects
import com.bobbyesp.metadator.core.ui.viewmodel.LocalSnackbarHostState
import com.bobbyesp.metadator.core.ui.viewmodel.ShowMessages
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/** Registers the dedicated Lyrics Editor destination in the Navigation 3 graph. */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
fun EntryProviderScope<NavKey>.lyricsSection(navigator: Navigator) {
    entry<LyricsEditor> { key ->
        LyricsEditorDestination(
            uri = key.uri,
            source = key.source,
            returnToEditor = key.returnToEditor,
            onClose = { navigator.removeDestination(key) },
        )
    }
}

@Composable
fun LyricsEditorDestination(
    uri: String,
    source: Source,
    returnToEditor: Boolean,
    onClose: () -> Unit,
) {
    val keySuffix = if (returnToEditor) "editor" else "standalone"
    val viewModel: LyricsEditorViewModel =
        koinViewModel(key = "lyrics:$uri:$keySuffix") {
            parametersOf(ContentRef(uri), source, returnToEditor)
        }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbarHostState.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    val copiedMsg = stringResource(R.string.copied_to_clipboard)
    val emptyClipMsg = stringResource(R.string.clipboard_empty)

    val importLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
            if (picked != null) {
                viewModel.onIntent(LyricsEditorIntent.ImportFromUri(picked.toString()))
            }
        }
    val exportLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
            target ->
            if (target != null) {
                viewModel.onIntent(LyricsEditorIntent.ExportToUri(target.toString()))
            }
        }

    ShowMessages(viewModel.messages)
    viewModel.effects.CollectEffects { effect ->
        when (effect) {
            LyricsEditorEffect.Close -> onClose()
        }
    }

    val accent =
        state.accentColor?.takeIf { state.settings.colorEditorFromArtwork }?.let { Color(it) }

    val showClose = !LocalPaneContext.current.isSolePane || returnToEditor

    MetadatorAccentTheme(
        accent = accent,
        pending =
            if (state.status == LyricsEditorStatus.Ready) {
                {
                    LyricsEditorScreen(
                        state = state.copy(status = LyricsEditorStatus.Loading),
                        onIntent = {},
                        onPasteFromClipboard = {},
                        onCopyOutput = {},
                        onPickImportFile = {},
                        onPickExportFile = {},
                        onClose = onClose,
                        showClose = showClose,
                    )
                }
            } else null,
    ) {
        LyricsEditorScreen(
            state = state,
            onIntent = viewModel::onIntent,
            onPasteFromClipboard = {
                scope.launch {
                    val clip = clipboard.getClipEntry()?.clipData
                    val text =
                        if (clip != null && clip.itemCount > 0) {
                            clip.getItemAt(0).text?.toString()
                        } else null
                    if (text.isNullOrBlank()) {
                        snackbar.showSnackbar(emptyClipMsg)
                    } else {
                        viewModel.onIntent(LyricsEditorIntent.ImportText(text))
                    }
                }
            },
            onCopyOutput = { text ->
                scope.launch {
                    clipboard.setClipEntry(ClipData.newPlainText("lyrics", text).toClipEntry())
                    snackbar.showSnackbar(copiedMsg)
                }
            },
            onPickImportFile = {
                importLauncher.launch(
                    arrayOf("text/*", "application/x-yaml", "application/yaml", "*/*")
                )
            },
            onPickExportFile = {
                val baseName =
                    state.title.ifBlank { "lyrics" }.replace(Regex("""[\\/:*?"<>|]"""), "_")
                val ext =
                    when (state.outputFormat) {
                        LyricsFormat.EnhancedLrc,
                        LyricsFormat.StandardLrc -> "lrc"
                        LyricsFormat.Ttml -> "ttml"
                        LyricsFormat.Lyricsfile -> "lyricsfile.yaml"
                        LyricsFormat.Plain -> "txt"
                    }
                exportLauncher.launch("$baseName.$ext")
            },
            onClose = onClose,
            showClose = showClose,
        )
    }
}
