/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MaterialTheme.shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

object Spacing {
    val extraSmall = 4.dp
    val small = 8.dp
    val medium = 12.dp
    val large = 16.dp
    val extraLarge = 24.dp
    val huge = 32.dp

    /** The horizontal margin of a screen's content. */
    val screen = 16.dp

    /**
     * Space left at the bottom of a list so its last items can scroll clear of whatever floats over
     * it, such as the toolbar or the mini player.
     */
    val floatingClearance = 112.dp

    /** The maximum width of forms and settings on wide windows, to keep them readable. */
    val contentMaxWidth = 720.dp
}

/**
 * Shapes for items in a group, following Material's grouped lists: the group's outer corners are
 * rounded, and the corners where items meet are tight.
 */
object GroupShapes {
    private val top: RoundedCornerShape
        @Composable
        @ReadOnlyComposable
        get() =
            RoundedCornerShape(
                topStart = shapes.largeIncreased.topStart,
                topEnd = shapes.largeIncreased.topEnd,
                bottomStart = shapes.extraSmall.bottomStart,
                bottomEnd = shapes.extraSmall.bottomEnd,
            )

    private val middle: RoundedCornerShape
        @Composable @ReadOnlyComposable get() = RoundedCornerShape(shapes.extraSmall.topStart)

    private val bottom: RoundedCornerShape
        @Composable
        @ReadOnlyComposable
        get() =
            RoundedCornerShape(
                topStart = shapes.extraSmall.topStart,
                topEnd = shapes.extraSmall.topEnd,
                bottomStart = shapes.largeIncreased.bottomStart,
                bottomEnd = shapes.largeIncreased.bottomEnd,
            )

    private val single: RoundedCornerShape
        @Composable @ReadOnlyComposable get() = RoundedCornerShape(shapes.largeIncreased.topStart)

    /** The shape of the item at [index] out of [count] items in a vertical group. */
    @Composable
    @ReadOnlyComposable
    fun itemShape(index: Int, count: Int): RoundedCornerShape =
        when {
            count == 1 -> single
            index == 0 -> top
            index == count - 1 -> bottom
            else -> middle
        }

    /**
     * Like [itemShape], for a group laid out in rows and columns: each corner is rounded where it
     * is an outer corner of the group, and tight where it meets another cell.
     *
     * @param first whether the cell is in the group's first row.
     * @param last whether the cell is in the group's last row.
     * @param start whether the cell is the first in its row.
     * @param end whether the cell is the last in its row.
     */
    @Composable
    @ReadOnlyComposable
    fun cellShape(
        first: Boolean = false,
        last: Boolean = false,
        start: Boolean = true,
        end: Boolean = true,
    ): RoundedCornerShape {
        val outer = shapes.largeIncreased.topStart
        val inner = shapes.extraSmall.topStart
        fun corner(isOuter: Boolean): CornerSize = if (isOuter) outer else inner
        return RoundedCornerShape(
            topStart = corner(first && start),
            topEnd = corner(first && end),
            bottomEnd = corner(last && end),
            bottomStart = corner(last && start),
        )
    }

    /**
     * [shape] while unfocused, animating to fully rounded corners while [focused], so the item
     * being edited stands out from its group, as Material's selected list items do. For group items
     * that are not list items and so cannot use [listItemShapes], such as text fields.
     *
     * The caller recomposes on each frame of the animation, which only lasts while focus changes.
     */
    @Composable
    fun focusedShape(shape: RoundedCornerShape, focused: Boolean): RoundedCornerShape {
        val fraction by
            animateFloatAsState(
                targetValue = if (focused) 1f else 0f,
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "GroupFocus",
            )
        if (fraction == 0f) return shape
        val round = shapes.largeIncreased
        return RoundedCornerShape(
            topStart = LerpCornerSize(shape.topStart, round.topStart, fraction),
            topEnd = LerpCornerSize(shape.topEnd, round.topEnd, fraction),
            bottomEnd = LerpCornerSize(shape.bottomEnd, round.bottomEnd, fraction),
            bottomStart = LerpCornerSize(shape.bottomStart, round.bottomStart, fraction),
        )
    }

    /**
     * [itemShape] combined with the list item's own shapes for its pressed, selected and focused
     * states.
     */
    @Composable
    fun listItemShapes(index: Int, count: Int): ListItemShapes =
        ListItemDefaults.shapes(shape = itemShape(index, count))

    /**
     * [listItemShapes] for each of the four places an item can have, made once for a whole list: a
     * long list's rows then share them rather than each making its own as it scrolls in.
     */
    @Composable
    fun listItemShapeSet(): ListItemShapeSet =
        ListItemShapeSet(
            single = ListItemDefaults.shapes(shape = single),
            top = ListItemDefaults.shapes(shape = top),
            middle = ListItemDefaults.shapes(shape = middle),
            bottom = ListItemDefaults.shapes(shape = bottom),
        )
}

/** The shapes of [GroupShapes.listItemShapeSet], picked by an item's place in its group. */
@Immutable
class ListItemShapeSet
internal constructor(
    private val single: ListItemShapes,
    private val top: ListItemShapes,
    private val middle: ListItemShapes,
    private val bottom: ListItemShapes,
) {
    /** The shapes of the item at [index] out of [count]. */
    fun of(index: Int, count: Int): ListItemShapes =
        when {
            count == 1 -> single
            index == 0 -> top
            index == count - 1 -> bottom
            else -> middle
        }
}

/**
 * A corner [fraction] of the way from [from] to [to], resolved against the shape's real size, so
 * corners given as a percentage interpolate correctly too.
 *
 * A data class, so equal fractions give equal shapes: once the animation settles, recomposing the
 * caller (on every keystroke in a text field, say) does not hand it a "new" shape each time.
 */
private data class LerpCornerSize(
    private val from: CornerSize,
    private val to: CornerSize,
    private val fraction: Float,
) : CornerSize {
    override fun toPx(shapeSize: Size, density: Density): Float {
        val start = from.toPx(shapeSize, density)
        val end = to.toPx(shapeSize, density)
        // The spring overshoots, and a corner cannot be less than square.
        return (start + (end - start) * fraction).coerceAtLeast(0f)
    }
}
