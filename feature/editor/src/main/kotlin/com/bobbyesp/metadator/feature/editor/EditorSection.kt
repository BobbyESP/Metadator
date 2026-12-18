/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.core.designsystem.theme.MetadatorAccentTheme
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.navigation.Editor
import com.bobbyesp.metadator.core.navigation.LyricsEditor
import com.bobbyesp.metadator.core.navigation.NavLeaveGuard
import com.bobbyesp.metadator.core.navigation.Navigator
import com.bobbyesp.metadator.core.navigation.SceneKeys
import com.bobbyesp.metadator.core.navigation.pane.LocalPaneContext
import com.bobbyesp.metadator.core.navigation.pane.TwoPaneDetailSceneStrategy
import com.bobbyesp.metadator.core.ui.viewmodel.CollectEffects
import com.bobbyesp.metadator.core.ui.viewmodel.ShowMessages
import com.bobbyesp.metadator.feature.editor.history.HistorySheet
import com.bobbyesp.metadator.feature.editor.history.rememberHistorySheetState
import com.bobbyesp.metadator.feature.editor.lookup.LookupSheet
import com.bobbyesp.metadator.feature.editor.lookup.LookupViewModel
import com.bobbyesp.metadator.tags.api.model.TagField
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/** Registers the editor destination as a detail pane beside the library on wide screens. */
fun EntryProviderScope<NavKey>.editorSection(navigator: Navigator) {
    entry<Editor>(metadata = TwoPaneDetailSceneStrategy.detailPane(SceneKeys.Library)) { key ->
        EditorDestination(
            uri = key.uri,
            source = key.source,
            onClose = { navigator.removeDestination(key) },
            onOpenLyricsEditor = {
                navigator.goTo(LyricsEditor(key.uri, Source.Editor, returnToEditor = true))
            },
            navigator = navigator,
            navKey = key,
        )
    }
}

/**
 * Hosts the tag editor for [uri] inside either the main app navigation stack or the external editor
 * activity.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorDestination(
    uri: String,
    source: Source,
    onClose: () -> Unit,
    onOpenLyricsEditor: () -> Unit = {},
    navigator: Navigator? = null,
    navKey: NavKey? = null,
) {
    val viewModel: EditorViewModel =
        koinViewModel(key = uri) { parametersOf(ContentRef(uri), source) }
    val lookup: LookupViewModel = koinViewModel(key = "lookup:$uri")
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lookupState by lookup.state.collectAsStateWithLifecycle()
    var showLookup by rememberSaveable(uri) { mutableStateOf(false) }
    var showHistory by rememberSaveable(uri) { mutableStateOf(false) }
    val historySheet = rememberHistorySheetState()
    var pendingProceed by
        androidx.compose.runtime.remember {
            mutableStateOf<(() -> Unit)?>(null)
        }

    if (navigator != null && navKey != null) {
        NavLeaveGuard(navigator, navKey) { proceed ->
            if (state.isDirty) {
                pendingProceed = proceed
                true
            } else {
                false
            }
        }
    }

    // Load edit history when opened, and reload it once track loading finishes after process death.
    val canLoadHistory = state.loaded != null
    LaunchedEffect(showHistory, canLoadHistory) {
        when {
            !showHistory -> viewModel.onIntent(EditorIntent.CloseHistory)
            canLoadHistory -> viewModel.onIntent(EditorIntent.OpenHistory)
        }
    }

    // Seed lookup from the draft when opened (including after process death) and clear transient
    // sheet state when dismissed.
    val canLoadLookup = state.draft != null
    LaunchedEffect(showLookup, canLoadLookup) {
        when {
            !showLookup -> lookup.onDismissed()
            canLoadLookup -> {
                val draft = state.draft ?: return@LaunchedEffect
                lookup.ensureStarted(
                    title =
                        draft.tags.first(TagField.Title.key)
                            ?: state.loaded?.track?.title.orEmpty(),
                    artist = draft.tags[TagField.Artist.key].firstOrNull().orEmpty(),
                    album = draft.tags.first(TagField.Album.key).orEmpty(),
                    durationMs = state.loaded?.audio?.durationMs ?: state.loaded?.track?.durationMs,
                )
            }
        }
    }

    ShowMessages(viewModel.messages)
    viewModel.effects.CollectEffects { effect ->
        when (effect) {
            EditorEffect.Close -> onClose()
            EditorEffect.CloseHistory ->
                try {
                    historySheet.hide()
                } finally {
                    showHistory = false
                }
            EditorEffect.OpenLyricsEditor -> onOpenLyricsEditor()
        }
    }

    val accent =
        state.coverInfo
            ?.dominantColor
            ?.takeIf { state.settings.colorEditorFromArtwork }
            ?.let { Color(it) }

    val showClose = !LocalPaneContext.current.isSolePane
    MetadatorAccentTheme(
        accent = accent,
        // Keep the loading placeholder visible while the cover's dynamic color scheme finishes
        // building.
        pending =
            if (state.status == EditorStatus.Ready) {
                {
                    EditorScreen(
                        state = state.copy(status = EditorStatus.Loading),
                        onIntent = {},
                        onFindMetadata = {},
                        onOpenHistory = {},
                        onClose = onClose,
                        showClose = showClose,
                    )
                }
            } else null,
    ) {
        EditorScreen(
            state = state,
            onIntent = viewModel::onIntent,
            onFindMetadata = { if (state.draft != null) showLookup = true },
            onOpenHistory = { showHistory = true },
            onClose = onClose,
            showClose = showClose,
            pendingLeave = pendingProceed,
            onClearPendingLeave = { pendingProceed = null },
        )

        if (showHistory) {
            HistorySheet(
                history = state.history,
                hasUnsavedChanges = state.isDirty,
                onRestore = { viewModel.onIntent(EditorIntent.RestoreVersion(it)) },
                onDismiss = { showHistory = false },
                sheetState = historySheet,
            )
        }

        if (showLookup && canLoadLookup) {
            LookupSheet(
                state = lookupState,
                onTitleChange = { lookup.setQuery(title = it) },
                onArtistChange = { lookup.setQuery(artist = it) },
                onAlbumChange = { lookup.setQuery(album = it) },
                onSearch = lookup::search,
                onOpen = { candidate ->
                    state.draft?.let { lookup.open(candidate, it.tags, state.positionStyle) }
                },
                onToggle = lookup::toggle,
                onCheckOnly = lookup::checkOnly,
                onToggleCover = lookup::toggleCover,
                onBackToResults = lookup::closeComparison,
                onApply = {
                    lookup.apply()?.let { applied ->
                        viewModel.onIntent(
                            EditorIntent.ApplyLookup(applied.fields, applied.coverUrl)
                        )
                        showLookup = false
                    }
                },
                onDismiss = { showLookup = false },
            )
        }
    }
}
