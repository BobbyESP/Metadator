/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.ui.snackbar

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo

/**
 * Where the screen on display keeps its controls at the bottom, so that what floats over every
 * screen (the snackbar) stays clear of them.
 *
 * Controls report their top edge in the window rather than a height: it already holds the
 * navigation bar, the padding around the control and the slide of an animation, wherever the
 * control sits, in either pane of a list-detail layout. The highest of them wins, so a message
 * raised from one pane never covers the controls of the other.
 *
 * What it holds is snapshot state meant to be read while laying out or in a `snapshotFlow`, never
 * in composition: a control that slides in reports a new position on every frame.
 */
@Stable
class BottomControls {
    private val tops = mutableStateMapOf<Any, Float>()

    internal fun report(owner: Any, top: Float) {
        tops[owner] = top
    }

    internal fun remove(owner: Any) {
        tops.remove(owner)
    }

    /**
     * How far above the bottom of a window [windowHeight] tall the highest control starts, in
     * pixels; 0 when there is none, or when it is still below the window.
     */
    fun clearance(windowHeight: Float): Float {
        val highest = tops.values.minOrNull() ?: return 0f
        return (windowHeight - highest).coerceAtLeast(0f)
    }
}

/** The shell provides the registry its destinations report to; a preview gets a lone one. */
val LocalBottomControls = staticCompositionLocalOf { BottomControls() }

/**
 * Marks this as a control the user needs at the bottom of the screen: a floating toolbar, a save
 * button, an apply bar. Snackbars are kept above it. Place it after the paddings that position the
 * control, so that it measures the control and not the space around it.
 */
fun Modifier.bottomControl(): Modifier = this then BottomControlElement

private data object BottomControlElement : ModifierNodeElement<BottomControlNode>() {
    override fun create() = BottomControlNode()

    override fun update(node: BottomControlNode) = Unit

    override fun InspectorInfo.inspectableProperties() {
        name = "bottomControl"
    }
}

private class BottomControlNode :
    Modifier.Node(), GlobalPositionAwareModifierNode, CompositionLocalConsumerModifierNode {
    private var reportedTo: BottomControls? = null

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val controls = currentValueOf(LocalBottomControls)
        if (controls !== reportedTo) reportedTo?.remove(this)
        reportedTo = controls
        controls.report(this, coordinates.positionInWindow().y)
    }

    override fun onDetach() {
        reportedTo?.remove(this)
        reportedTo = null
    }
}
