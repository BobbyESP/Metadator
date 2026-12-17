/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.component.input

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.bobbyesp.metadator.core.designsystem.theme.Spacing

/**
 * Material Expressive filter chip for narrowing a list or toggling a small set of options. Morphs
 * shape on press and selection and triggers segment-tick haptics.
 *
 * Replaces [icon] with a check mark when selected so state does not rely on color alone.
 */
@Composable
fun ToggleChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val haptics = LocalHapticFeedback.current
    val leading = if (selected) Icons.Rounded.Check else icon
    FilterChip(
        selected = selected,
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            onClick()
        },
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        shapes = FilterChipDefaults.shapes(),
        modifier = modifier,
        leadingIcon =
            leading?.let {
                {
                    Icon(
                        imageVector = it,
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize),
                    )
                }
            },
    )
}

/**
 * Assist chip for triggering an action without a selected state so it is never mistaken for an
 * active filter. Morphs shape on press like [ToggleChip].
 *
 * @param opensMenu Adds a trailing dropdown arrow indicating that tapping opens a menu.
 */
@Composable
fun ActionChip(
    onClick: () -> Unit,
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    opensMenu: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    AssistChip(
        onClick = onClick,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = modifier,
        shape = rememberChipShape(interactionSource),
        interactionSource = interactionSource,
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(AssistChipDefaults.IconSize),
            )
        },
        trailingIcon =
            if (opensMenu) {
                {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = null,
                        modifier = Modifier.size(AssistChipDefaults.IconSize),
                    )
                }
            } else null,
    )
}

/**
 * Non-interactive tonal pill displaying a category or fact alongside an icon, styled without
 * outlines or interactive states.
 */
@Composable
fun LabelChip(label: String, icon: ImageVector, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier =
                Modifier.heightIn(min = AssistChipDefaults.Height)
                    .padding(start = Spacing.small, end = Spacing.medium),
            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(AssistChipDefaults.IconSize),
            )
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The Material Expressive chip shape for a chip that has no `shapes` parameter, such as an assist
 * chip or a custom [Surface] chip. It morphs between the shapes of [FilterChipDefaults.shapes] as
 * [interactionSource] is pressed or [selected] changes, on the theme's fast spatial motion. The
 * morph is read while drawing, so it does not recompose the chip on every frame.
 */
@Composable
fun rememberChipShape(interactionSource: InteractionSource, selected: Boolean = false): Shape {
    val shapes = FilterChipDefaults.shapes()
    val rest = shapes.shape as? CornerBasedShape
    val chosen = shapes.selectedShape as? CornerBasedShape
    val pressedShape = shapes.pressedShape as? CornerBasedShape
    if (rest == null || chosen == null || pressedShape == null) {
        return if (selected) shapes.selectedShape else shapes.shape
    }
    val spec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val pressed by interactionSource.collectIsPressedAsState()
    val pressFraction = animateFloatAsState(if (pressed) 1f else 0f, spec, label = "ChipPress")
    val selectFraction = animateFloatAsState(if (selected) 1f else 0f, spec, label = "ChipSelect")
    return remember(rest, chosen, pressedShape) {
        ChipMorphShape(rest, chosen, pressedShape, selectFraction, pressFraction)
    }
}

@Stable
private class ChipMorphShape(
    private val rest: CornerBasedShape,
    private val selected: CornerBasedShape,
    private val pressed: CornerBasedShape,
    private val selectFraction: State<Float>,
    private val pressFraction: State<Float>,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val select = selectFraction.value
        val press = pressFraction.value
        val limit = size.minDimension / 2f
        fun corner(of: CornerBasedShape.() -> CornerSize): Float {
            val resting =
                mix(rest.of().toPx(size, density), selected.of().toPx(size, density), select)
            return mix(resting, pressed.of().toPx(size, density), press).coerceIn(0f, limit)
        }
        return RoundedCornerShape(
                topStart = corner { topStart },
                topEnd = corner { topEnd },
                bottomEnd = corner { bottomEnd },
                bottomStart = corner { bottomStart },
            )
            .createOutline(size, layoutDirection, density)
    }

    private fun mix(from: Float, to: Float, fraction: Float) = from + (to - from) * fraction
}
