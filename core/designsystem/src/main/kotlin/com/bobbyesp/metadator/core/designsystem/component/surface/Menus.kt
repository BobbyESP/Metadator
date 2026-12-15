/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.component.surface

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
 * Material Expressive floating menu whose grouped items share rounded outer corners. Build menus
 * with distinct item categories (such as choices followed by an action) as separate
 * [PopupMenuGroup]s.
 *
 * When shown over a screen recorded in [LocalBackdropSource], renders with a frosted background
 * and, on supported devices, a blur halo; otherwise falls back to Material's standard menu and
 * shadow.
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
 * Single visual group inside a [PopupMenu]. [index] and [count] determine its outer and inner
 * corner radii.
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
    // Apply frost on a wrapper because DropdownMenuGroup applies its modifier inside its container.
    val shape = shapes.shape
    Box(
        // Fall back to Material's shadow when halos are unavailable (Android 12), drawn outside
        // the frost so the frost clip does not crop the shadow.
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
            // Keep one shape across hover states so the group always matches the clipped frost.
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
 * Material menu popup lifted by a blur halo instead of a shadow.
 *
 * Because a popup window only wraps its content, the halo reserves padding around the menu inside
 * the window. [HaloMarginPositionProvider] offsets the popup so the menu lands in its standard
 * position, and taps inside the halo margin dismiss the menu like outside taps.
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

    // Animate halo strength independently with non-overshooting effects specs so Material's spring
    // open animation never scales or clips the halo.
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
        // DropdownMenuPopup applies this modifier outside its scale and fade animation, keeping
        // the halo independent of the menu transition.
        modifier =
            modifier
                // Dismiss when tapping inside the transparent halo margin outside the menu bounds.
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
                    // Follow the menu's outer corners so all groups read as one floating surface.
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
 * Unclipped popup properties for halo menus. [HaloMarginPositionProvider] keeps the menu itself on
 * screen; enabling window clipping would shift the menu off its anchor just to fit the halo margin.
 */
private val HaloMenuProperties =
    PopupProperties(
        focusable = true,
        dismissOnBackPress = true,
        dismissOnClickOutside = true,
        clippingEnabled = false,
        usePlatformDefaultWidth = false,
    )
