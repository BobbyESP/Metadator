/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.sheet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.bobbyesp.metadator.feature.player.PlayerSheetExpansion

@Composable
internal fun rememberPlayerSheetState(): PlayerSheetState {
    val scope = rememberCoroutineScope()
    val velocityThreshold = with(LocalDensity.current) { FlingThreshold.toPx() }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val sheet = remember {
        PlayerSheetState(
            initial = if (expanded) PlayerSheetValue.Expanded else PlayerSheetValue.Collapsed,
            scope = scope,
            settleSpec = SettleSpring,
            openSpec = OpenSpring,
            velocityThreshold = velocityThreshold,
        )
    }
    LaunchedEffect(sheet) {
        snapshotFlow { sheet.transition.currentState }
            .collect { expanded = it == PlayerSheetValue.Expanded }
    }
    return sheet
}

/**
 * Coordinates non-drawing side effects for the sheet, including back handling and expansion
 * reporting.
 *
 * @param interceptBack whether Back should close an inner view inside the full player first
 */
@Composable
internal fun SheetEffects(
    sheet: PlayerSheetState,
    available: Boolean,
    expansion: PlayerSheetExpansion?,
    interceptBack: Boolean,
    onInterceptBack: () -> Unit,
) {
    LaunchedEffect(available) { if (!available) sheet.snapToCollapsed() }
    LaunchedEffect(sheet) { sheet.sync() }
    CollapseOnBack(sheet, interceptBack = interceptBack, onInterceptBack = onInterceptBack)
    DisposableEffect(sheet, expansion) {
        expansion?.source = { sheet.fraction }
        onDispose { expansion?.source = null }
    }
}

/**
 * Back closes the full player, and the gesture shows it starting to before it is let go. When there
 * is something inside to close first, Back closes that instead and shows nothing.
 */
@Composable
private fun CollapseOnBack(
    sheet: PlayerSheetState,
    interceptBack: Boolean,
    onInterceptBack: () -> Unit,
) {
    val backState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)

    LaunchedEffect(backState, sheet, interceptBack) {
        if (interceptBack) return@LaunchedEffect
        snapshotFlow {
            (backState.transitionState as? NavigationEventTransitionState.InProgress)
                ?.latestEvent
                ?.progress
        }
            .collect { progress -> if (progress != null) sheet.previewCollapse(progress) }
    }
    val expanded by remember(sheet) { computedStateOf { sheet.isExpanded } }
    NavigationBackHandler(
        state = backState,
        isBackEnabled = expanded,
        onBackCancelled = { if (!interceptBack) sheet.expand() },
        onBackCompleted = { if (interceptBack) onInterceptBack() else sheet.collapse() },
    )
}

/**
 * Applies spring overshoot beyond the transition's clamped endpoints by slightly scaling the
 * expanded screen up on positive overshoot and dipping the collapsed bar down on negative
 * overshoot.
 */
internal fun Modifier.bounce(sheet: PlayerSheetState): Modifier = graphicsLayer {
    val overshoot = sheet.overshoot
    if (overshoot > 0f) {
        val scale = 1f + overshoot * EXPANDED_SWELL
        scaleX = scale
        scaleY = scale
    } else if (overshoot < 0f) {
        translationY = -overshoot * size.height * COLLAPSED_DIP
    }
}
