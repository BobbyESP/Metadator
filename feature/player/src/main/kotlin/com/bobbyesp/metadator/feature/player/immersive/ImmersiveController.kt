/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.immersive

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalInspectionMode
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/**
 * Whether the player's controls are hidden for the lyrics to have the screen. They hide after a
 * while without a touch, or by hand, and come back on a tap, a mouse moving or Back. Scrolling the
 * lyrics leaves them hidden.
 */
@Stable
internal class ImmersiveController(initialImmersive: Boolean = false) {
    var isImmersive by mutableStateOf(initialImmersive)
        internal set

    /** Changes on every interaction, which starts the wait before hiding again. */
    internal var interactionEpoch by mutableIntStateOf(0)
        private set

    /** Shows the controls and starts waiting again. */
    fun wake() {
        isImmersive = false
        interactionEpoch++
    }

    /** Starts waiting again, so the controls do not hide while they are being used. */
    fun bumpActivity() {
        interactionEpoch++
    }

    fun enter() {
        isImmersive = true
    }
}

/** An [ImmersiveController] that [HideWhenIdle] drives. */
@Composable
internal fun rememberImmersiveController(allowed: Boolean, canHide: Boolean): ImmersiveController {
    val controller = remember { ImmersiveController() }
    HideWhenIdle(controller, allowed = allowed, canHide = canHide)
    return controller
}

/**
 * Hides the controls after [timeoutMs] without interaction while [canHide], and shows them as soon
 * as full screen is not [allowed].
 *
 * @param allowed whether the lyrics can have the screen at all: they are synced and showing, and
 *   the sheet is at rest
 * @param canHide whether the controls go by themselves, which is only while the song plays and the
 *   lyrics follow it. Hidden by hand, they stay hidden either way.
 */
@Composable
internal fun HideWhenIdle(
    controller: ImmersiveController,
    allowed: Boolean,
    canHide: Boolean,
    timeoutMs: Long = IMMERSIVE_IDLE_TIMEOUT_MS,
) {
    val inspection = LocalInspectionMode.current
    LaunchedEffect(
        controller,
        allowed,
        canHide,
        controller.interactionEpoch,
        controller.isImmersive,
        inspection,
    ) {
        if (inspection) return@LaunchedEffect
        if (!allowed) {
            controller.isImmersive = false
            return@LaunchedEffect
        }
        if (canHide && !controller.isImmersive) {
            delay(timeoutMs.milliseconds)
            controller.isImmersive = true
        }
    }
}

private const val IMMERSIVE_IDLE_TIMEOUT_MS = 5_500L
