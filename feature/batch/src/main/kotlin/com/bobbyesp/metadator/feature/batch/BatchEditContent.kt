/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.ActionButtonGroup
import com.bobbyesp.metadator.core.designsystem.component.GroupAction
import com.bobbyesp.metadator.core.designsystem.component.GroupedItemDefaults
import com.bobbyesp.metadator.core.designsystem.component.ItemIcon
import com.bobbyesp.metadator.core.designsystem.component.LabelChip
import com.bobbyesp.metadator.core.designsystem.component.NavigationItem
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.ArtworkImage
import com.bobbyesp.metadator.core.ui.component.CoverStack
import com.bobbyesp.metadator.tags.api.ArtworkChange

/** Number of songs previewed during editing; the full list appears on the review stage. */
private const val SongsShown = 3

@Composable
internal fun BatchEditContent(
    state: BatchState,
    layout: BatchLayout,
    onPickCover: () -> Unit,
    onIntent: (BatchIntent) -> Unit,
) {
    var openTool by rememberSaveable { mutableStateOf<BatchTool?>(null) }
    var addingTag by rememberSaveable { mutableStateOf(false) }

    BatchColumns(
        layout = layout,
        lead = {
            item(key = "header", contentType = "header") {
                BatchHeader(
                    state,
                    coverSize = if (layout.isTwoColumn) SideCoverSize else HeaderCoverSize,
                    modifier = Modifier.readableWidth().padding(vertical = Spacing.large),
                )
            }
            if (state.unreadable.isNotEmpty()) {
                item(key = "unreadable", contentType = "notice") {
                    UnreadableNotice(state.unreadable.size, Modifier.readableWidth())
                }
            }
            songs(state, onIntent)
        },
        main = { fieldGroups(state, onIntent, onAddTag = { addingTag = true }) },
        trail = {
            item(key = "cover-header", contentType = "header-text") {
                SectionHeader(stringResource(CoreUiR.string.cover), Modifier.readableWidth())
            }
            item(key = "cover", contentType = "cover") {
                CoverSection(
                    cover = state.cover,
                    covers = state.overview.covers,
                    onPick = onPickCover,
                    onRemove = { onIntent(BatchIntent.RemoveCovers) },
                    onKeep = { onIntent(BatchIntent.KeepCovers) },
                    modifier = Modifier.readableWidth(),
                )
            }
            item(key = "tools-header", contentType = "header-text") {
                SectionHeader(stringResource(R.string.batch_tools), Modifier.readableWidth())
            }
            val tools = BatchTool.entries
            itemsIndexed(
                tools,
                key = { _, tool -> "tool-${tool.name}" },
                contentType = { _, _ -> "tool" },
            ) { index, tool ->
                ToolRow(
                    tool = tool,
                    tools = state.tools,
                    count = state.targets.size,
                    onClick = { openTool = tool },
                    index = index,
                    size = tools.size,
                    modifier =
                        Modifier.readableWidth().padding(bottom = ListItemDefaults.SegmentedGap),
                )
            }
        },
    )

    openTool?.let { tool ->
        ToolSheet(tool = tool, state = state, onIntent = onIntent, onDismiss = { openTool = null })
    }
    if (addingTag) {
        AddTagDialog(
            onAdd = {
                onIntent(BatchIntent.AddCustomKey(it))
                addingTag = false
            },
            onDismiss = { addingTag = false },
        )
    }
}

/** Displays stacked artwork and summary chips for the current selection. */
@Composable
private fun BatchHeader(state: BatchState, coverSize: Dp, modifier: Modifier = Modifier) {
    val overview = state.overview
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.large),
    ) {
        CoverStack(overview.covers, size = coverSize)
        FlowRow(
            horizontalArrangement =
                Arrangement.spacedBy(Spacing.small, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(Spacing.small),
            modifier = Modifier.fillMaxWidth(),
        ) {
            overview.formats.take(MaxFormats).forEach { (format, songs) ->
                LabelChip("$format · $songs", Icons.Rounded.AudioFile)
            }
            if (overview.albums > 1) {
                LabelChip(stringResource(R.string.batch_mixed_albums), Icons.Rounded.Album)
            }
            if (state.excluded.isNotEmpty()) {
                LabelChip(
                    pluralStringResource(
                        R.plurals.batch_excluded,
                        state.excluded.size,
                        state.excluded.size,
                    ),
                    Icons.Rounded.Delete,
                )
            }
        }
    }
}

private const val MaxFormats = 3

private val HeaderCoverSize = 200.dp

/** Reduced cover size for the narrower side column in two-column layouts. */
private val SideCoverSize = 160.dp

@Composable
private fun UnreadableNotice(count: Int, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.padding(bottom = Spacing.medium),
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Row(
            Modifier.padding(Spacing.large),
            horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.Icon(Icons.Rounded.Warning, contentDescription = null)
            Text(
                pluralStringResource(R.plurals.batch_unreadable, count, count),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/**
 * Shows the first few target songs in numbering order, followed by a row to open the full review.
 */
private fun LazyListScope.songs(state: BatchState, onIntent: (BatchIntent) -> Unit) {
    item(key = "songs-header", contentType = "header-text") {
        SectionHeader(stringResource(R.string.batch_section_songs), Modifier.readableWidth())
    }
    val shown = state.targets.take(SongsShown)
    val size = shown.size + 1
    itemsIndexed(
        shown,
        key = { _, file -> ItemKey.of("batch-song", file.key) },
        contentType = { _, _ -> "song" },
    ) { index, file ->
        SongRow(
            file = file,
            index = index,
            size = size,
            modifier = Modifier.readableWidth().padding(bottom = ListItemDefaults.SegmentedGap),
        )
    }
    item(key = "songs-all", contentType = "navigation") {
        NavigationItem(
            title =
                pluralStringResource(R.plurals.batch_see_all, state.files.size, state.files.size),
            supportingText = stringResource(R.string.batch_see_all_description),
            icon = Icons.Rounded.AudioFile,
            onClick = { onIntent(BatchIntent.ShowStage(BatchStage.Review)) },
            shapes = GroupShapes.listItemShapes(size - 1, size),
            modifier = Modifier.readableWidth(),
        )
    }
}

@Composable
private fun SongRow(file: BatchFile, index: Int, size: Int, modifier: Modifier = Modifier) {
    ListItem(
        modifier = modifier.clip(GroupShapes.itemShape(index, size)),
        colors =
            ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        leadingContent = {
            ArtworkImage(file.artwork, null, Modifier.size(SongArtSize), MaterialTheme.shapes.small)
        },
        supportingContent = {
            Text(
                file.item.displayName,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    ) {
        Text(file.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

internal val SongArtSize = 44.dp

/** Shows the pending cover action and controls to replace, remove, or keep existing artwork. */
@Composable
private fun CoverSection(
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
private fun ToolRow(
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
