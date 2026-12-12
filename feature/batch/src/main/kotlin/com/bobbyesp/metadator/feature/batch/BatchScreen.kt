/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.bobbyesp.metadator.core.designsystem.blur.blurBehindDialogProperties
import com.bobbyesp.metadator.core.designsystem.blur.blurHalo
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.blur.rememberBlurSource
import com.bobbyesp.metadator.core.designsystem.component.ActionMenu
import com.bobbyesp.metadator.core.designsystem.component.FloatingActionToolbar
import com.bobbyesp.metadator.core.designsystem.component.FloatingActionToolbarDefaults
import com.bobbyesp.metadator.core.designsystem.component.LoadingScreen
import com.bobbyesp.metadator.core.designsystem.component.MenuAction
import com.bobbyesp.metadator.core.designsystem.component.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.component.sidesOf
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.save.SaveOutcome
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.snackbar.bottomControl

/**
 * Two-stage batch tag editor covering field editing, lazy per-song diff review, and the final write
 * report. Only a few songs are shown during editing and review rows compute diffs lazily so
 * selections of thousands of files stay responsive.
 */
@Composable
internal fun BatchScreen(state: BatchState, onIntent: (BatchIntent) -> Unit, onClose: () -> Unit) {
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val progress = state.progress
    val finished = progress != null && !progress.isRunning
    val reviewing = state.stage == BatchStage.Review && !finished
    val unsaved = state.hasChanges && progress == null
    val leave = {
        when {
            finished -> onIntent(BatchIntent.Dismiss)
            unsaved -> confirmDiscard = true
            else -> onClose()
        }
    }

    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = reviewing || unsaved || finished,
        onBackCompleted = {
            if (reviewing) onIntent(BatchIntent.ShowStage(BatchStage.Edit)) else leave()
        },
    )

    val pickCover =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) onIntent(BatchIntent.SetCoverFromUri(uri.toString()))
        }
    val source = rememberBlurSource()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Use a compact pinned top bar on short screens such as landscape phones.
        val short = maxHeight < ShortHeight
        val scrollBehavior =
            if (short) TopAppBarDefaults.pinnedScrollBehavior()
            else TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                BatchTopBar(
                    state = state,
                    finished = finished,
                    compact = short,
                    onClose = leave,
                    onIntent = onIntent,
                    scrollBehavior = scrollBehavior,
                )
            },
        ) { padding ->
            if (state.loading) {
                ReadingProgress(state.read, state.total, Modifier.padding(padding))
                return@Scaffold
            }
            if (state.files.isEmpty()) {
                PlaceholderCard(
                    title = stringResource(R.string.batch_none_readable),
                    description = stringResource(R.string.batch_none_readable_description),
                    icon = Icons.Rounded.Close,
                    isError = true,
                    actionText = stringResource(CoreUiR.string.close),
                    onAction = onClose,
                    modifier = Modifier.padding(padding).padding(Spacing.screen),
                )
                return@Scaffold
            }
            val bottom =
                Spacing.floatingClearance +
                    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            BoxWithConstraints(
                Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).sidesOf(padding)
            ) {
                val layout = remember(maxWidth, bottom) { BatchLayout.of(maxWidth, bottom) }
                val motion = MaterialTheme.motionScheme
                AnimatedContent(
                    targetState = if (finished) BatchStage.Review else state.stage,
                    transitionSpec = {
                        val direction = if (targetState == BatchStage.Review) 1 else -1
                        (slideInHorizontally(motion.defaultSpatialSpec()) { direction * it / 4 } +
                            fadeIn(motion.defaultEffectsSpec())) togetherWith
                            (slideOutHorizontally(motion.defaultSpatialSpec()) {
                                -direction * it / 4
                            } + fadeOut(motion.fastEffectsSpec()))
                    },
                    modifier = Modifier.fillMaxSize().imePadding().blurSource(source),
                    label = "BatchStage",
                ) { stage ->
                    when (stage) {
                        BatchStage.Edit ->
                            BatchEditContent(
                                state = state,
                                layout = layout,
                                onPickCover = {
                                    pickCover.launch(
                                        PickVisualMediaRequest(
                                            ActivityResultContracts.PickVisualMedia.ImageOnly
                                        )
                                    )
                                },
                                onIntent = onIntent,
                            )

                        BatchStage.Review ->
                            BatchReviewContent(
                                state = state,
                                layout = layout,
                                onIntent = onIntent,
                            )
                    }
                }

                // Fade the blur halo in place instead of sliding it out with the toolbar.
                val halo =
                    animateFloatAsState(
                        targetValue = if (finished) 0f else 1f,
                        animationSpec = motion.defaultEffectsSpec(),
                        label = "BatchToolbarHalo",
                    )
                val haloed by
                    remember(finished) { computedStateOf { !finished || halo.value > 0f } }
                AnimatedVisibility(
                    visible = !finished,
                    enter = slideInVertically(motion.defaultSpatialSpec()) { it } + fadeIn(),
                    exit = slideOutVertically(motion.fastSpatialSpec()) { it } + fadeOut(),
                    modifier =
                        Modifier.align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = Spacing.large)
                            .then(
                                if (haloed) {
                                    Modifier.blurHalo(
                                        source = source,
                                        shape = FloatingActionToolbarDefaults.HaloShape,
                                        strength = { halo.value },
                                    )
                                } else Modifier
                            ),
                ) {
                    BatchToolbar(
                        canApply = state.canApply,
                        hasChanges = state.hasChanges,
                        reviewing = reviewing,
                        onApply = { onIntent(BatchIntent.Apply) },
                        onToggleReview = {
                            onIntent(
                                BatchIntent.ShowStage(
                                    if (reviewing) BatchStage.Edit else BatchStage.Review
                                )
                            )
                        },
                        onResetAll = { onIntent(BatchIntent.ResetAll) },
                        modifier = Modifier.bottomControl(),
                    )
                }
            }
        }
    }

    if (state.showWriteModeGuide && !state.loading && !finished && progress?.isRunning != true) {
        BatchWriteModeGuideSheet(
            initialMode = state.writeMode,
            initialCacheLimitMb = state.writeCacheLimitMb,
            recommendation = state.cacheRecommendation,
            onConfirm = { mode, limitMb ->
                onIntent(BatchIntent.ConfirmWriteModeGuide(mode, limitMb))
            },
            onDismiss = { onIntent(BatchIntent.DismissWriteModeGuide) },
        )
    }

    if (progress?.isRunning == true) {
        WritingDialog(progress.done, progress.total, onCancel = { onIntent(BatchIntent.Cancel) })
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            properties = blurBehindDialogProperties(),
            title = { Text(stringResource(R.string.batch_discard_title)) },
            text = { Text(stringResource(R.string.batch_discard_description)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDiscard = false
                        onIntent(BatchIntent.Dismiss)
                    }
                ) {
                    Text(stringResource(R.string.batch_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) {
                    Text(stringResource(R.string.batch_stay))
                }
            },
        )
    }
}

@Composable
private fun BatchTopBar(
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
    val navigationIcon: @Composable () -> Unit = {
        IconButton(
            onClick = onClose,
            enabled = state.progress?.isRunning != true,
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(Icons.Rounded.Close, stringResource(CoreUiR.string.close))
        }
    }
    val actions: @Composable RowScope.() -> Unit = {
        if (!finished && !state.loading) {
            Box {
                IconButton(onClick = { menu = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.MoreVert, stringResource(R.string.batch_more))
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
private fun BatchToolbar(
    canApply: Boolean,
    hasChanges: Boolean,
    reviewing: Boolean,
    onApply: () -> Unit,
    onToggleReview: () -> Unit,
    onResetAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FloatingActionToolbar(
        onPrimaryAction = { if (canApply) onApply() },
        primaryAction = { Icon(Icons.Rounded.Check, stringResource(R.string.batch_apply)) },
        modifier = modifier,
    ) {
        IconButton(onClick = onToggleReview, shapes = IconButtonDefaults.shapes()) {
            if (reviewing) Icon(Icons.Rounded.Edit, stringResource(R.string.batch_back_to_edit))
            else Icon(Icons.Rounded.FactCheck, stringResource(R.string.batch_review))
        }
        IconButton(
            onClick = onResetAll,
            enabled = hasChanges,
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.batch_reset_all))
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
