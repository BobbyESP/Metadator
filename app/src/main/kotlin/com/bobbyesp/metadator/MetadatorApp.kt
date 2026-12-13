/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import com.bobbyesp.metadator.analytics.api.Screen
import com.bobbyesp.metadator.analytics.api.Source
import com.bobbyesp.metadator.core.designsystem.blur.LocalBackdropSource
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.blur.outOfFocus
import com.bobbyesp.metadator.core.designsystem.blur.rememberBlurSource
import com.bobbyesp.metadator.core.navigation.Collection
import com.bobbyesp.metadator.core.navigation.Editor
import com.bobbyesp.metadator.core.navigation.Library
import com.bobbyesp.metadator.core.navigation.LyricsEditor
import com.bobbyesp.metadator.core.navigation.MetadatorNavDisplay
import com.bobbyesp.metadator.core.navigation.overlay.rememberOverlaySceneStrategy
import com.bobbyesp.metadator.core.navigation.pane.sharingTheWindow
import com.bobbyesp.metadator.core.navigation.rememberNavigator
import com.bobbyesp.metadator.core.ui.snackbar.BottomControls
import com.bobbyesp.metadator.core.ui.snackbar.LocalBottomControls
import com.bobbyesp.metadator.core.ui.snackbar.MetadatorSnackbarHost
import com.bobbyesp.metadator.core.ui.viewmodel.LocalSnackbarHostState
import com.bobbyesp.metadator.feature.batch.batchSection
import com.bobbyesp.metadator.feature.editor.editorSection
import com.bobbyesp.metadator.feature.library.librarySection
import com.bobbyesp.metadator.feature.lyrics.lyricsSection
import com.bobbyesp.metadator.feature.player.PlayerLayout
import com.bobbyesp.metadator.feature.player.PlayerSheet
import com.bobbyesp.metadator.feature.player.PlayerSheetDefaults
import com.bobbyesp.metadator.feature.player.rememberPlayerSheetExpansion
import com.bobbyesp.metadator.feature.settings.settingsSection
import com.bobbyesp.metadator.player.api.PlayerController
import org.koin.compose.koinInject

/**
 * Root app shell hosting a single back stack and navigation display. Scene strategies choose the
 * layout, placing overlays first and then list-detail to show the editor beside the library on wide
 * windows. The shell also owns the global snackbar and the expandable player sheet.
 *
 * @param startStack the screens open at start, the last on top
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun MetadatorApp(onExit: () -> Unit, startStack: List<NavKey> = listOf(Library)) {
    val backStack = rememberNavBackStack(*startStack.toTypedArray())
    val navigator = rememberNavigator(backStack, onExit)
    val overlay = rememberOverlaySceneStrategy<NavKey>()
    val listDetail = rememberListDetailSceneStrategy<NavKey>(directive = paneDirective())
    val strategies =
        remember(overlay, listDetail) { listOf(overlay, listDetail.sharingTheWindow()) }

    val entries =
        remember(navigator) {
            entryProvider {
                librarySection(navigator)
                editorSection(navigator)
                lyricsSection(navigator)
                batchSection(navigator)
                settingsSection(navigator)
            }
        }
    val snackbarHostState = LocalSnackbarHostState.current

    // Show the player only while browsing because editors have their own controls and need the
    // room.
    val top = backStack.lastOrNull()
    val showPlayer = top == Library || top is Collection
    val playback = koinInject<PlayerController>().state.collectAsStateWithLifecycle()
    val playerActive by remember(playback) { computedStateOf { playback.value.isActive } }
    val bottomControls = remember { BottomControls() }

    val window = LocalWindowInfo.current.containerSize
    val playerLayout =
        with(LocalDensity.current) {
            PlayerLayout.forWindow(width = window.width.toDp(), height = window.height.toDp())
        }
    val playerExpansion = rememberPlayerSheetExpansion()

    TrackScreens {
        if (playerExpansion.fraction == 1f) Screen.Player
        // Report neither screen while the sheet is mid-drag because the user can still cancel it.
        else if (playerExpansion.fraction > 0f) null else backStack.lastOrNull()?.screen
    }

    val backdrop = rememberBlurSource()

    val behindPlayer =
        remember(playerExpansion) { { playerExpansion.fraction.let { if (it < 1f) it else 0f } } }
    val surface = MaterialTheme.colorScheme.surface

    Surface(color = surface) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxSize()
                    // Apply the scrim outside the scale transform so the exposed edges are dimmed
                    // too.
                    .outOfFocus(behindPlayer, MaterialTheme.colorScheme.scrim)
                    .graphicsLayer {
                        val scale = 1f - behindPlayer() * RECEDE_BEHIND_PLAYER
                        scaleX = scale
                        scaleY = scale
                    }
            ) {
                CompositionLocalProvider(
                    LocalBackdropSource provides backdrop,
                    LocalBottomControls provides bottomControls,
                ) {
                    // Record the window background with the screens so blur layers do not expose
                    // their own background color through pane gaps.
                    MetadatorNavDisplay(
                        backStack = backStack,
                        navigator = navigator,
                        sceneStrategies = strategies,
                        entryProvider = entries,
                        modifier = Modifier.blurSource(backdrop).background(surface),
                    )
                    MetadatorSnackbarHost(
                        snackbarHostState,
                        modifier = Modifier.align(Alignment.BottomCenter),
                        clearance = {
                            if (showPlayer && playerActive) PlayerSheetDefaults.CollapsedClearance
                            else 0.dp
                        },
                    )
                }
            }

            PlayerSheet(
                visible = showPlayer,
                onEdit = { uri -> navigator.goTo(Editor(uri, Source.Player)) },
                onEditLyrics = { uri -> navigator.goTo(LyricsEditor(uri, Source.Player)) },
                layout = playerLayout,
                expansion = playerExpansion,
                backdrop = backdrop,
            )
        }
    }
}

/** Scale reduction applied to the screens behind the player as it expands. */
private const val RECEDE_BEHIND_PLAYER = 0.06f

/**
 * Returns the window's pane directive with automatic focus disabled. Without this, entering
 * list-detail mode (such as on rotation) moves focus to the library's search field and opens the
 * keyboard unexpectedly.
 *
 * Constructed field by field because `copy` has no parameter for
 * `shouldAutoFocusCurrentDestination` and resets it to true.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun paneDirective(): PaneScaffoldDirective {
    val default = calculatePaneScaffoldDirective(currentWindowAdaptiveInfoV2())
    return remember(default) {
        PaneScaffoldDirective(
            maxHorizontalPartitions = default.maxHorizontalPartitions,
            horizontalPartitionSpacerSize = default.horizontalPartitionSpacerSize,
            maxVerticalPartitions = default.maxVerticalPartitions,
            verticalPartitionSpacerSize = default.verticalPartitionSpacerSize,
            defaultPanePreferredWidth = default.defaultPanePreferredWidth,
            defaultPanePreferredHeight = default.defaultPanePreferredHeight,
            excludedBounds = default.excludedBounds,
            shouldAutoFocusCurrentDestination = false,
        )
    }
}
