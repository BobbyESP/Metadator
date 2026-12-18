/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.input.ActionButtonGroup
import com.bobbyesp.metadator.core.designsystem.component.input.GroupAction
import com.bobbyesp.metadator.core.designsystem.component.input.GroupedItemDefaults
import com.bobbyesp.metadator.core.designsystem.component.input.ItemIcon
import com.bobbyesp.metadator.core.designsystem.component.input.LabelChip
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.ui.component.ArtworkImage
import com.bobbyesp.metadator.core.ui.component.CoverStack
import com.bobbyesp.metadator.feature.batch.R
import com.bobbyesp.metadator.feature.batch.state.BatchTools
import com.bobbyesp.metadator.feature.batch.tools.BatchTool
import com.bobbyesp.metadator.tags.api.model.ArtworkChange

/** Shows the pending cover action and controls to replace, remove, or keep existing artwork. */
@Composable
internal fun CoverSection(
    cover: ArtworkChange,
    covers: List<String>,
    onPick: () -> Unit,
    onRemove: () -> Unit,
    onKeep: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = GroupShapes.itemShape(0, 1),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier.padding(Spacing.large),
            verticalArrangement = Arrangement.spacedBy(Spacing.large),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.large),
            ) {
                Box(Modifier.size(CoverPreviewSize)) {
                    when (cover) {
                        is ArtworkChange.Replace ->
                            ArtworkImage(
                                cover.picture.data,
                                null,
                                Modifier.fillMaxSize(),
                                MaterialTheme.shapes.large,
                            )

                        ArtworkChange.Remove ->
                            ArtworkImage(
                                null,
                                null,
                                Modifier.fillMaxSize(),
                                MaterialTheme.shapes.large,
                            )

                        ArtworkChange.Unchanged -> CoverStack(covers, size = CoverPreviewSize)
                    }
                }
                Text(
                    stringResource(
                        when (cover) {
                            is ArtworkChange.Replace -> R.string.batch_cover_will_replace
                            ArtworkChange.Remove -> R.string.batch_cover_will_remove
                            ArtworkChange.Unchanged -> R.string.batch_cover_unchanged
                        }
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color =
                        if (cover == ArtworkChange.Remove) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
            ActionButtonGroup(
                primary =
                    GroupAction(
                        stringResource(R.string.batch_cover_set),
                        Icons.Rounded.Image,
                        onClick = onPick,
                    ),
                secondary =
                    listOfNotNull(
                        GroupAction(
                                stringResource(R.string.batch_cover_remove),
                                Icons.Rounded.Delete,
                                labeled = false,
                                onClick = onRemove,
                            )
                            .takeIf { cover != ArtworkChange.Remove },
                        GroupAction(
                                stringResource(R.string.batch_cover_keep),
                                Icons.AutoMirrored.Rounded.Undo,
                                labeled = false,
                                onClick = onKeep,
                            )
                            .takeIf { cover != ArtworkChange.Unchanged },
                    ),
                prominent = false,
                modifier = Modifier.widthIn(max = 520.dp),
            )
        }
    }
}

private val CoverPreviewSize = 88.dp

/**
 * Row for a batch tool, showing its description when off or a summary of active settings when on.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ToolRow(
    tool: BatchTool,
    tools: BatchTools,
    count: Int,
    onClick: () -> Unit,
    index: Int,
    size: Int,
    modifier: Modifier = Modifier,
) {
    val on = tool.isOn(tools)
    SegmentedListItem(
        onClick = onClick,
        shapes = GroupShapes.listItemShapes(index, size),
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        colors = GroupedItemDefaults.colors(),
        leadingContent = { ItemIcon(tool.icon) },
        trailingContent =
            if (on) {
                { LabelChip(stringResource(R.string.batch_tool_on), Icons.Rounded.Check) }
            } else null,
        supportingContent = {
            Text(if (on) tool.summary(tools, count) else stringResource(tool.description))
        },
    ) {
        Text(stringResource(tool.title), style = MaterialTheme.typography.bodyLargeEmphasized)
    }
}

@Composable
internal fun GroupNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Start,
        modifier = modifier.padding(bottom = Spacing.small),
    )
}
