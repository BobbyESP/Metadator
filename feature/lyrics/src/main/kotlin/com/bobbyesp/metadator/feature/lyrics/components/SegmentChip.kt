/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.input.rememberChipShape
import com.bobbyesp.metadator.core.designsystem.theme.Spacing

/** Uses tabular figures so a running or newly set time never changes the width of its text. */
internal val TabularNumbers = TextStyle(fontFeatureSettings = "tnum")

internal const val TimePlaceholder = "--:--.--"

/** The widest time a chip shows, used to reserve its width before any time is set. */
internal const val TimeReserve = "00:00.00"

/**
 * A word or syllable with its start time. Its size depends only on its text, because invisible
 * copies of the bold word and of the widest time hold the space. Stamping a time or selecting the
 * chip therefore never reflows the row it sits in. Its shape morphs like the app's other chips.
 */
@Composable
internal fun SegmentChip(
    text: String,
    startMs: Long?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    playing: Boolean = false,
    hasEnd: Boolean = false,
) {
    val timed = startMs != null
    val interactionSource = remember { MutableInteractionSource() }
    val endDotColor =
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
    Surface(
        onClick = onClick,
        selected = selected,
        shape = rememberChipShape(interactionSource, selected),
        interactionSource = interactionSource,
        color =
            when {
                selected -> MaterialTheme.colorScheme.primaryContainer
                playing -> MaterialTheme.colorScheme.tertiaryContainer
                timed -> MaterialTheme.colorScheme.secondaryContainer
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            },
        border =
            when {
                selected -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                playing -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.tertiary)
                else -> null
            },
        modifier = modifier,
    ) {
        Box(
            modifier =
                Modifier.drawBehind {
                    if (hasEnd) {
                        val radius = 2.5.dp.toPx()
                        val inset = 7.dp.toPx()
                        drawCircle(
                            color = endDotColor,
                            radius = radius,
                            center = Offset(size.width - inset, inset),
                        )
                    }
                }
        ) {
            Column(
                modifier = Modifier.padding(horizontal = Spacing.medium, vertical = Spacing.small),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val wordStyle = MaterialTheme.typography.titleMedium
                Box(contentAlignment = Alignment.Center) {
                    Reserve(text, wordStyle.copy(fontWeight = FontWeight.Bold))
                    Text(
                        text,
                        style = wordStyle,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
                val timeStyle = MaterialTheme.typography.labelSmall.merge(TabularNumbers)
                Box(contentAlignment = Alignment.Center) {
                    Reserve(TimeReserve, timeStyle)
                    Text(
                        startMs?.let(::formatCentiseconds) ?: TimePlaceholder,
                        style = timeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
internal fun Reserve(text: String, style: TextStyle) {
    Text(
        text,
        style = style,
        maxLines = 1,
        modifier = Modifier.alpha(0f).clearAndSetSemantics {},
    )
}
