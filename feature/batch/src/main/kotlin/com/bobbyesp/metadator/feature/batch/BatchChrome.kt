/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.blurBehindDialogProperties
import com.bobbyesp.metadator.core.designsystem.component.LoadingScreen
import com.bobbyesp.metadator.core.designsystem.component.TooltipIconButton
import com.bobbyesp.metadator.core.designsystem.component.surface.ActionMenu
import com.bobbyesp.metadator.core.designsystem.component.surface.FloatingActionToolbar
import com.bobbyesp.metadator.core.designsystem.component.surface.MenuAction
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.save.SaveOutcome
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.batch.state.BatchIntent
import com.bobbyesp.metadator.feature.batch.state.BatchStage
import com.bobbyesp.metadator.feature.batch.state.BatchState

@Composable
internal fun BatchTopBar(
    state: BatchState,
    finished: Boolean,
    compact: Boolean,
    onClose: () -> Unit,
    onIntent: (BatchIntent) -> Unit,
    scrollBehavior: androidx.compose.material3.TopAppBarScrollBehavior,
) {
    val count = state.targets.size.takeIf { !state.loading } ?: state.total
    val title =
        when {
            finished -> stringResource(R.string.batch_done_title)
            state.stage == BatchStage.Review -> stringResource(R.string.batch_review)
            else -> pluralStringResource(R.plurals.batch_title, count, count)
        }
    val overview = state.overview
    val subtitle =
        if (state.loading) null
        else
            listOfNotNull(
                    overview.albums
                        .takeIf { it > 0 }
                        ?.let { pluralStringResource(R.plurals.batch_albums, it, it) },
                    overview.artists
                        .takeIf { it > 0 }
                        ?.let { pluralStringResource(R.plurals.batch_artists, it, it) },
                )
                .joinToString(" · ")
                .ifEmpty { null }
    var menu by rememberSaveable { mutableStateOf(false) }
    val closeLabel = stringResource(CoreUiR.string.close)
    val moreLabel = stringResource(R.string.batch_more)
    val navigationIcon: @Composable () -> Unit = {
        TooltipIconButton(
            label = closeLabel,
            onClick = onClose,
            enabled = state.progress?.isRunning != true && !state.applying && !state.undoing,
        ) {
            Icon(Icons.Rounded.Close, closeLabel)
        }
    }
    val actions: @Composable RowScope.() -> Unit = {
        if (!finished && !state.loading) {
            Box {
                TooltipIconButton(label = moreLabel, onClick = { menu = true }) {
                    Icon(Icons.Rounded.MoreVert, moreLabel)
                }
                ActionMenu(
                    expanded = menu,
                    onDismissRequest = { menu = false },
                    actions =
                        listOf(
                            MenuAction(
                                stringResource(R.string.batch_reset_all),
                                Icons.AutoMirrored.Rounded.Undo,
                                enabled = state.hasChanges || state.excluded.isNotEmpty(),
                            ) {
                                onIntent(BatchIntent.ResetAll)
                            },
                            MenuAction(
                                stringResource(R.string.batch_include_all),
                                Icons.Rounded.Check,
                                enabled = state.excluded.isNotEmpty(),
                            ) {
                                onIntent(BatchIntent.IncludeAll(true))
                            },
                        ),
                )
            }
        }
    }
    BatchAppBar(
        title = title,
        subtitle = subtitle,
        compact = compact,
        scrollBehavior = scrollBehavior,
        navigationIcon = navigationIcon,
        actions = actions,
    )
}

@Composable
internal fun BatchToolbar(
    canApply: Boolean,
    hasChanges: Boolean,
    reviewing: Boolean,
    onApply: () -> Unit,
    onToggleReview: () -> Unit,
    onResetAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val applyLabel = stringResource(R.string.batch_apply)
    val reviewLabel =
        stringResource(if (reviewing) R.string.batch_back_to_edit else R.string.batch_review)
    val resetLabel = stringResource(R.string.batch_reset_all)
    FloatingActionToolbar(
        onPrimaryAction = { if (canApply) onApply() },
        primaryTooltip = applyLabel,
        primaryAction = { Icon(Icons.Rounded.Check, applyLabel) },
        modifier = modifier,
    ) {
        TooltipIconButton(label = reviewLabel, onClick = onToggleReview) {
            if (reviewing) Icon(Icons.Rounded.Edit, reviewLabel)
            else Icon(Icons.AutoMirrored.Rounded.FactCheck, reviewLabel)
        }
        TooltipIconButton(label = resetLabel, onClick = onResetAll, enabled = hasChanges) {
            Icon(Icons.AutoMirrored.Rounded.Undo, resetLabel)
        }
    }
}

/** Displays determinate reading progress for large batches, or a spinner for small ones. */
@Composable
internal fun ReadingProgress(read: Int, total: Int, modifier: Modifier = Modifier) {
    if (total < SHOW_READING_FROM) {
        LoadingScreen(modifier)
        return
    }
    Box(modifier.fillMaxSize().padding(Spacing.huge), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.large),
            modifier = Modifier.widthIn(max = 360.dp),
        ) {
            LinearWavyProgressIndicator(
                progress = { if (total == 0) 0f else read.toFloat() / total },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                stringResource(R.string.batch_reading, read, total),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun WritingDialog(done: Int, total: Int, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        properties = blurBehindDialogProperties(),
        title = {
            Text(stringResource(R.string.batch_running, (done + 1).coerceAtMost(total), total))
        },
        text = {
            LinearWavyProgressIndicator(
                progress = { if (total == 0) 1f else done.toFloat() / total },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = onCancel) {
                Text(stringResource(R.string.batch_cancel))
            }
        },
    )
}

internal fun reason(outcome: SaveOutcome): Int =
    when (outcome) {
        SaveOutcome.NeedsAccess -> R.string.batch_reason_access
        SaveOutcome.Refused -> R.string.batch_reason_refused
        SaveOutcome.FileGone -> R.string.batch_reason_gone
        SaveOutcome.Unsupported -> R.string.batch_reason_unsupported
        else -> R.string.batch_reason_failed
    }

/**
 * Minimum batch size to show a determinate progress bar instead of a spinner that would only flash.
 */
private const val SHOW_READING_FROM = 40
