/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.ui.snackbar

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest

/**
 * The app's snackbar host. Put it at the bottom of the window; it lifts itself over what the screen
 * keeps there ([bottomControl]), over the keyboard, and over the navigation bar, and a message can
 * be swiped away.
 *
 * The lift follows the controls with the theme's spatial spring and is read while placing, so a
 * control sliding in moves the snackbar without recomposing anything.
 *
 * @param clearance room to keep free above the navigation bar, for what the shell itself floats at
 *   the bottom (the player bar). Read while animating, so it may be a lambda over state.
 */
@Composable
fun MetadatorSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    clearance: () -> Dp = { 0.dp },
) {
    val controls = LocalBottomControls.current
    val latestClearance by rememberUpdatedState(clearance)
    val windowHeight = LocalWindowInfo.current.containerSize.height
    val navigationBars = WindowInsets.navigationBars
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val lift = remember { Animatable(0f) }

    LaunchedEffect(controls, windowHeight, density, spec) {
        snapshotFlow {
            val aboveNavigation =
                navigationBars.getBottom(density) +
                    with(density) { latestClearance().coerceAtLeast(Spacing.medium).toPx() }
            val aboveControls =
                controls.clearance(windowHeight.toFloat()) + with(density) { Spacing.small.toPx() }
            max(aboveNavigation, aboveControls)
        }
            .collectLatest { lift.animateTo(it, spec) }
    }

    SnackbarHost(
        hostState,
        modifier.offset {
            // The keyboard moves with the user's finger or its own animation: followed as it
            // comes, not smoothed a second time.
            val aboveKeyboard = ime.getBottom(this) + Spacing.medium.roundToPx()
            IntOffset(0, -max(lift.value.roundToInt(), aboveKeyboard))
        },
    ) { data ->
        DismissableSnackbar(data)
    }
}

/** A swipe either way sends the message away; its action, if it has one, stays a tap. */
@Composable
private fun DismissableSnackbar(data: SnackbarData) {
    val state = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = state,
        backgroundContent = {},
        modifier =
            Modifier.semantics {
                dismiss {
                    data.dismiss()
                    true
                }
            },
        onDismiss = { data.dismiss() },
    ) {
        Snackbar(data)
    }
}
