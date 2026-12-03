/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.DropdownMenuPopupPositionProvider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MenuGroupShapes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.bobbyesp.metadator.core.designsystem.blur.BlurDefaults
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.LocalBackdropSource
import com.bobbyesp.metadator.core.designsystem.blur.blurHalo
import com.bobbyesp.metadator.core.designsystem.blur.frosted

/** One thing a menu can do. */
@Immutable
class MenuAction(
    val text: String,
    val icon: ImageVector,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/**
 * A menu in Material's expressive style: a floating group whose items take on its rounded corners.
 * Each group is a unit, so a menu with two kinds of items (for example, choices followed by an
 * action) is built as two groups separated by a gap.
 *
 * When shown over a screen the shell records (see [LocalBackdropSource]), the menu has a frosted
 * background and, on devices that can draw one, a blur halo lifting it off the screen. Anywhere
 * else it falls back to Material's standard menu, shadow included.
 */
@Composable
fun PopupMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val backdrop = LocalBackdropSource.current
    if (backdrop != null && BlurDefaults.isHaloAvailable) {
        HaloMenuPopup(expanded, onDismissRequest, backdrop, modifier, content)
    } else {
        DropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            content = content,
        )
    }
}

/**
 * One group of a [PopupMenu]: the group at [index] out of [count], which determines its corner
 * shape.
 */
@Composable
fun PopupMenuGroup(index: Int = 0, count: Int = 1, content: @Composable ColumnScope.() -> Unit) {
    val shapes = MenuDefaults.groupShape(index, count)
    val backdrop = LocalBackdropSource.current
    if (backdrop == null) {
        DropdownMenuGroup(
            shapes = shapes,
            contentPadding = MenuGroupContentPadding,
            content = content,
        )
        return
    }
    // The frost is applied on a wrapper rather than through the group's modifier, because
    // DropdownMenuGroup applies its modifier inside its own container.
    val shape = shapes.shape
    Box(
        // The menu's halo is what lifts the group. Where the halo is unavailable (Android 12),
        // fall back to Material's shadow. It is drawn here, outside the frost, because the frost
        // clips to the shape and would cut off a shadow drawn by the group itself.
        Modifier.shadow(
                elevation =
                    if (BlurDefaults.isHaloAvailable) 0.dp else MenuDefaults.ShadowElevation,
                shape = shape,
            )
            .frosted(
                source = backdrop,
                containerColor = MenuDefaults.groupStandardContainerColor,
                shape = shape,
            )
    ) {
        DropdownMenuGroup(
            // Same shape whether hovered or not, so the group always matches the frost clipped
            // around it.
            shapes = MenuGroupShapes(shape = shape, inactiveShape = shape),
            containerColor = Color.Transparent,
            shadowElevation = 0.dp,
            contentPadding = MenuGroupContentPadding,
            content = content,
        )
    }
}

/**
 * Matches the 4 dp horizontal inset Material's expressive menu items apply around their pills so
 * the first and last items sit as far from the top and bottom of the group as from its sides.
 */
private val MenuGroupContentPadding = PaddingValues(vertical = 4.dp)

/** A menu of plain actions. Choosing one closes the menu first, so it never outlives its screen. */
@Composable
fun ActionMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    actions: List<MenuAction>,
    modifier: Modifier = Modifier,
) {
    PopupMenu(expanded, onDismissRequest, modifier) {
        PopupMenuGroup {
            actions.forEachIndexed { index, action ->
                DropdownMenuItem(
                    onClick = {
                        onDismissRequest()
                        action.onClick()
                    },
                    text = { Text(action.text) },
                    shape = MenuDefaults.itemShape(index, actions.size).shape,
                    leadingIcon = { Icon(action.icon, contentDescription = null) },
                    enabled = action.enabled,
                )
            }
        }
    }
}

/**
 * Material's menu popup, lifted off the content beneath it by a blur halo instead of a shadow: the
 * content around the menu is blurred, most strongly at the menu's edge, fading back to sharp a
 * short distance out.
 *
 * A popup's window is only as large as its content, so the halo needs padding inside the window to
 * draw into. Two adjustments keep that padding invisible:
 * - the menu is positioned where Material would place it, as if the padding were not there;
 * - a tap on the halo dismisses the menu, just like a tap anywhere outside it.
 */
@Composable
private fun HaloMenuPopup(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    backdrop: BlurSource,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val spread = BlurDefaults.MenuHaloSpread
    val marginPx = with(LocalDensity.current) { BlurDefaults.haloMargin(spread).roundToPx() }
    val menuPosition =
        MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Below)
    val positionProvider =
        remember(menuPosition, marginPx) { HaloMarginPositionProvider(menuPosition, marginPx) }
    val dismiss by rememberUpdatedState(onDismissRequest)

    // The halo runs its own animation instead of Material's open animation. Inside that one it
    // would be scaled by the menu's spring, overshoot included, and clipped to the menu's bounds
    // while the menu fades in. The motion scheme's effects specs never overshoot.
    val haloStrength = remember { Animatable(0f) }
    val enterSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val exitSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    LaunchedEffect(expanded) {
        if (expanded) {
            haloStrength.snapTo(0f)
            haloStrength.animateTo(1f, enterSpec)
        } else {
            haloStrength.animateTo(0f, exitSpec)
        }
    }

    DropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        // Material applies this modifier outside its scale and fade animation, which affects only
        // the menu. That keeps the halo out of it.
        modifier =
            modifier
                // A tap in the halo margin, outside the menu itself, dismisses the menu.
                .pointerInput(marginPx) {
                    detectTapGestures { tap ->
                        val menu =
                            IntRect(
                                left = marginPx,
                                top = marginPx,
                                right = size.width - marginPx,
                                bottom = size.height - marginPx,
                            )
                        if (!menu.contains(IntOffset(tap.x.toInt(), tap.y.toInt()))) dismiss()
                    }
                }
                .blurHalo(
                    source = backdrop,
                    // The halo follows the menu's outer corners, so all its groups read as a
                    // single menu.
                    shape = MenuDefaults.groupShape(index = 0, count = 1).shape,
                    spread = spread,
                    strength = { haloStrength.value },
                    reserveSpace = true,
                ),
        popupPositionProvider = positionProvider,
        properties = HaloMenuProperties,
        content = content,
    )
}

/**
 * Places the menu where [menu] would, as if the popup were only the menu, then moves the popup out
 * by [margin] so the surrounding halo lands around it.
 */
private class HaloMarginPositionProvider(
    private val menu: DropdownMenuPopupPositionProvider,
    private val margin: Int,
) : DropdownMenuPopupPositionProvider {

    override val transformOrigin
        get() = menu.transformOrigin

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val menuSize =
            IntSize(
                (popupContentSize.width - 2 * margin).coerceAtLeast(0),
                (popupContentSize.height - 2 * margin).coerceAtLeast(0),
            )
        val position = menu.calculatePosition(anchorBounds, windowSize, layoutDirection, menuSize)
        return IntOffset(position.x - margin, position.y - margin)
    }
}

/**
 * Material's menu properties, unclipped: the menu itself is kept on screen by the position above,
 * and a window kept on screen as a whole would push the menu off its place to fit a halo that may
 * run past the screen's edge.
 */
private val HaloMenuProperties =
    PopupProperties(
        focusable = true,
        dismissOnBackPress = true,
        dismissOnClickOutside = true,
        clippingEnabled = false,
        usePlatformDefaultWidth = false,
    )
