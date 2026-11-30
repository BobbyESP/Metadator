/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/**
 * Coordinates the calm fullscreen lyrics experience: automatically hides player chrome after a
 * period of inactivity while synced lyrics play, supports manual fullscreen toggling, and wakes
 * immediately on pointer movement, background taps, scrolling, or Back.
 */
@Stable
internal class ImmersiveController(initialImmersive: Boolean = false) {
    var isImmersive by mutableStateOf(initialImmersive)
        internal set

    internal var interactionEpoch by mutableIntStateOf(0)
        private set

    /** Shows chrome immediately and restarts the inactivity countdown. */
    fun wake() {
        isImmersive = false
        interactionEpoch++
    }

    /** Records user interaction while chrome is visible so it does not hide mid-use. */
    fun bumpActivity() {
        interactionEpoch++
    }

    /** Enters immersive fullscreen immediately (used by the manual toggle button). */
    fun enter() {
        isImmersive = true
    }

    fun toggle() {
        if (isImmersive) wake() else enter()
    }
}

/**
 * Remembers an [ImmersiveController] that automatically transitions into immersive mode after
 * [timeoutMs] of inactivity whenever [eligible] is true, and immediately exits whenever [eligible]
 * becomes false (paused, browsing lyrics, switching to queue, or dragging the sheet).
 */
@Composable
internal fun rememberImmersiveController(
    eligible: Boolean,
    timeoutMs: Long = IMMERSIVE_IDLE_TIMEOUT_MS,
    initialImmersive: Boolean = false,
): ImmersiveController {
    val controller = remember { ImmersiveController(initialImmersive = initialImmersive) }
    val inspection = LocalInspectionMode.current
    LaunchedEffect(
        controller,
        eligible,
        controller.interactionEpoch,
        controller.isImmersive,
        inspection,
    ) {
        if (inspection) return@LaunchedEffect
        if (!eligible) {
            controller.isImmersive = false
            return@LaunchedEffect
        }
        if (!controller.isImmersive) {
            delay(timeoutMs.milliseconds)
            controller.isImmersive = true
        }
    }
    return controller
}

/**
 * Observes pointer activity without consuming events:
 * - Touch presses while chrome is visible reset the idle countdown so controls never vanish
 *   mid-use.
 * - Mouse, trackpad, or stylus movement wakes hidden chrome immediately on tablets and desktops.
 *
 * Keeps a single stable `pointerInput(controller)` node attached even when [enabled] toggles (e.g.
 * when `settled` flips false on pixel 1 of dragging the player sheet down), so toggling [enabled]
 * never tears down the modifier chain or cancels an in-progress child drag gesture.
 */
@Composable
internal fun Modifier.wakeOnPointerActivity(
    controller: ImmersiveController,
    enabled: Boolean,
): Modifier {
    val currentEnabled by rememberUpdatedState(enabled)
    return pointerInput(controller) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (!currentEnabled) continue
                when (event.type) {
                    PointerEventType.Press -> {
                        if (!controller.isImmersive) controller.bumpActivity()
                    }
                    PointerEventType.Move -> {
                        val nonTouch =
                            event.changes.any {
                                it.type == PointerType.Mouse || it.type == PointerType.Stylus
                            }
                        if (nonTouch) {
                            if (controller.isImmersive) controller.wake()
                            else controller.bumpActivity()
                        }
                    }
                }
            }
        }
    }
}

/**
 * Intercepts single taps anywhere inside this subtree while [controller] is immersive, waking
 * hidden chrome without letting the tap trigger underlying click targets (such as seeking a lyric
 * line or pressing a fading control). Drags beyond touch slop pass through untouched so vertical
 * scrolling continues to work naturally.
 *
 * Keeps a single stable `pointerInput(controller)` node attached so toggling [enabled] never
 * interrupts an in-progress child gesture.
 */
@Composable
internal fun Modifier.wakeOnTapWhenImmersive(
    controller: ImmersiveController,
    enabled: Boolean = true,
): Modifier {
    val currentEnabled by rememberUpdatedState(enabled)
    return pointerInput(controller) {
        val touchSlopSq = viewConfiguration.touchSlop * viewConfiguration.touchSlop
        awaitPointerEventScope {
            var trackedId: PointerId? = null
            var downPosition = Offset.Zero
            var movedPastSlop = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (!currentEnabled || !controller.isImmersive) {
                    trackedId = null
                    movedPastSlop = false
                    continue
                }
                when (event.type) {
                    PointerEventType.Press -> {
                        if (trackedId == null && event.changes.size == 1) {
                            val down = event.changes.first()
                            if (down.pressed && !down.previousPressed) {
                                trackedId = down.id
                                downPosition = down.position
                                movedPastSlop = false
                            }
                        } else {
                            // Second finger down: multi-touch, not a single tap.
                            trackedId = null
                            movedPastSlop = true
                        }
                    }
                    PointerEventType.Move -> {
                        val id = trackedId
                        if (id != null && !movedPastSlop) {
                            val change = event.changes.firstOrNull { it.id == id }
                            if (change != null) {
                                val delta = change.position - downPosition
                                if (delta.getDistanceSquared() > touchSlopSq) {
                                    movedPastSlop = true
                                    trackedId = null
                                }
                            }
                        }
                    }
                    PointerEventType.Release -> {
                        val id = trackedId
                        if (id != null) {
                            val up = event.changes.firstOrNull { it.id == id }
                            if (up != null && !up.pressed) {
                                val delta = up.position - downPosition
                                val isTap =
                                    !movedPastSlop && delta.getDistanceSquared() <= touchSlopSq
                                trackedId = null
                                movedPastSlop = false
                                if (isTap) {
                                    up.consume()
                                    controller.wake()
                                }
                            }
                        }
                    }
                    else -> {
                        if (event.changes.none { it.pressed }) {
                            trackedId = null
                            movedPastSlop = false
                        }
                    }
                }
            }
        }
    }
}

/**
 * Hides Android's status and navigation bars while [immersive] is true and unconditionally restores
 * them when exiting immersive mode or leaving composition. Safe no-op in Compose previews.
 */
@Composable
internal fun ImmersiveSystemBars(immersive: Boolean) {
    if (LocalInspectionMode.current) return
    val view = LocalView.current
    val activity = LocalContext.current.findActivity() ?: return
    val window = activity.window ?: return

    LaunchedEffect(window, view, immersive) {
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (immersive) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    DisposableEffect(window, view) {
        onDispose {
            WindowCompat.getInsetsController(window, view)
                .show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

/** How long after the last interaction before wide-screen synced lyrics enter fullscreen. */
internal const val IMMERSIVE_IDLE_TIMEOUT_MS = 5_500L
