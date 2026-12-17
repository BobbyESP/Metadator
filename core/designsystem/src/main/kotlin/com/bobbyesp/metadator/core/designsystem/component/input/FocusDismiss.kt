/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.component.input

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.modifier.ModifierLocalMap
import androidx.compose.ui.modifier.ModifierLocalModifierNode
import androidx.compose.ui.modifier.modifierLocalMapOf
import androidx.compose.ui.modifier.modifierLocalOf
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.unit.IntSize
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Drops text focus and hides the keyboard when the user taps anywhere that is not a text input,
 * when a back gesture starts, and when the keyboard is closed by back.
 *
 * Apply it once at the root of each window: the navigation host, and the content of every sheet or
 * dialog that holds a text input, since those are separate windows. Pointer events are only
 * observed, never consumed, so buttons, rows and menus react as usual. A drag or scroll is not a
 * tap, and a tap on a [keepFocusOnTap] input keeps focus.
 *
 * The nodes never share pointer input with their siblings. A modal sheet draws its scrim as a
 * sibling of the sheet, and sharing would hand every tap on the sheet to the scrim, which closes
 * it.
 */
@Composable
fun Modifier.clearFocusOnTapOutside(): Modifier {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val dispatcher = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    LaunchedEffect(focusManager, keyboard, dispatcher, ime, density) {
        launch {
            dispatcher
                ?.transitionState
                ?.map { it is NavigationEventTransitionState.InProgress }
                ?.distinctUntilChanged()
                ?.filter { it }
                ?.collect { release(focusManager, keyboard) }
        }
        launch {
            var shown = false
            snapshotFlow { ime.getBottom(density) > 0 }
                .distinctUntilChanged()
                .collect { visible ->
                    if (shown && !visible) release(focusManager, keyboard)
                    shown = visible
                }
        }
    }
    return this then ClearFocusOnTapElement
}

/**
 * Marks a text input so that a tap on it does not clear focus under [clearFocusOnTapOutside].
 * Shared text inputs already carry it.
 */
fun Modifier.keepFocusOnTap(): Modifier = this then KeepFocusOnTapElement

private fun release(focusManager: FocusManager, keyboard: SoftwareKeyboardController?) {
    focusManager.clearFocus()
    keyboard?.hide()
}

private class TapRecord {
    var insideInput = false
}

private val LocalTapRecord = modifierLocalOf<TapRecord?> { null }

private data object ClearFocusOnTapElement : ModifierNodeElement<ClearFocusOnTapNode>() {
    override fun create() = ClearFocusOnTapNode()

    override fun update(node: ClearFocusOnTapNode) = Unit
}

private class ClearFocusOnTapNode :
    Modifier.Node(),
    PointerInputModifierNode,
    ModifierLocalModifierNode,
    CompositionLocalConsumerModifierNode {
    private val record = TapRecord()
    private var candidate = false
    private var downAt = Offset.Zero

    override val providedValues: ModifierLocalMap = modifierLocalMapOf(LocalTapRecord to record)

    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize,
    ) {
        val changes = pointerEvent.changes
        when (pass) {
            PointerEventPass.Initial ->
                when (pointerEvent.type) {
                    PointerEventType.Press -> {
                        candidate = changes.size == 1
                        record.insideInput = false
                        downAt = changes.first().position
                    }
                    PointerEventType.Move ->
                        if (candidate) {
                            val slop = currentValueOf(LocalViewConfiguration).touchSlop
                            if (changes.any { (it.position - downAt).getDistance() > slop }) {
                                candidate = false
                            }
                        }
                }
            PointerEventPass.Final ->
                if (pointerEvent.type == PointerEventType.Release && candidate) {
                    candidate = false
                    if (!record.insideInput) {
                        release(
                            currentValueOf(LocalFocusManager),
                            currentValueOf(LocalSoftwareKeyboardController),
                        )
                    }
                }
            else -> Unit
        }
    }

    override fun onCancelPointerInput() {
        candidate = false
    }
}

private data object KeepFocusOnTapElement : ModifierNodeElement<KeepFocusOnTapNode>() {
    override fun create() = KeepFocusOnTapNode()

    override fun update(node: KeepFocusOnTapNode) = Unit
}

private class KeepFocusOnTapNode :
    Modifier.Node(), PointerInputModifierNode, ModifierLocalModifierNode {
    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize,
    ) {
        if (pass == PointerEventPass.Initial && pointerEvent.type == PointerEventType.Press) {
            LocalTapRecord.current?.insideInput = true
        }
    }

    override fun onCancelPointerInput() = Unit
}
