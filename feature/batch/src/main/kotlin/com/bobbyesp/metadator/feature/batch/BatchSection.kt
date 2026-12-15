/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.bobbyesp.metadator.core.designsystem.theme.MetadatorAccentTheme
import com.bobbyesp.metadator.core.navigation.BatchEditor
import com.bobbyesp.metadator.core.navigation.BatchLyrics
import com.bobbyesp.metadator.core.navigation.Navigator
import com.bobbyesp.metadator.core.ui.artwork.ArtworkAccentSource
import com.bobbyesp.metadator.core.ui.viewmodel.CollectEffects
import com.bobbyesp.metadator.core.ui.viewmodel.ShowMessages
import com.bobbyesp.metadator.feature.batch.lyrics.LyricsBatchEffect
import com.bobbyesp.metadator.feature.batch.lyrics.LyricsBatchScreen
import com.bobbyesp.metadator.feature.batch.lyrics.LyricsBatchViewModel
import com.bobbyesp.metadator.feature.batch.state.BatchEffect
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf

fun EntryProviderScope<NavKey>.batchSection(navigator: Navigator) {
    entry<BatchEditor> { key ->
        val viewModel: BatchViewModel =
            koinViewModel(key = key.uris.hashCode().toString()) {
                parametersOf(key.uris, key.source)
            }
        val state by viewModel.state.collectAsStateWithLifecycle()
        ShowMessages(viewModel.messages)
        viewModel.effects.CollectEffects { effect ->
            when (effect) {
                BatchEffect.Close -> navigator.removeDestination(key)
            }
        }
        // Derive an accent color only when all selected songs belong to a single album.
        val accent =
            rememberCoverAccent(state.overview.accentCover?.takeIf { state.colorFromCover })
        MetadatorAccentTheme(accent) {
            BatchScreen(
                state = state,
                onIntent = viewModel::onIntent,
                onClose = { navigator.removeDestination(key) },
            )
        }
    }

    entry<BatchLyrics> { key ->
        val viewModel: LyricsBatchViewModel =
            koinViewModel(key = "lyrics:${key.uris.hashCode()}") {
                parametersOf(key.uris, key.source)
            }
        val state by viewModel.state.collectAsStateWithLifecycle()
        ShowMessages(viewModel.messages)
        viewModel.effects.CollectEffects { effect ->
            when (effect) {
                LyricsBatchEffect.Close -> navigator.removeDestination(key)
            }
        }
        val accent =
            rememberCoverAccent(state.overview.accentCover?.takeIf { state.colorFromCover })
        MetadatorAccentTheme(accent) {
            LyricsBatchScreen(
                state = state,
                onIntent = viewModel::onIntent,
                loadLyrics = viewModel::lyricsOf,
                onClose = { navigator.removeDestination(key) },
            )
        }
    }
}

@Composable
private fun rememberCoverAccent(uri: String?): Color? {
    val accents: ArtworkAccentSource = koinInject()
    val accent by
        produceState<Int?>(initialValue = null, uri) { value = uri?.let { accents.fromUri(it) } }
    return accent?.let { Color(it) }
}
