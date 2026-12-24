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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.res.stringResource
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.bobbyesp.metadator.core.designsystem.blur.blurBehindDialogProperties
import com.bobbyesp.metadator.core.designsystem.blur.blurHalo
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.blur.rememberBlurSource
import com.bobbyesp.metadator.core.designsystem.component.sidesOf
import com.bobbyesp.metadator.core.designsystem.component.surface.FloatingActionToolbarDefaults
import com.bobbyesp.metadator.core.designsystem.component.surface.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.picker.rememberPickerLaunch
import com.bobbyesp.metadator.core.ui.snackbar.bottomControl
import com.bobbyesp.metadator.feature.batch.edit.BatchEditContent
import com.bobbyesp.metadator.feature.batch.edit.BatchWriteModeGuideSheet
import com.bobbyesp.metadator.feature.batch.review.BatchReviewContent
import com.bobbyesp.metadator.feature.batch.state.BatchIntent
import com.bobbyesp.metadator.feature.batch.state.BatchStage
import com.bobbyesp.metadator.feature.batch.state.BatchState
import com.bobbyesp.metadator.feature.batch.tools.label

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
    val busy = state.applying || state.undoing || progress?.isRunning == true
    val leave = {
        when {
            busy -> Unit
            finished -> onIntent(BatchIntent.Dismiss)
            unsaved -> confirmDiscard = true
            else -> onClose()
        }
    }

    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = reviewing || unsaved || finished || busy,
        onBackCompleted = {
            if (busy) return@NavigationBackHandler
            if (reviewing) onIntent(BatchIntent.ShowStage(BatchStage.Edit)) else leave()
        },
    )

    val pickCover =
        rememberPickerLaunch(
            rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                if (uri != null) onIntent(BatchIntent.SetCoverFromUri(uri.toString()))
            }
        )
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
                                    pickCover(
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
