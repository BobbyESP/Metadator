/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library

import android.content.Intent
import android.net.Uri
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.core.designsystem.component.surface.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.theme.MetadatorAccentTheme
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.CollectionType
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.navigation.BatchEditor
import com.bobbyesp.metadator.core.navigation.BatchLyrics
import com.bobbyesp.metadator.core.navigation.Collection
import com.bobbyesp.metadator.core.navigation.Editor
import com.bobbyesp.metadator.core.navigation.Library
import com.bobbyesp.metadator.core.navigation.LibrarySettings
import com.bobbyesp.metadator.core.navigation.LyricsEditor
import com.bobbyesp.metadator.core.navigation.Navigator
import com.bobbyesp.metadator.core.navigation.Settings
import com.bobbyesp.metadator.core.ui.artwork.ArtworkAccentSource
import com.bobbyesp.metadator.core.ui.viewmodel.ShowMessages
import com.bobbyesp.metadator.feature.library.collection.CollectionScreen
import com.bobbyesp.metadator.feature.library.collection.CollectionViewModel
import com.bobbyesp.metadator.feature.library.collection.collectionHeader
import com.bobbyesp.metadator.feature.library.collection.preview
import com.bobbyesp.metadator.feature.library.collection.type
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf

/** Registers the library root and collection detail destinations. */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
fun EntryProviderScope<NavKey>.librarySection(navigator: Navigator) {
    entry<Library>(
        metadata = ListDetailSceneStrategy.listPane(detailPlaceholder = { NoSongOpen() })
    ) {
        val viewModel: LibraryViewModel = koinViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        ShowMessages(viewModel.messages)
        val openFile = rememberOpenFileLauncher { uri ->
            navigator.goTo(Editor(uri.toString(), Source.FilePicker))
        }

        LibraryScreen(
            state = state,
            onIntent = viewModel::onIntent,
            onOpenTrack = { navigator.goTo(Editor(it.ref.uri, Source.Library)) },
            onOpenCollection = { collection ->
                val accent =
                    collection.artworkRef
                        ?.uri
                        ?.takeIf { state.colorFromCover }
                        ?.let { CoverAccents[it] }
                navigator.goTo(
                    Collection(
                        collection.type,
                        collection.key,
                        collection.title,
                        collection.preview(accent),
                    )
                )
            },
            onEditTracks = { tracks ->
                navigator.goTo(BatchEditor(tracks.map { it.ref.uri }, Source.Selection))
            },
            onFindLyrics = { tracks ->
                navigator.goTo(BatchLyrics(tracks.map { it.ref.uri }, Source.Selection))
            },
            onEditLyrics = { track ->
                navigator.goTo(LyricsEditor(track.ref.uri, Source.Selection))
            },
            onOpenSettings = { navigator.goTo(Settings) },
            onOpenLibrarySettings = { navigator.goTo(LibrarySettings) },
            onOpenFile = { openFile.launch(arrayOf("audio/*")) },
        )
    }

    entry<Collection>(
        metadata = ListDetailSceneStrategy.listPane(detailPlaceholder = { NoSongOpen() })
    ) { key ->
        val viewModel: CollectionViewModel =
            koinViewModel(key = "collection:${key.type}:${key.key}") {
                parametersOf(key.type, key.key)
            }
        val state by viewModel.state.collectAsStateWithLifecycle()
        ShowMessages(viewModel.messages)
        val source =
            when (key.type) {
                CollectionType.Album -> Source.Album
                CollectionType.Artist -> Source.Artist
                CollectionType.Folder -> Source.Folder
            }

        val header = remember(key, state.view) { collectionHeader(key, state.view) }
        val coverUri =
            header.artwork.takeIf {
                state.colorFromCover == true && header.type != CollectionType.Folder
            }
        val extractedAccent = rememberCoverAccent(coverUri, key.preview.accent)
        val accent =
            when (state.colorFromCover) {
                false -> null
                null -> key.preview.accent?.let(::Color)
                true -> extractedAccent
            }

        MetadatorAccentTheme(accent = accent) {
            CollectionScreen(
                header = header,
                state = state,
                onIntent = viewModel::onIntent,
                onBack = navigator::goBack,
                onOpenTrack = { navigator.goTo(Editor(it.ref.uri, source)) },
                onOpenAlbum = { album ->
                    val albumAccent =
                        album.artworkRef
                            ?.uri
                            ?.takeIf { state.colorFromCover == true }
                            ?.let { CoverAccents[it] }
                    navigator.goTo(
                        Collection(
                            CollectionType.Album,
                            album.key,
                            album.title,
                            album.preview(albumAccent),
                        )
                    )
                },
                onEditAll = { tracks: List<Track> ->
                    navigator.goTo(BatchEditor(tracks.map { it.ref.uri }, source))
                },
                onFindLyrics = { tracks: List<Track> ->
                    navigator.goTo(BatchLyrics(tracks.map { it.ref.uri }, source))
                },
                onEditSelection = { tracks: List<Track> ->
                    navigator.goTo(BatchEditor(tracks.map { it.ref.uri }, Source.Selection))
                },
                onFindSelectionLyrics = { tracks: List<Track> ->
                    navigator.goTo(BatchLyrics(tracks.map { it.ref.uri }, Source.Selection))
                },
                onEditLyrics = { track: Track ->
                    navigator.goTo(LyricsEditor(track.ref.uri, Source.Selection))
                },
            )
        }
    }
}

/**
 * Extracts and caches the cover accent color for an album or artist page so revisiting recent pages
 * applies their theme immediately.
 */
@Composable
private fun rememberCoverAccent(uri: String?, known: Int? = null): Color? {
    val accents: ArtworkAccentSource = koinInject()
    val accent by
        produceState(initialValue = uri?.let { CoverAccents[it] } ?: known, uri) {
            value = uri?.let { key ->
                CoverAccents[key] ?: accents.fromUri(key)?.also { CoverAccents.put(key, it) }
            }
        }
    return accent?.let { Color(it) }
}

/** Accent colors are single ints, so caching recent URIs has negligible memory cost. */
private val CoverAccents = LruCache<String, Int>(32)

/**
 * Launches the system document picker for a single audio file and persists URI permissions so the
 * editor can still read (and write, if allowed) the file after a process restart.
 */
@Composable
private fun rememberOpenFileLauncher(onPicked: (Uri) -> Unit) =
    LocalContext.current.let { context ->
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            val resolver = context.contentResolver
            // Persist read and write access when both are granted, falling back to read-only
            // access.
            runCatching {
                resolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
                .onFailure {
                    runCatching {
                        resolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    }
                }
            onPicked(uri)
        }
    }

/** Placeholder shown in the detail pane on wide screens when no song is open. */
@Composable
private fun NoSongOpen() {
    Box(
        Modifier.fillMaxSize().padding(Spacing.extraLarge),
        contentAlignment = Alignment.Center,
    ) {
        PlaceholderCard(
            title = stringResource(R.string.no_song_open_title),
            description = stringResource(R.string.no_song_open_description),
            icon = Icons.Rounded.EditNote,
        )
    }
}
