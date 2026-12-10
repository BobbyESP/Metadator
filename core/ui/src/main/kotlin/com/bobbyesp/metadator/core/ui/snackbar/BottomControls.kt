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
 * Tracks the top edge of bottom-anchored controls on screen so global snackbars stay clear of them.
 *
 * Controls report their top y-coordinate in window coordinates rather than a height because that
 * already accounts for navigation bars, surrounding padding, and slide animations across either
 * pane of a list-detail layout. The highest control wins so a message from one pane never covers
 * controls in the other.
 *
 * Read [clearance] only during layout or inside a `snapshotFlow`, never in composition, because an
 * animating control updates its position on every frame.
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
 * Marks a bottom-anchored control (such as a floating toolbar, save button, or apply bar) so
 * snackbars stay above it. Place this modifier after positioning padding so it measures the control
 * itself rather than surrounding space.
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
