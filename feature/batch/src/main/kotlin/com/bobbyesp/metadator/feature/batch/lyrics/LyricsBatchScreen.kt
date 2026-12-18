/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.lyrics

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.bobbyesp.metadator.core.designsystem.blur.blurBehindDialogProperties
import com.bobbyesp.metadator.core.designsystem.blur.blurHalo
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.blur.rememberBlurSource
import com.bobbyesp.metadator.core.designsystem.component.sidesOf
import com.bobbyesp.metadator.core.designsystem.component.surface.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsEntry
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.snackbar.bottomControl
import com.bobbyesp.metadator.feature.batch.BatchAppBar
import com.bobbyesp.metadator.feature.batch.BatchLayout
import com.bobbyesp.metadator.feature.batch.R
import com.bobbyesp.metadator.feature.batch.ReadingProgress
import com.bobbyesp.metadator.feature.batch.ShortHeight
import com.bobbyesp.metadator.feature.batch.WritingDialog
import com.bobbyesp.metadator.feature.batch.review.ResultContent
import com.bobbyesp.metadator.feature.batch.tools.label

/**
 * Multi-stage batch lyrics lookup screen covering scope setup, online search, result review, and
 * saving. Uses the same adaptive column layout as the batch editor and loads lyrics previews lazily
 * when a row expands so large selections stay responsive.
 */
@Composable
internal fun LyricsBatchScreen(
    state: LyricsBatchState,
    onIntent: (LyricsBatchIntent) -> Unit,
    loadLyrics: suspend (index: Int) -> String?,
    onClose: () -> Unit,
) {
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val hasUnsaved = state.hasUnsavedFindings
    val stage = state.stage
    val finished = stage == LyricsStage.Done
    val busy = state.preparingSave || state.undoing || stage == LyricsStage.Saving
    val leave = {
        when {
            busy -> Unit
            finished -> onIntent(LyricsBatchIntent.Dismiss)
            hasUnsaved -> confirmDiscard = true
            else -> onClose()
        }
    }

    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = hasUnsaved || finished || busy,
        onBackCompleted = { if (!busy) leave() },
    )

    val source = rememberBlurSource()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val short = maxHeight < ShortHeight
        val scrollBehavior =
            if (short) TopAppBarDefaults.pinnedScrollBehavior()
            else TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                BatchAppBar(
                    title =
                        stringResource(
                            if (finished) R.string.batch_done_title else CoreUiR.string.lyrics_find
                        ),
                    subtitle = subtitle(state),
                    compact = short,
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        IconButton(
                            onClick = leave,
                            enabled = !busy,
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Rounded.Close, stringResource(CoreUiR.string.close))
                        }
                    },
                )
            },
        ) { padding ->
            if (stage == LyricsStage.Loading) {
                ReadingProgress(state.read, state.total, Modifier.padding(padding))
                return@Scaffold
            }
            if (state.targets.isEmpty()) {
                PlaceholderCard(
                    title = stringResource(R.string.lyrics_batch_none_readable),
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
                    targetState = finished,
                    transitionSpec = {
                        (slideInHorizontally(motion.defaultSpatialSpec()) { it / 4 } +
                            fadeIn(motion.defaultEffectsSpec())) togetherWith
                            (slideOutHorizontally(motion.defaultSpatialSpec()) { -it / 4 } +
                                fadeOut(motion.fastEffectsSpec()))
                    },
                    modifier = Modifier.fillMaxSize().blurSource(source),
                    label = "LyricsBatchStage",
                ) { done ->
                    val progress = state.saving
                    if (done && progress != null) {
                        ResultContent(
                            progress = progress,
                            layout = layout,
                            onFinish = { onIntent(LyricsBatchIntent.Dismiss) },
                            onUndoAll = { onIntent(LyricsBatchIntent.UndoAll) },
                            undoing = state.undoing,
                        )
                    } else {
                        LyricsContent(state, layout, onIntent, loadLyrics)
                    }
                }

                // Fade the blur halo in place instead of sliding it out with the action button.
                val halo =
                    animateFloatAsState(
                        targetValue = if (finished) 0f else 1f,
                        animationSpec = motion.defaultEffectsSpec(),
                        label = "LyricsActionHalo",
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
                            .padding(
                                bottom = Spacing.large,
                                start = Spacing.screen,
                                end = Spacing.screen,
                            )
                            .then(
                                if (haloed) {
                                    Modifier.blurHalo(
                                        source = source,
                                        shape = CircleShape,
                                        strength = { halo.value },
                                    )
                                } else Modifier
                            ),
                ) {
                    MainAction(state, onIntent, Modifier.bottomControl())
                }
            }
        }
    }

    state.saving
        ?.takeIf { it.isRunning }
        ?.let { progress ->
            WritingDialog(
                progress.done,
                progress.total,
                onCancel = { onIntent(LyricsBatchIntent.CancelSave) },
            )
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
private fun subtitle(state: LyricsBatchState): String? {
    if (state.stage == LyricsStage.Loading) return null
    val songs = state.targets.size
    return listOfNotNull(
            pluralStringResource(R.plurals.batch_review_songs, songs, songs),
            state.provider.ifEmpty { null },
        )
        .joinToString(" · ")
}

/** Primary floating action button that starts the lookup, stops it, or saves selected lyrics. */
@Composable
private fun MainAction(
    state: LyricsBatchState,
    onIntent: (LyricsBatchIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val height = ButtonDefaults.MediumContainerHeight
    val buttonModifier = modifier.heightIn(min = height)
    val label: @Composable (ImageVector, String) -> Unit = { icon, text ->
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)),
        )
        Text(
            text,
            style = ButtonDefaults.textStyleFor(height),
            modifier = Modifier.padding(start = ButtonDefaults.iconSpacingFor(height)),
        )
    }
    when (state.stage) {
        LyricsStage.Searching ->
            FilledTonalButton(
                onClick = { onIntent(LyricsBatchIntent.Stop) },
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.contentPaddingFor(height),
                modifier = buttonModifier,
            ) {
                label(Icons.Rounded.Stop, stringResource(R.string.batch_cancel))
            }

        LyricsStage.Review,
        LyricsStage.Saving -> {
            val chosen = state.chosen.size
            Button(
                onClick = { onIntent(LyricsBatchIntent.Save) },
                enabled = state.canSave,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.contentPaddingFor(height),
                modifier = buttonModifier,
            ) {
                label(
                    Icons.Rounded.Save,
                    pluralStringResource(R.plurals.lyrics_batch_save, chosen, chosen),
                )
            }
        }

        else -> {
            val toSearch = state.plan.toSearch
            Button(
                onClick = { onIntent(LyricsBatchIntent.Start) },
                enabled = toSearch > 0,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.contentPaddingFor(height),
                modifier = buttonModifier,
            ) {
                label(
                    Icons.Rounded.Search,
                    pluralStringResource(R.plurals.lyrics_batch_look_up, toSearch, toSearch),
                )
            }
        }
    }
}

internal enum class LyricsFilter {
    All,
    Found,
    NotFound,
}

internal fun LyricsEntry.matches(filter: LyricsFilter): Boolean =
    when (filter) {
        LyricsFilter.All -> true
        LyricsFilter.Found -> found != null
        LyricsFilter.NotFound -> found == null && outcome?.wasSearched == true
    }
