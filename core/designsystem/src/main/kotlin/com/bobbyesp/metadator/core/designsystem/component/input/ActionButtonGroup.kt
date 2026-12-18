/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.component.input

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ButtonGroupMenuState
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.MetadatorTooltip
import com.bobbyesp.metadator.core.designsystem.component.surface.FloatingActionToolbar
import com.bobbyesp.metadator.core.designsystem.component.surface.MenuAction

/**
 * Action displayed inside an [ActionButtonGroup].
 *
 * @param labeled Whether to show the text label when space permits. When `false`, the action always
 *   renders as an icon button and [label] is used for accessibility.
 */
@Immutable
class GroupAction(
    val label: String,
    val icon: ImageVector,
    val labeled: Boolean = true,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/**
 * Full-width Material Expressive button group for header actions, where pressing a button expands
 * it and squeezes its neighbors.
 *
 * [primary] is filled (when [prominent] is `true`) and always shows its label. [secondary] actions
 * are tonal and collapse to icon buttons when the row is too narrow for every label to fit cleanly.
 * Fit is measured from actual text widths rather than guessed from screen width because it depends
 * on locale, font scale, and icon-only items. Labeled buttons share row width proportionally to
 * their measured widths so long labels are not truncated while shorter ones have spare space.
 * Screens with actions floating over a list should use [FloatingActionToolbar] instead.
 *
 * @param prominent Whether [primary] uses a filled style. Set to `false` when the screen's main
 *   action lives elsewhere (for example, saving from a toolbar while this group acts only on cover
 *   art).
 */
@Composable
fun ActionButtonGroup(
    primary: GroupAction,
    secondary: List<GroupAction>,
    modifier: Modifier = Modifier,
    prominent: Boolean = true,
) {
    val actions = remember(primary, secondary) { listOf(primary) + secondary }
    val widths = rememberNaturalWidths(actions)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val spacing = ButtonGroupDefaults.HorizontalArrangement.spacing * (actions.size - 1)
        val roomForLabels = widths.sum() + spacing <= maxWidth
        val iconWidth = IconButtonDefaults.mediumContainerSize().width
        val fixedCount =
            actions.indices.count { index ->
                index != 0 && !(actions[index].labeled && roomForLabels)
            }
        val fixedWidth = iconWidth * fixedCount + spacing
        // Material 3's ButtonGroupMeasurePolicy subtracts non-weighted children and spacing from
        // maxWidth without clamping to >= 0, which crashes during narrow lookahead passes.
        if (maxWidth > fixedWidth + MinWeightedButtonWidth) {
            ButtonGroup(
                overflowIndicator = {},
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                actions.forEachIndexed { index, action ->
                    val isPrimary = index == 0
                    val showLabel = isPrimary || (action.labeled && roomForLabels)
                    customItem(
                        buttonGroupContent = {
                            val interactions = remember { MutableInteractionSource() }
                            if (showLabel) {
                                LabeledAction(
                                    action = action,
                                    filled = isPrimary && prominent,
                                    interactions = interactions,
                                    modifier =
                                        Modifier.weight(widths.labeled[index].value)
                                            .animateWidth(interactions),
                                )
                            } else {
                                IconAction(
                                    action = action,
                                    interactions = interactions,
                                    modifier = Modifier.animateWidth(interactions),
                                )
                            }
                        },
                        menuContent = { menuState -> MenuAction(action, menuState) },
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = ButtonGroupDefaults.HorizontalArrangement,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                actions.forEachIndexed { index, action ->
                    val isPrimary = index == 0
                    val interactions = remember { MutableInteractionSource() }
                    if (isPrimary) {
                        LabeledAction(
                            action = action,
                            filled = prominent,
                            interactions = interactions,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        IconAction(action = action, interactions = interactions)
                    }
                }
            }
        }
    }
}

@Composable
private fun LabeledAction(
    action: GroupAction,
    filled: Boolean,
    interactions: MutableInteractionSource,
    modifier: Modifier = Modifier,
) {
    val shapes = ButtonDefaults.shapesFor(Height)
    val padding = ButtonDefaults.contentPaddingFor(Height, hasStartIcon = true)
    val content: @Composable () -> Unit = {
        Icon(
            action.icon,
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.iconSizeFor(Height)),
        )
        Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(Height)))
        Text(
            action.label,
            style = ButtonDefaults.textStyleFor(Height),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (filled) {
        Button(
            onClick = action.onClick,
            enabled = action.enabled,
            shapes = shapes,
            modifier = modifier.heightIn(min = Height),
            contentPadding = padding,
            interactionSource = interactions,
        ) {
            content()
        }
    } else {
        FilledTonalButton(
            onClick = action.onClick,
            enabled = action.enabled,
            shapes = shapes,
            modifier = modifier.heightIn(min = Height),
            contentPadding = padding,
            interactionSource = interactions,
        ) {
            content()
        }
    }
}

// Square icon buttons contrast with rounded labeled buttons per Material Expressive button groups.
@Composable
private fun IconAction(
    action: GroupAction,
    interactions: MutableInteractionSource,
    modifier: Modifier = Modifier,
) {
    MetadatorTooltip(label = action.label, modifier = modifier) {
        FilledTonalIconButton(
            onClick = action.onClick,
            enabled = action.enabled,
            shapes =
                IconButtonDefaults.shapes(
                    shape = IconButtonDefaults.mediumSquareShape,
                    pressedShape = IconButtonDefaults.mediumPressedShape,
                ),
            modifier = Modifier.size(IconButtonDefaults.mediumContainerSize()),
            interactionSource = interactions,
        ) {
            Icon(
                action.icon,
                contentDescription = action.label,
                modifier = Modifier.size(IconButtonDefaults.mediumIconSize),
            )
        }
    }
}

@Composable
private fun MenuAction(action: GroupAction, menuState: ButtonGroupMenuState) {
    DropdownMenuItem(
        text = { Text(action.label) },
        enabled = action.enabled,
        leadingIcon = { Icon(action.icon, contentDescription = null) },
        onClick = {
            menuState.dismiss()
            action.onClick()
        },
    )
}

// Medium button height gives header actions prominence directly beneath the screen title.
private val Height = ButtonDefaults.MediumContainerHeight

// Minimum remaining width reserved for weighted buttons before falling back to a plain Row.
private val MinWeightedButtonWidth = 48.dp

/**
 * Uncropped widths for each action (with label when eligible, otherwise icon width), measured once
 * per label and font configuration rather than every frame.
 */
@Immutable
private class NaturalWidths(val labeled: List<Dp>) {
    fun sum(): Dp = labeled.fold(0.dp) { total, width -> total + width }
}

@Composable
private fun rememberNaturalWidths(actions: List<GroupAction>): NaturalWidths {
    val measurer = rememberTextMeasurer()
    val style = ButtonDefaults.textStyleFor(Height)
    val density = LocalDensity.current
    val padding = ButtonDefaults.contentPaddingFor(Height, hasStartIcon = true)
    val iconButton = IconButtonDefaults.mediumContainerSize().width
    val labels = actions.map { it.label }
    val shown = actions.mapIndexed { index, action -> index == 0 || action.labeled }
    return remember(labels, shown, style, density, padding, iconButton) {
        val chrome =
            padding.calculateLeftPadding(LayoutDirection.Ltr) +
                padding.calculateRightPadding(LayoutDirection.Ltr) +
                ButtonDefaults.iconSizeFor(Height) +
                ButtonDefaults.iconSpacingFor(Height)
        val labeled = labels.mapIndexed { index, label ->
            if (!shown[index]) {
                iconButton
            } else {
                val text = measurer.measure(label, style, maxLines = 1, softWrap = false)
                // Add 1 px of slack so rounding never truncates the final glyph.
                chrome + with(density) { (text.size.width + 1).toDp() }
            }
        }
        NaturalWidths(labeled)
    }
}
