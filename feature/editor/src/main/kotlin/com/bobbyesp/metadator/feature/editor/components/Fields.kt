/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ListItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.bobbyesp.metadator.core.designsystem.component.input.TonalTextField
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.RevertFieldButton
import com.bobbyesp.metadator.core.ui.component.changedState

/**
 * Paired number-and-total input row (for example, track or disc "3 of 12"). [first] and [last]
 * control rounded corners within the surrounding grouped field list.
 */
@Composable
fun PositionField(
    label: String,
    number: String,
    total: String,
    onChange: (number: String, total: String) -> Unit,
    changed: Boolean,
    onRevert: () -> Unit,
    modifier: Modifier = Modifier,
    first: Boolean = true,
    last: Boolean = true,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        verticalAlignment = Alignment.Top,
    ) {
        PositionCell(
            value = number,
            onValueChange = { onChange(it, total) },
            label = label,
            changed = changed,
            shape = GroupShapes.cellShape(first, last, end = false),
            modifier = Modifier.weight(1f),
        )
        PositionCell(
            value = total,
            onValueChange = { onChange(number, it) },
            label = stringResource(CoreUiR.string.field_of),
            changed = changed,
            shape = GroupShapes.cellShape(first, last, start = false),
            modifier = Modifier.weight(1f),
            trailingIcon =
                if (changed) {
                    { RevertFieldButton(label, onRevert) }
                } else null,
        )
    }
}

@Composable
private fun PositionCell(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    changed: Boolean,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    TonalTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = modifier.changedState(changed),
        emphasized = changed,
        keyboardOptions =
            KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
        trailingIcon = trailingIcon,
        shape = GroupShapes.focusedShape(shape, focused),
        interactionSource = interactions,
    )
}
