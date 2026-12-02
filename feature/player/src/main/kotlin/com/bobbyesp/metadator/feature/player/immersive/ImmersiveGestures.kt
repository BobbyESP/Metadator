/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.immersive

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput

/*
 * Both watch the pointer from one input node keyed on the controller only, and read whether they
 * are enabled as they go. Re-keying it on `enabled` would restart the node, and that flips as soon
 * as the sheet starts to move: the drag that moved it would be cancelled.
 */

/**
 * Watches the pointer without taking it: a press with the controls shown starts the wait again, and
 * a mouse or stylus moving brings hidden controls back.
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
 * While the controls are hidden, a tap anywhere in this brings them back and goes no further, so it
 * does not also seek to a line or press a control that is fading. A drag is let through, so the
 * lyrics still scroll.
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
                            trackedId = null
                            movedPastSlop = true
                        }
                    }
                    PointerEventType.Move -> {
                        val id = trackedId
                        if (id != null && !movedPastSlop) {
                            val change = event.changes.firstOrNull { it.id == id }
                            if (
                                change != null &&
                                    (change.position - downPosition).getDistanceSquared() >
                                        touchSlopSq
                            ) {
                                movedPastSlop = true
                                trackedId = null
                            }
                        }
                    }
                    PointerEventType.Release -> {
                        val id = trackedId
                        if (id != null) {
                            val up = event.changes.firstOrNull { it.id == id }
                            if (up != null && !up.pressed) {
                                val isTap =
                                    !movedPastSlop &&
                                        (up.position - downPosition).getDistanceSquared() <=
                                            touchSlopSq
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
