/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.sync

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.Reserve
import com.bobbyesp.metadator.feature.lyrics.components.TabularNumbers
import com.bobbyesp.metadator.feature.lyrics.components.TimePlaceholder
import com.bobbyesp.metadator.feature.lyrics.components.formatCentiseconds
import com.bobbyesp.metadator.lyrics.api.LyricLineEntry

@Composable
internal fun LineSyncStage(
    lines: List<LyricLineEntry>,
    activeLineIndex: Int,
    onSelectLine: (Int) -> Unit,
    onSeekTo: (Long) -> Unit,
    onNudge: (lineIndex: Int, deltaMs: Long) -> Unit,
    blurSource: BlurSource?,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val shapeSet = GroupShapes.listItemShapeSet()

    LaunchedEffect(activeLineIndex, lines.size) {
        if (activeLineIndex in lines.indices) {
            listState.animateScrollToItem((activeLineIndex - 1).coerceAtLeast(0))
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier =
                Modifier.fillMaxSize()
                    .then(if (blurSource != null) Modifier.blurSource(blurSource) else Modifier),
            contentPadding =
                PaddingValues(
                    start = Spacing.screen,
                    end = Spacing.screen,
                    top = Spacing.small,
                    bottom = bottomPadding,
                ),
            verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
        ) {
            itemsIndexed(
                items = lines,
                key = { _, line -> ItemKey.of("sync-line", line.id.toString()) },
                contentType = { _, _ -> "sync-line" },
            ) { index, line ->
                val active = index == activeLineIndex
                Surface(
                    onClick = {
                        onSelectLine(index)
                        line.startMs?.let(onSeekTo)
                    },
                    shape = shapeSet.of(index, lines.size).shape,
                    color =
                        if (active) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                    border =
                        if (active) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                        else null,
                    modifier = Modifier.fillMaxWidth().animateItem(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(Spacing.medium),
                        verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color =
                                    if (active) MaterialTheme.colorScheme.primary
                                    else if (line.isTimed)
                                        MaterialTheme.colorScheme.secondaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                val timeStyle =
                                    MaterialTheme.typography.labelMedium.merge(TabularNumbers)
                                Box(
                                    contentAlignment = Alignment.CenterStart,
                                    modifier =
                                        Modifier.padding(
                                            horizontal = Spacing.small,
                                            vertical = 4.dp,
                                        ),
                                ) {
                                    Reserve(RangeReserve, timeStyle)
                                    Text(
                                        buildString {
                                            append(
                                                line.startMs?.let(::formatCentiseconds)
                                                    ?: TimePlaceholder
                                            )
                                            line.endMs?.let {
                                                append(" → ")
                                                append(formatCentiseconds(it))
                                            }
                                        },
                                        style = timeStyle,
                                        maxLines = 1,
                                        color =
                                            if (active) MaterialTheme.colorScheme.onPrimary
                                            else if (line.isTimed)
                                                MaterialTheme.colorScheme.onSecondaryContainer
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Text(
                                line.text.ifBlank {
                                    stringResource(R.string.instrumental_break_label)
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color =
                                    if (active) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (active) {
                            NudgeRow(
                                enabled = line.isTimed,
                                onNudge = { delta -> onNudge(index, delta) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Nudges the active time. The row is always laid out and only disabled while there is no time, so
 * it never pops in and shifts the content below it.
 */
@Composable
internal fun NudgeRow(enabled: Boolean, onNudge: (Long) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
    ) {
        NudgeSteps.forEach { delta ->
            TextButton(onClick = { onNudge(delta) }, enabled = enabled) {
                Text(
                    stringResource(R.string.ms_signed, delta),
                    style = MaterialTheme.typography.labelMedium.merge(TabularNumbers),
                )
            }
        }
    }
}

private val NudgeSteps = listOf(-100L, -50L, 50L, 100L)

private const val RangeReserve = "00:00.00 → 00:00.00"
