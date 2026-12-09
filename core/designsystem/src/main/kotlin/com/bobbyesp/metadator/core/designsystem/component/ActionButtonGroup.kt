/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.component

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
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

/**
 * One of the things an [ActionButtonGroup] does.
 *
 * @param labeled whether it shows its label where there is room for it; one that does not is only
 *   ever its icon, and [label] is then what a screen reader says
 */
@Immutable
class GroupAction(
    val label: String,
    val icon: ImageVector,
    val labeled: Boolean = true,
    val onClick: () -> Unit,
)

/**
 * What to do with everything a screen shows, as Material's expressive button group: one row of tall
 * buttons that fills the width, where the one being pressed grows and squeezes its neighbors.
 *
 * The [primary] action is filled and always keeps its label. The [secondary] ones are tonal, and
 * fall back to their icon where the row is too narrow for every label: a label cut short says less
 * than an icon. Whether they fit is measured, not guessed from the width: it depends on the
 * language, the font size and how many buttons are icons. The labeled buttons share the row as
 * their labels do, so a longer label never gets cut while a shorter one has room to spare. For the
 * header of a collection; a screen whose actions float over a list uses [FloatingActionToolbar].
 *
 * @param prominent whether the [primary] action is filled. Not where the screen's own main action
 *   is somewhere else, and this group is only the first thing to do with one part of it (the
 *   editor's cover, on a screen that saves from its toolbar).
 */
@Composable
fun ActionButtonGroup(
    primary: GroupAction,
    secondary: List<GroupAction>,
    modifier: Modifier = Modifier,
    prominent: Boolean = true,
) {
    val actions = listOf(primary) + secondary
    val widths = rememberNaturalWidths(actions)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val spacing = ButtonGroupDefaults.HorizontalArrangement.spacing * (actions.size - 1)
        val roomForLabels = widths.sum() + spacing <= maxWidth
        ButtonGroup(
            // Never shown at the widths the labels are dropped for, but the group asks for one.
            overflowIndicator = { menuState ->
                ButtonGroupDefaults.OverflowIndicator(menuState = menuState)
            },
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
            shapes = shapes,
            modifier = modifier.heightIn(min = Height),
            contentPadding = padding,
            interactionSource = interactions,
        ) {
            content()
        }
    }
}

/** Square where the labeled buttons are round: told apart by shape, as an expressive group is. */
@Composable
private fun IconAction(
    action: GroupAction,
    interactions: MutableInteractionSource,
    modifier: Modifier = Modifier,
) {
    FilledTonalIconButton(
        onClick = action.onClick,
        shapes =
            IconButtonDefaults.shapes(
                shape = IconButtonDefaults.mediumSquareShape,
                pressedShape = IconButtonDefaults.mediumPressedShape,
            ),
        modifier = modifier.size(IconButtonDefaults.mediumContainerSize()),
        interactionSource = interactions,
    ) {
        Icon(
            action.icon,
            contentDescription = action.label,
            modifier = Modifier.size(IconButtonDefaults.mediumIconSize),
        )
    }
}

@Composable
private fun MenuAction(action: GroupAction, menuState: ButtonGroupMenuState) {
    DropdownMenuItem(
        text = { Text(action.label) },
        leadingIcon = { Icon(action.icon, contentDescription = null) },
        onClick = {
            menuState.dismiss()
            action.onClick()
        },
    )
}

/** Material's medium button: tall enough to be the first thing on the screen under its title. */
private val Height = ButtonDefaults.MediumContainerHeight

/**
 * How wide each action is with nothing cut: with its label where it may show one, otherwise as its
 * icon. Text is measured once per label and font, not per frame.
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
                // A pixel of slack, so rounding never cuts the last letter.
                chrome + with(density) { (text.size.width + 1).toDp() }
            }
        }
        NaturalWidths(labeled)
    }
}
