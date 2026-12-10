/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.common.formatDuration
import com.bobbyesp.metadator.core.common.formatFileSize
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.editor.LoadedTrack
import com.bobbyesp.metadator.feature.editor.R
import java.util.Locale

private class FileStat(val icon: ImageVector, val label: String, val value: String)

/**
 * Read-only summary card showing the file format badge, selectable filename, two-column audio
 * properties grid, and selectable folder location.
 */
@Composable
fun FileInfoCard(loaded: LoadedTrack, modifier: Modifier = Modifier) {
    val name = loaded.track?.displayName ?: loaded.file?.displayName.orEmpty()
    val stats = fileStats(loaded)
    val location = loaded.track?.folder ?: loaded.file?.location
    // Odd trailing stat tiles span the full row width.
    val statRows = stats.chunked(StatsPerRow)
    val pieces = 1 + statRows.size + if (location != null) 1 else 0

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        FilePiece(shape = GroupShapes.cellShape(first = true, last = pieces == 1)) {
            Row(
                modifier = Modifier.padding(Spacing.large),
                horizontalArrangement = Arrangement.spacedBy(Spacing.large),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FormatBadge(loaded.fileExtension)
                SelectionContainer(Modifier.weight(1f)) {
                    Text(
                        name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        statRows.forEachIndexed { rowIndex, row ->
            val last = rowIndex + 1 == pieces - 1
            Row(
                // Match heights across tiles in the same row when a long label wraps.
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                row.forEachIndexed { index, stat ->
                    StatTile(
                        stat = stat,
                        shape =
                            GroupShapes.cellShape(
                                last = last,
                                start = index == 0,
                                end = index == row.lastIndex,
                            ),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }

        if (location != null) {
            FilePiece(shape = GroupShapes.cellShape(last = true)) {
                Row(
                    modifier = Modifier.padding(Spacing.large),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.large),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.file_location),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SelectionContainer {
                            Text(location, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

/** Collects available audio properties in display order, omitting unknown values. */
@Composable
private fun fileStats(loaded: LoadedTrack): List<FileStat> {
    val audio = loaded.audio
    return buildList {
        (audio?.durationMs ?: loaded.track?.durationMs)
            ?.takeIf { it > 0 }
            ?.let {
                add(
                    FileStat(
                        Icons.Rounded.Schedule,
                        stringResource(R.string.file_duration),
                        formatDuration(it),
                    )
                )
            }
        (loaded.track?.sizeBytes ?: loaded.file?.sizeBytes)
            ?.takeIf { it > 0 }
            ?.let {
                add(
                    FileStat(
                        Icons.Rounded.SdStorage,
                        stringResource(R.string.file_size),
                        formatFileSize(it),
                    )
                )
            }
        audio
            ?.bitrateKbps
            ?.takeIf { it > 0 }
            ?.let {
                add(
                    FileStat(
                        Icons.Rounded.Speed,
                        stringResource(R.string.file_bitrate),
                        stringResource(R.string.file_bitrate_value, it),
                    )
                )
            }
        audio
            ?.sampleRateHz
            ?.takeIf { it > 0 }
            ?.let {
                add(
                    FileStat(
                        Icons.Rounded.GraphicEq,
                        stringResource(R.string.file_sample_rate),
                        stringResource(
                            R.string.file_sample_rate_value,
                            (it / 1000.0).toString().removeSuffix(".0"),
                        ),
                    )
                )
            }
        audio
            ?.channels
            ?.takeIf { it > 0 }
            ?.let {
                add(
                    FileStat(
                        Icons.Rounded.Speaker,
                        stringResource(R.string.file_channels),
                        when (it) {
                            1 -> stringResource(R.string.file_channels_mono)
                            2 -> stringResource(R.string.file_channels_stereo)
                            else -> it.toString()
                        },
                    )
                )
            }
    }
}

/** Displays the uppercase file extension badge, or a generic audio icon when unavailable. */
@Composable
private fun FormatBadge(extension: String?) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Box(
            modifier =
                Modifier.defaultMinSize(minWidth = BadgeSize, minHeight = BadgeSize)
                    .padding(horizontal = Spacing.medium),
            contentAlignment = Alignment.Center,
        ) {
            if (extension != null) {
                Text(
                    extension.uppercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                )
            } else {
                Icon(Icons.Rounded.AudioFile, contentDescription = null)
            }
        }
    }
}

@Composable
private fun StatTile(stat: FileStat, shape: Shape, modifier: Modifier = Modifier) {
    FilePiece(
        shape = shape,
        // Merge label and value so screen readers announce the stat as a single item.
        modifier = modifier.semantics(mergeDescendants = true) {},
    ) {
        Column(
            modifier = Modifier.padding(Spacing.large),
            verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
        ) {
            Icon(
                stat.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = Spacing.extraSmall).size(20.dp),
            )
            Text(
                stat.label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(stat.value, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
    }
}

@Composable
private fun FilePiece(
    shape: Shape,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        content = content,
    )
}

private const val StatsPerRow = 2
private val BadgeSize = 48.dp
