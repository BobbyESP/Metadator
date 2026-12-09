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
import com.bobbyesp.metadator.feature.player.PlayerLayout
import com.bobbyesp.metadator.feature.player.PlayerSheet
import com.bobbyesp.metadator.feature.player.PlayerSheetDefaults
import com.bobbyesp.metadator.feature.player.rememberPlayerSheetExpansion
import com.bobbyesp.metadator.feature.settings.settingsSection
import com.bobbyesp.metadator.player.api.PlayerController
import org.koin.compose.koinInject

/**
 * The app shell: one back stack, one display. Strategies decide the layout: overlays first, then
 * list-detail, which puts the editor beside the library on a wide window. The shell owns what
 * floats over every screen: the snackbar and the player, which is a bar that opens to full screen.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun MetadatorApp(onExit: () -> Unit) {
    val backStack = rememberNavBackStack(Library)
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
                batchSection(navigator)
                settingsSection(navigator)
            }
        }
    val snackbarHostState = LocalSnackbarHostState.current

    // the player belongs to browsing. the editors have their own controls and need the room.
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
        // On its way, so neither: a finger can still take it back to where it was.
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
                    // Dimmed outside the scale, so that the edge it leaves is dimmed too.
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
                    // The window's color is recorded with the screens: where a pane leaves a gap,
                    // whatever blurs this would otherwise show its own background color there.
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
                layout = playerLayout,
                expansion = playerExpansion,
                backdrop = backdrop,
            )
        }
    }
}

/** How much smaller the screens get as the player opens over them, which sets them back. */
private const val RECEDE_BEHIND_PLAYER = 0.06f

/**
 * The window's own directive, but the scaffold does not move the focus to the pane it shows. It
 * would whenever the layout turns into list-detail, as on a rotation, and the first thing to take
 * it in the library is the search field: the keyboard came up over a library nobody was searching.
 *
 * Built field by field: `copy` has no parameter for it, and sets it back to true.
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
