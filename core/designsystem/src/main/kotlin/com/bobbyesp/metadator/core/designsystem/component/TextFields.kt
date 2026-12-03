/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.component

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight

/**
 * Container colors for a tonal text field. Where other fields use an outline to show their state
 * (focused, worth attention, or in error), a tonal field changes the tone of its container.
 */
@Immutable
class TonalFieldColors(
    val container: Color,
    val focusedContainer: Color,
    val emphasis: Color,
    val error: Color,
) {
    /**
     * The container color for a field in the given state. An error takes precedence over emphasis.
     */
    fun container(focused: Boolean, emphasized: Boolean = false, isError: Boolean = false): Color {
        val base = if (focused) focusedContainer else container
        return when {
            isError -> lerp(base, error, TonalFieldDefaults.ERROR_TINT)
            emphasized -> lerp(base, emphasis, TonalFieldDefaults.EMPHASIS_TINT)
            else -> base
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TonalFieldColors) return false
        return container == other.container &&
            focusedContainer == other.focusedContainer &&
            emphasis == other.emphasis &&
            error == other.error
    }

    override fun hashCode(): Int {
        var result = container.hashCode()
        result = 31 * result + focusedContainer.hashCode()
        result = 31 * result + emphasis.hashCode()
        result = 31 * result + error.hashCode()
        return result
    }
}

object TonalFieldDefaults {
    /**
     * How strongly an emphasized field is tinted toward the emphasis color. The tint is partial
     * because after a lookup every field of a song may be emphasized at once, and a screen of fully
     * tinted containers would be overwhelming.
     */
    internal const val EMPHASIS_TINT = 0.55f

    /** How strongly a field in error is tinted toward the error color. */
    internal const val ERROR_TINT = 0.5f

    val shape: Shape
        @Composable @ReadOnlyComposable get() = MaterialTheme.shapes.large

    /**
     * Colors for a field placed on the screen's own surface. For a field on a raised surface, pass
     * two tones that contrast with that surface instead; see [dialogColors] and [sheetColors].
     */
    @Composable
    @ReadOnlyComposable
    fun colors(
        container: Color = MaterialTheme.colorScheme.surfaceContainer,
        focusedContainer: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ): TonalFieldColors =
        TonalFieldColors(
            container = container,
            focusedContainer = focusedContainer,
            emphasis = MaterialTheme.colorScheme.primaryContainer,
            error = MaterialTheme.colorScheme.errorContainer,
        )

    /**
     * [colors] for a field in a dialog. A dialog's container is high in tone, so the field uses
     * lower tones and reads as a well sunk into the dialog.
     */
    @Composable
    @ReadOnlyComposable
    fun dialogColors(): TonalFieldColors =
        colors(
            container = MaterialTheme.colorScheme.surfaceContainerLow,
            focusedContainer = MaterialTheme.colorScheme.surfaceContainerLowest,
        )

    /**
     * [colors] for a field in a bottom sheet. A sheet's container is low in tone, so the field uses
     * higher tones to stand out from it.
     */
    @Composable
    @ReadOnlyComposable
    fun sheetColors(): TonalFieldColors =
        colors(
            container = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedContainer = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
}

/**
 * The app's text field: a rounded block of tone with the label inside it, without the outline or
 * the bottom indicator line of Material's filled field. When many fields are stacked, as in the
 * editor, outlines turn the screen into a grid of boxes; tone keeps the fields apart more quietly.
 *
 * A focused field is one tone higher, and its label takes the primary color.
 *
 * @param emphasized tints the field with the primary color to set it apart from its neighbors. In
 *   the editor, for example, it marks the values that will be written on save.
 * @param colors the container colors. See [TonalFieldDefaults] for variants on dialogs and sheets.
 * @param shape the field's shape. Pass a different one when the field is part of a group (see
 *   `GroupShapes`).
 */
@Composable
fun TonalTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
    isError: Boolean = false,
    emphasized: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    trailingIcon: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    colors: TonalFieldColors = TonalFieldDefaults.colors(),
    shape: Shape = TonalFieldDefaults.shape,
    interactionSource: MutableInteractionSource? = null,
) {
    // Material gives a field in error a single container color, focused or not. Tracking focus here
    // keeps the one-tone-higher focus cue on fields in error too, since they have no indicator
    // line.
    val interactions = interactionSource ?: remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()

    // Built only when its inputs change, not on every keystroke.
    val primary = MaterialTheme.colorScheme.primary
    val defaults = TextFieldDefaults.colors()
    val fieldColors =
        remember(defaults, colors, emphasized, focused, primary) {
            defaults.copy(
                focusedContainerColor = colors.container(focused = true, emphasized),
                unfocusedContainerColor = colors.container(focused = false, emphasized),
                disabledContainerColor = colors.container(focused = false),
                errorContainerColor = colors.container(focused, isError = true),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                errorIndicatorColor = Color.Transparent,
                unfocusedLabelColor = if (emphasized) primary else defaults.unfocusedLabelColor,
            )
        }

    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        interactionSource = interactions,
        label = { Text(label, fontWeight = FontWeight.SemiBold) },
        placeholder = placeholder?.let { { Text(it) } },
        supportingText = supportingText?.let { { Text(it) } },
        trailingIcon = trailingIcon,
        isError = isError,
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        shape = shape,
        colors = fieldColors,
    )
}
