/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.bobbyesp.metadator.core.designsystem.blur.blurBehindDialogProperties
import com.bobbyesp.metadator.core.designsystem.component.LoadingScreen
import com.bobbyesp.metadator.core.designsystem.component.SwitchItem
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.batch.BatchProgress
import com.bobbyesp.metadator.core.domain.lyrics.LyricsEntry
import com.bobbyesp.metadator.core.domain.lyrics.LyricsOutcome
import com.bobbyesp.metadator.core.domain.lyrics.LyricsStatus
import com.bobbyesp.metadator.core.ui.R as CoreUiR

/**
 * Finding the lyrics of a selection, in stages: what will be sent, the search, a review of every
 * answer, and the write. Like the batch editor it fills the window it is in.
 */
@Composable
internal fun LyricsBatchScreen(
    state: LyricsBatchState,
    onIntent: (LyricsBatchIntent) -> Unit,
    onClose: () -> Unit,
) {
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val hasUnsaved = state.hasUnsavedFindings
    val leave = {
        if (hasUnsaved) {
            confirmDiscard = true
        } else {
            onClose()
        }
    }

    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = hasUnsaved,
        onBackCompleted = { confirmDiscard = true },
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(CoreUiR.string.lyrics_find)) },
                navigationIcon = {
                    IconButton(
                        onClick = leave,
                        enabled = state.stage != LyricsStage.Saving,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Rounded.Close, stringResource(CoreUiR.string.close))
                    }
                },
            )
        },
        bottomBar = { Actions(state, onIntent) },
    ) { padding ->
        val content = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
        when {
            state.stage == LyricsStage.Loading -> LoadingScreen(Modifier.padding(padding))
            state.targets.isEmpty() ->
                Box(content.padding(Spacing.extraLarge), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.lyrics_batch_none_readable),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                }

            state.stage == LyricsStage.Saving || state.stage == LyricsStage.Done ->
                SavingContent(state, content)

            else -> SongList(state, onIntent, content)
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            properties = blurBehindDialogProperties(),
            icon = { Icon(Icons.Rounded.Warning, null) },
            title = { Text(stringResource(R.string.lyrics_batch_discard_title)) },
            text = { Text(stringResource(R.string.lyrics_batch_discard_description)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDiscard = false
                        onClose()
                    }
                ) {
                    Text(stringResource(R.string.lyrics_batch_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) {
                    Text(stringResource(R.string.lyrics_batch_stay))
                }
            },
        )
    }
}

@Composable
private fun Actions(state: LyricsBatchState, onIntent: (LyricsBatchIntent) -> Unit) {
    val stage = state.stage
    if (stage == LyricsStage.Loading || state.targets.isEmpty()) return
    Column(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(Spacing.screen),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        when (stage) {
            LyricsStage.Setup ->
                ActionButton(
                    stringResource(CoreUiR.string.lyrics_find),
                    enabled = state.plan.toSearch > 0,
                    onClick = { onIntent(LyricsBatchIntent.Start) },
                )

            LyricsStage.Searching ->
                ActionButton(
                    stringResource(R.string.batch_cancel),
                    onClick = { onIntent(LyricsBatchIntent.Stop) },
                )

            LyricsStage.Review ->
                ActionButton(
                    pluralStringResource(
                        R.plurals.lyrics_batch_save,
                        state.chosen.size,
                        state.chosen.size,
                    ),
                    enabled = state.canSave,
                    onClick = { onIntent(LyricsBatchIntent.Save) },
                )

            LyricsStage.Saving ->
                ActionButton(
                    stringResource(R.string.batch_cancel),
                    onClick = { onIntent(LyricsBatchIntent.CancelSave) },
                )

            LyricsStage.Done -> {
                ActionButton(
                    stringResource(R.string.batch_finish),
                    onClick = { onIntent(LyricsBatchIntent.Dismiss) },
                )
                if (state.saving?.backups?.isNotEmpty() == true) {
                    TextButton(
                        onClick = { onIntent(LyricsBatchIntent.UndoAll) },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(stringResource(R.string.batch_undo_all))
                    }
                }
            }

            LyricsStage.Loading -> Unit
        }
    }
}

@Composable
private fun ActionButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.readableWidth().heightIn(min = ButtonDefaults.MediumContainerHeight),
    ) {
        Text(text, style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
    }
}

@Composable
private fun SongList(
    state: LyricsBatchState,
    onIntent: (LyricsBatchIntent) -> Unit,
    modifier: Modifier,
) {
    val setup = state.stage == LyricsStage.Setup
    val review = state.stage == LyricsStage.Review
    val entries = if (setup) state.plan.entries else state.search.entries
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.small),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        item(key = "header", contentType = "header") {
            Column(
                Modifier.readableWidth().padding(bottom = Spacing.medium),
                verticalArrangement = Arrangement.spacedBy(Spacing.medium),
            ) {
                when (state.stage) {
                    LyricsStage.Setup -> SetupHeader(state, onIntent)
                    LyricsStage.Searching -> SearchHeader(state)
                    else -> ReviewHeader(state, onIntent)
                }
            }
        }
        itemsIndexed(
            entries,
            key = { index, _ -> index },
            contentType = { _, _ -> "song" },
        ) { index, entry ->
            SongRow(
                entry = entry,
                index = index,
                count = entries.size,
                checked = if (review && entry.found != null) index in state.chosen else null,
                onToggle = { onIntent(LyricsBatchIntent.ToggleChosen(index)) },
                modifier = Modifier.readableWidth(),
            )
        }
    }
}

@Composable
private fun SetupHeader(state: LyricsBatchState, onIntent: (LyricsBatchIntent) -> Unit) {
    val toSearch = state.plan.toSearch
    val missingInfo = state.targets.count { it.query == null }
    Text(
        stringResource(R.string.lyrics_batch_privacy, state.provider),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        SwitchItem(
            title = stringResource(R.string.lyrics_batch_skip_existing),
            supportingText = stringResource(R.string.lyrics_batch_skip_existing_description),
            icon = Icons.Rounded.Lyrics,
            checked = state.skipExisting,
            onCheckedChange = { onIntent(LyricsBatchIntent.SetSkipExisting(it)) },
            shapes = GroupShapes.listItemShapes(0, 2),
        )
        SwitchItem(
            title = stringResource(R.string.lyrics_batch_replace_synced),
            supportingText = stringResource(R.string.lyrics_batch_replace_synced_description),
            icon = Icons.Rounded.Sync,
            checked = state.replaceSynced,
            enabled = !state.skipExisting,
            onCheckedChange = { onIntent(LyricsBatchIntent.SetReplaceSynced(it)) },
            shapes = GroupShapes.listItemShapes(1, 2),
        )
    }
    Text(
        pluralStringResource(R.plurals.lyrics_batch_to_search, toSearch, toSearch),
        style = MaterialTheme.typography.titleMedium,
    )
    if (missingInfo > 0) {
        Text(
            pluralStringResource(R.plurals.lyrics_batch_missing_info, missingInfo, missingInfo),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SearchHeader(state: LyricsBatchState) {
    val search = state.search
    Text(
        stringResource(R.string.lyrics_batch_progress, search.searched, search.toSearch),
        style = MaterialTheme.typography.titleMedium,
    )
    LinearWavyProgressIndicator(progress = { search.fraction }, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun ReviewHeader(state: LyricsBatchState, onIntent: (LyricsBatchIntent) -> Unit) {
    val search = state.search
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            pluralStringResource(
                R.plurals.lyrics_batch_found,
                search.toSearch,
                search.foundCount,
                search.toSearch,
            ),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        if (search.foundCount > 0) {
            val all = state.chosen.size == search.foundCount
            TextButton(
                onClick = { onIntent(LyricsBatchIntent.SetAllChosen(!all)) },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(
                    stringResource(
                        if (all) R.string.lyrics_batch_select_none else CoreUiR.string.select_all
                    )
                )
            }
        }
    }
    if (search.entries.any { it.outcome == LyricsOutcome.NotSearched }) {
        Text(
            stringResource(R.string.lyrics_batch_stopped),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * One song. While reviewing, a song with lyrics found is a checkbox row; any other shows what
 * happened to it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SongRow(
    entry: LyricsEntry,
    index: Int,
    count: Int,
    checked: Boolean?,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val replaces = entry.found != null && entry.target.hasLyrics
    val status =
        listOfNotNull(
                entry.target.artist,
                statusText(entry),
                stringResource(R.string.lyrics_status_replaces).takeIf { replaces },
            )
            .joinToString(" · ")
    val headline: @Composable () -> Unit = {
        Text(
            entry.target.title,
            style = MaterialTheme.typography.bodyLargeEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    val supporting: @Composable () -> Unit = {
        Text(status, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    if (checked != null) {
        SegmentedListItem(
            checked = checked,
            onCheckedChange = { onToggle() },
            shapes = GroupShapes.listItemShapes(index, count),
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            colors =
                ListItemDefaults.segmentedColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
            leadingContent = { Checkbox(checked = checked, onCheckedChange = null) },
            supportingContent = supporting,
            content = headline,
        )
    } else {
        ListItem(
            modifier = modifier.clip(GroupShapes.itemShape(index, count)),
            supportingContent = supporting,
            leadingContent = { StatusIcon(entry.status) },
            colors =
                ListItemDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
            content = headline,
        )
    }
}

@Composable
private fun StatusIcon(status: LyricsStatus) {
    val colors = MaterialTheme.colorScheme
    val size = Modifier.size(24.dp)
    when (status) {
        LyricsStatus.Searching -> CircularWavyProgressIndicator(modifier = size)
        LyricsStatus.Waiting -> StatusGlyph(Icons.Rounded.Schedule, colors.onSurfaceVariant)
        is LyricsStatus.Done ->
            when (status.outcome) {
                is LyricsOutcome.Found -> StatusGlyph(Icons.Rounded.CheckCircle, colors.primary)
                LyricsOutcome.Instrumental ->
                    StatusGlyph(Icons.Rounded.MusicOff, colors.onSurfaceVariant)

                LyricsOutcome.KeptSynced ->
                    StatusGlyph(Icons.Rounded.Lyrics, colors.onSurfaceVariant)

                LyricsOutcome.NotFound ->
                    StatusGlyph(Icons.Rounded.SearchOff, colors.onSurfaceVariant)

                LyricsOutcome.Offline -> StatusGlyph(Icons.Rounded.CloudOff, colors.error)
                is LyricsOutcome.Failed -> StatusGlyph(Icons.Rounded.Error, colors.error)
                LyricsOutcome.HasLyrics -> StatusGlyph(Icons.Rounded.Lyrics, colors.primary)
                LyricsOutcome.MissingInfo -> StatusGlyph(Icons.Rounded.Warning, colors.error)
                LyricsOutcome.NotSearched ->
                    StatusGlyph(Icons.Rounded.Remove, colors.onSurfaceVariant)
            }
    }
}

@Composable
private fun StatusGlyph(icon: ImageVector, tint: Color) {
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
}

@Composable
private fun statusText(entry: LyricsEntry): String =
    stringResource(
        when (val status = entry.status) {
            LyricsStatus.Waiting -> R.string.lyrics_status_waiting
            LyricsStatus.Searching -> R.string.lyrics_status_searching
            is LyricsStatus.Done ->
                when (status.outcome) {
                    is LyricsOutcome.FoundSynced -> R.string.lyrics_status_synced
                    is LyricsOutcome.FoundPlain -> R.string.lyrics_status_plain
                    LyricsOutcome.Instrumental -> R.string.lyrics_status_instrumental
                    LyricsOutcome.KeptSynced -> R.string.lyrics_status_kept_synced
                    LyricsOutcome.NotFound -> R.string.lyrics_status_not_found
                    LyricsOutcome.Offline -> R.string.lyrics_status_offline
                    is LyricsOutcome.Failed -> R.string.lyrics_status_failed
                    LyricsOutcome.HasLyrics -> R.string.lyrics_status_has_lyrics
                    LyricsOutcome.MissingInfo -> R.string.lyrics_status_missing_info
                    LyricsOutcome.NotSearched -> R.string.lyrics_status_not_searched
                }
        }
    )

@Composable
private fun SavingContent(state: LyricsBatchState, modifier: Modifier) {
    val progress = state.saving ?: BatchProgress(total = state.chosen.size)
    Column(
        modifier.padding(Spacing.extraLarge),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.medium, Alignment.CenterVertically),
    ) {
        Column(
            Modifier.readableWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.medium),
        ) {
            if (progress.isRunning) {
                Text(
                    stringResource(
                        R.string.batch_running,
                        (progress.done + 1).coerceAtMost(progress.total),
                        progress.total,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                )
                LinearWavyProgressIndicator(
                    progress = { progress.fraction },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp),
                )
                Text(
                    pluralStringResource(
                        R.plurals.batch_saved,
                        progress.saved.size,
                        progress.saved.size,
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
                if (progress.wasCancelled) {
                    Text(stringResource(R.string.batch_cancelled), textAlign = TextAlign.Center)
                }
                if (progress.failed.isNotEmpty()) {
                    Text(
                        pluralStringResource(
                            R.plurals.batch_failed,
                            progress.failed.size,
                            progress.failed.size,
                        ),
                        color = MaterialTheme.colorScheme.error,
                    )
                    progress.failed.take(MAX_FAILURES_SHOWN).forEach { result ->
                        Text(
                            "${result.item.displayName}: ${stringResource(reason(result.outcome))}",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

private const val MAX_FAILURES_SHOWN = 5
