/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.component.input

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize

/** Single option in a [ConnectedChoices] group. */
@Immutable class Choice<T>(val value: T, val label: String, val icon: ImageVector)

/**
 * Material connected button group for a small set of mutually exclusive options, replacing a tab
 * row or short radio list. The selected button rounds out and reveals its icon while neighbors keep
 * tight inner corners.
 *
 * @param fill When `true`, options share the available width equally; otherwise each sizes to its
 *   label for horizontal scrolling.
 */
@Composable
fun <T> ConnectedChoices(
    choices: List<Choice<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
) {
    val spatial = MaterialTheme.motionScheme.fastSpatialSpec<IntSize>()
    Row(
        modifier = modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        choices.forEachIndexed { index, choice ->
            val checked = choice.value == selected
            ToggleButton(
                checked = checked,
                onCheckedChange = { if (it) onSelect(choice.value) },
                modifier =
                    (if (fill) Modifier.weight(1f) else Modifier).semantics {
                        role = Role.RadioButton
                    },
                shapes = connectedShapes(index, choices.lastIndex),
            ) {
                AnimatedVisibility(
                    visible = checked,
                    enter = expandHorizontally(spatial) + fadeIn(),
                    exit = shrinkHorizontally(spatial) + fadeOut(),
                ) {
                    Row {
                        Icon(
                            choice.icon,
                            contentDescription = null,
                            modifier = Modifier.size(ToggleButtonDefaults.IconSize),
                        )
                        Spacer(Modifier.width(ToggleButtonDefaults.IconSpacing))
                    }
                }
                Text(choice.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * [ConnectedChoices] for a header row with little room. The selected option shows its icon and
 * label and the others only their icon, labelled for TalkBack, so the selected one widens with the
 * theme's spatial motion as the choice changes.
 */
@Composable
fun <T> ConnectedIconChoices(
    choices: List<Choice<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    labelOverflow: TextOverflow = TextOverflow.Ellipsis,
) {
    val motion = MaterialTheme.motionScheme
    val spatial = motion.defaultSpatialSpec<IntSize>()
    Row(
        modifier = modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        choices.forEachIndexed { index, choice ->
            val checked = choice.value == selected
            ToggleButton(
                checked = checked,
                onCheckedChange = { if (it) onSelect(choice.value) },
                modifier =
                    (if (checked) Modifier.weight(1f, fill = false) else Modifier).semantics {
                        role = Role.RadioButton
                        contentDescription = choice.label
                    },
                shapes = connectedShapes(index, choices.lastIndex),
            ) {
                Icon(
                    choice.icon,
                    contentDescription = null,
                    modifier = Modifier.size(ToggleButtonDefaults.IconSize),
                )
                AnimatedVisibility(
                    visible = checked,
                    enter = expandHorizontally(spatial) + fadeIn(motion.defaultEffectsSpec()),
                    exit = shrinkHorizontally(spatial) + fadeOut(motion.fastEffectsSpec()),
                ) {
                    Row(Modifier.clearAndSetSemantics {}) {
                        Spacer(Modifier.width(ToggleButtonDefaults.IconSpacing))
                        Text(choice.label, maxLines = 1, overflow = labelOverflow)
                    }
                }
            }
        }
    }
}

@Composable
private fun connectedShapes(index: Int, lastIndex: Int) =
    when (index) {
        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
        lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
    }
