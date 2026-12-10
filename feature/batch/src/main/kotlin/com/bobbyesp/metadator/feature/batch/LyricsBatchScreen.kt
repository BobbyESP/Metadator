/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.bobbyesp.metadator.core.designsystem.blur.blurBehindDialogProperties
import com.bobbyesp.metadator.core.designsystem.blur.blurHalo
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.blur.rememberBlurSource
import com.bobbyesp.metadator.core.designsystem.component.Choice
import com.bobbyesp.metadator.core.designsystem.component.ConnectedChoices
import com.bobbyesp.metadator.core.designsystem.component.LabelChip
import com.bobbyesp.metadator.core.designsystem.component.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.component.RadioItem
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.SwitchItem
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.component.sidesOf
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.lyrics.ExistingLyrics
import com.bobbyesp.metadator.core.domain.lyrics.LyricsEntry
import com.bobbyesp.metadator.core.domain.lyrics.LyricsOutcome
import com.bobbyesp.metadator.core.domain.lyrics.LyricsScope
import com.bobbyesp.metadator.core.domain.lyrics.LyricsSearchProgress
import com.bobbyesp.metadator.core.domain.lyrics.LyricsStatus
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.ArtworkImage
import com.bobbyesp.metadator.core.ui.component.CoverStack
import com.bobbyesp.metadator.core.ui.snackbar.bottomControl
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Finding the lyrics of a selection, in stages: what will be sent, the search, a review of every
 * answer, and the write. Like the batch editor it fills the window it is in, puts what the
 * selection holds beside its songs where there is room, and is built for thousands of songs: the
 * list is lazy, and a row works out its lyrics preview only when opened.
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
    val leave = {
        when {
            finished -> onIntent(LyricsBatchIntent.Dismiss)
            hasUnsaved -> confirmDiscard = true
            else -> onClose()
        }
    }

    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = hasUnsaved || finished,
        onBackCompleted = { leave() },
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
                            enabled = stage != LyricsStage.Saving,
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
                        )
                    } else {
                        LyricsContent(state, layout, onIntent, loadLyrics)
                    }
                }

                // The halo fades on its own rather than travel with the button as it leaves.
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

/** How many songs, and who is asked about them. */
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

/** The one thing to do next: look the songs up, stop, or save what was found. */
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

/** Which songs the review shows. */
private enum class LyricsFilter {
    All,
    Found,
    NotFound,
}

private fun LyricsEntry.matches(filter: LyricsFilter): Boolean =
    when (filter) {
        LyricsFilter.All -> true
        LyricsFilter.Found -> found != null
        LyricsFilter.NotFound -> found == null && outcome?.wasSearched == true
    }

/** The songs, and beside them, or above them on a phone, where the search stands. */
@Composable
private fun LyricsContent(
    state: LyricsBatchState,
    layout: BatchLayout,
    onIntent: (LyricsBatchIntent) -> Unit,
    loadLyrics: suspend (Int) -> String?,
) {
    val stage = state.stage
    val reviewing = stage == LyricsStage.Review || stage == LyricsStage.Saving
    var filter by rememberSaveable { mutableStateOf(LyricsFilter.All) }
    var expanded by rememberSaveable { mutableStateOf<Int?>(null) }
    val search = if (stage == LyricsStage.Setup) state.plan else state.search
    val shown =
        remember(search, reviewing, filter) {
            search.entries.withIndex().filter { !reviewing || it.value.matches(filter) }
        }

    BatchColumns(
        layout = layout,
        lead = {
            item(key = "header", contentType = "header") {
                LyricsHeader(
                    state = state,
                    coverSize = if (layout.isTwoColumn) 160.dp else 200.dp,
                    modifier = Modifier.readableWidth().padding(vertical = Spacing.large),
                )
            }
            item(key = "stage", contentType = "stage") {
                val motion = MaterialTheme.motionScheme
                AnimatedContent(
                    targetState = if (reviewing) LyricsStage.Review else stage,
                    transitionSpec = {
                        fadeIn(motion.defaultEffectsSpec()) togetherWith
                            fadeOut(motion.fastEffectsSpec()) using
                            SizeTransform(clip = false) { _, _ -> motion.defaultSpatialSpec() }
                    },
                    modifier = Modifier.readableWidth(),
                    label = "LyricsStageCard",
                ) { shownStage ->
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.medium)) {
                        when (shownStage) {
                            LyricsStage.Setup -> SetupCard(state, onIntent)
                            LyricsStage.Searching -> SearchCard(state.search)
                            else ->
                                ReviewCard(
                                    search = state.search,
                                    filter = filter,
                                    onFilter = { filter = it },
                                )
                        }
                    }
                }
            }
        },
        main = {
            songs(
                state = state,
                shown = shown,
                reviewing = reviewing,
                expanded = expanded,
                onExpand = { expanded = if (expanded == it) null else it },
                onIntent = onIntent,
                loadLyrics = loadLyrics,
            )
        },
    )
}

/** The covers of the selection, and the lyrics its songs have now. */
@Composable
private fun LyricsHeader(state: LyricsBatchState, coverSize: Dp, modifier: Modifier) {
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
            if (overview.synced > 0) {
                LabelChip(
                    "${stringResource(R.string.lyrics_kind_synced)} · ${overview.synced}",
                    Icons.Rounded.Sync,
                )
            }
            if (overview.plain > 0) {
                LabelChip(
                    "${stringResource(R.string.lyrics_kind_plain)} · ${overview.plain}",
                    Icons.Rounded.Lyrics,
                )
            }
            if (overview.none > 0) {
                LabelChip(
                    "${stringResource(R.string.lyrics_kind_none)} · ${overview.none}",
                    Icons.Rounded.MusicOff,
                )
            }
        }
    }
}

private val LyricsScope.title: Int
    get() =
        when (this) {
            LyricsScope.WithoutLyrics -> R.string.lyrics_scope_without_lyrics
            LyricsScope.WithoutSynced -> R.string.lyrics_scope_without_synced
            LyricsScope.All -> R.string.lyrics_scope_all
        }

private val LyricsScope.description: Int
    get() =
        when (this) {
            LyricsScope.WithoutLyrics -> R.string.lyrics_scope_without_lyrics_description
            LyricsScope.WithoutSynced -> R.string.lyrics_scope_without_synced_description
            LyricsScope.All -> R.string.lyrics_scope_all_description
        }

/** What will be sent, and which songs it will be sent for. */
@Composable
private fun SetupCard(state: LyricsBatchState, onIntent: (LyricsBatchIntent) -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(Spacing.large),
            horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
        ) {
            Icon(Icons.Rounded.Shield, contentDescription = null)
            Text(
                stringResource(R.string.lyrics_batch_privacy, state.provider),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    SectionHeader(stringResource(R.string.lyrics_scope_title))
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        LyricsScope.entries.forEachIndexed { index, scope ->
            RadioItem(
                title = stringResource(scope.title),
                supportingText = stringResource(scope.description),
                selected = state.scope == scope,
                onClick = { onIntent(LyricsBatchIntent.SetScope(scope)) },
                shapes = GroupShapes.listItemShapes(index, LyricsScope.entries.size),
            )
        }
    }
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = state.scope == LyricsScope.All,
        enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
        exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
    ) {
        SwitchItem(
            title = stringResource(R.string.lyrics_batch_replace_synced),
            supportingText = stringResource(R.string.lyrics_batch_replace_synced_description),
            icon = Icons.Rounded.Sync,
            checked = state.replaceSynced,
            onCheckedChange = { onIntent(LyricsBatchIntent.SetReplaceSynced(it)) },
        )
    }
    val missingInfo = remember(state.targets) { state.targets.count { it.query == null } }
    if (missingInfo > 0) {
        Notice(pluralStringResource(R.plurals.lyrics_batch_missing_info, missingInfo, missingInfo))
    }
}

/** How far the search is, and what it found so far. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchCard(search: LyricsSearchProgress) {
    Surface(
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(Spacing.large),
            verticalArrangement = Arrangement.spacedBy(Spacing.medium),
        ) {
            Text(
                stringResource(R.string.lyrics_batch_progress, search.searched, search.toSearch),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            LinearWavyProgressIndicator(
                progress = { search.fraction },
                modifier = Modifier.fillMaxWidth(),
            )
            Counts(search)
        }
    }
}

/** What the search found, and which songs the list shows. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReviewCard(
    search: LyricsSearchProgress,
    filter: LyricsFilter,
    onFilter: (LyricsFilter) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(Spacing.large),
            verticalArrangement = Arrangement.spacedBy(Spacing.medium),
        ) {
            Text(
                pluralStringResource(
                    R.plurals.lyrics_batch_found,
                    search.toSearch,
                    search.foundCount,
                    search.toSearch,
                ),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            Counts(search)
        }
    }
    ConnectedChoices(
        choices =
            listOf(
                Choice(
                    LyricsFilter.All,
                    stringResource(R.string.batch_filter_all),
                    Icons.Rounded.DoneAll,
                ),
                Choice(
                    LyricsFilter.Found,
                    stringResource(R.string.lyrics_filter_found),
                    Icons.Rounded.CheckCircle,
                ),
                Choice(
                    LyricsFilter.NotFound,
                    stringResource(R.string.lyrics_filter_rest),
                    Icons.Rounded.SearchOff,
                ),
            ),
        selected = filter,
        onSelect = onFilter,
        fill = true,
    )
    if (search.entries.any { it.outcome == LyricsOutcome.NotSearched }) {
        Notice(stringResource(R.string.lyrics_batch_stopped))
    }
}

/** What the songs looked up so far came to: synced, plain, nothing, or no answer. */
@Composable
private fun Counts(search: LyricsSearchProgress) {
    val counts =
        remember(search) {
            var synced = 0
            var plain = 0
            var same = 0
            var missing = 0
            var failed = 0
            search.entries.forEach {
                when (it.outcome) {
                    LyricsOutcome.FoundSynced -> synced++
                    LyricsOutcome.FoundPlain -> plain++
                    LyricsOutcome.Unchanged -> same++
                    LyricsOutcome.NotFound,
                    LyricsOutcome.Instrumental,
                    LyricsOutcome.KeptSynced -> missing++
                    LyricsOutcome.Offline,
                    is LyricsOutcome.Failed -> failed++
                    else -> Unit
                }
            }
            listOf(synced, plain, same, missing, failed)
        }
    val (synced, plain, same, missing, failed) = counts
    if (counts.sum() == 0) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
        verticalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        if (synced > 0) {
            LabelChip(
                "${stringResource(R.string.lyrics_kind_synced)} · $synced",
                Icons.Rounded.Sync,
            )
        }
        if (plain > 0) {
            LabelChip(
                "${stringResource(R.string.lyrics_kind_plain)} · $plain",
                Icons.Rounded.Lyrics,
            )
        }
        if (same > 0) {
            LabelChip(
                "${stringResource(R.string.lyrics_count_same)} · $same",
                Icons.Rounded.Check,
            )
        }
        if (missing > 0) {
            LabelChip(
                "${stringResource(R.string.lyrics_count_not_found)} · $missing",
                Icons.Rounded.SearchOff,
            )
        }
        if (failed > 0) {
            LabelChip(
                "${stringResource(R.string.lyrics_status_failed)} · $failed",
                Icons.Rounded.CloudOff,
            )
        }
    }
}

@Composable
private fun Notice(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = Spacing.large),
    )
}

private fun LazyListScope.songs(
    state: LyricsBatchState,
    shown: List<IndexedValue<LyricsEntry>>,
    reviewing: Boolean,
    expanded: Int?,
    onExpand: (Int) -> Unit,
    onIntent: (LyricsBatchIntent) -> Unit,
    loadLyrics: suspend (Int) -> String?,
) {
    item(key = "songs-header", contentType = "header-text") {
        val search = state.search
        SectionHeader(
            pluralStringResource(R.plurals.batch_review_songs, shown.size, shown.size),
            Modifier.readableWidth(),
            trailing =
                if (reviewing && search.foundCount > 0) {
                    {
                        val all = state.chosen.size == search.foundCount
                        TextButton(
                            onClick = { onIntent(LyricsBatchIntent.SetAllChosen(!all)) },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text(
                                stringResource(
                                    if (all) R.string.lyrics_batch_select_none
                                    else CoreUiR.string.select_all
                                )
                            )
                        }
                    }
                } else null,
        )
    }
    itemsIndexed(
        shown,
        key = { _, (index, entry) ->
            ItemKey.of("lyrics-song", index.toString(), entry.target.item.ref.uri)
        },
        contentType = { _, _ -> "song" },
    ) { position, (index, entry) ->
        SongRow(
            index = index,
            entry = entry,
            position = position,
            count = shown.size,
            checked = if (reviewing && entry.found != null) index in state.chosen else null,
            expanded = expanded == index,
            onExpand = { onExpand(index) },
            onToggle = { onIntent(LyricsBatchIntent.ToggleChosen(index)) },
            loadLyrics = loadLyrics,
            modifier =
                Modifier.readableWidth()
                    .padding(bottom = ListItemDefaults.SegmentedGap)
                    .animateItem(),
        )
    }
}

/**
 * One song. A song with lyrics found opens to show their first lines, and while reviewing has a
 * checkbox to save them or not; any other shows what happened to it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SongRow(
    index: Int,
    entry: LyricsEntry,
    position: Int,
    count: Int,
    checked: Boolean?,
    expanded: Boolean,
    onExpand: () -> Unit,
    onToggle: () -> Unit,
    loadLyrics: suspend (Int) -> String?,
    modifier: Modifier = Modifier,
) {
    val found = entry.found
    val replaces = found != null && entry.target.hasLyrics
    val status =
        listOfNotNull(
                entry.target.artist,
                statusText(entry),
                stringResource(R.string.lyrics_status_replaces).takeIf { replaces },
            )
            .joinToString(" · ")
    val leading: @Composable () -> Unit = {
        ArtworkImage(
            entry.target.artwork?.uri,
            null,
            Modifier.size(SongArtSize),
            MaterialTheme.shapes.small,
        )
    }
    val trailing: @Composable () -> Unit = {
        if (checked != null) Checkbox(checked = checked, onCheckedChange = { onToggle() })
        else StatusIcon(entry.status)
    }
    val headline: @Composable () -> Unit = {
        Text(
            entry.target.title,
            style = MaterialTheme.typography.bodyLargeEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (found == null) {
        ListItem(
            modifier = modifier.clip(GroupShapes.itemShape(position, count)),
            leadingContent = leading,
            trailingContent = trailing,
            supportingContent = { Text(status, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            colors =
                ListItemDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
            content = headline,
        )
        return
    }
    SegmentedListItem(
        onClick = onExpand,
        shapes = GroupShapes.listItemShapes(position, count),
        modifier = modifier,
        // Open, the cover and the checkbox stay by the title rather than float down the lyrics.
        verticalAlignment = if (expanded) Alignment.Top else Alignment.CenterVertically,
        colors =
            ListItemDefaults.segmentedColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
        leadingContent = leading,
        trailingContent = trailing,
        supportingContent = {
            Column(
                Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
                verticalArrangement = Arrangement.spacedBy(Spacing.small),
            ) {
                Text(
                    status,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (expanded) LyricsPreview(index, loadLyrics)
            }
        },
        content = headline,
    )
}

/**
 * The first lines of the lyrics found, as a player would show them, without their timing. They are
 * read from disk when the row opens: the search keeps no song's lyrics in memory.
 */
@Composable
private fun LyricsPreview(index: Int, loadLyrics: suspend (Int) -> String?) {
    val lines by
        produceState<List<String>?>(initialValue = null, index) {
            value =
                withContext(Dispatchers.Default) {
                    val text = loadLyrics(index).orEmpty()
                    when (val parsed = SongLyrics.parse(text)) {
                            is SongLyrics.Synced -> parsed.lines.asSequence().map { it.text }
                            is SongLyrics.Plain -> parsed.text.lineSequence()
                            null -> emptySequence()
                        }
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .take(PreviewLines + 1)
                        .toList()
                }
        }
    val shown = lines ?: return
    Text(
        (shown.take(PreviewLines) + listOfNotNull("…".takeIf { shown.size > PreviewLines }))
            .joinToString("\n"),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private const val PreviewLines = 6

@Composable
private fun StatusIcon(status: LyricsStatus) {
    val colors = MaterialTheme.colorScheme
    when (status) {
        LyricsStatus.Searching -> CircularWavyProgressIndicator(modifier = Modifier.size(24.dp))
        LyricsStatus.Waiting -> StatusGlyph(Icons.Rounded.Schedule, colors.onSurfaceVariant)
        is LyricsStatus.Done ->
            when (status.outcome) {
                is LyricsOutcome.Found -> StatusGlyph(Icons.Rounded.CheckCircle, colors.primary)
                LyricsOutcome.Unchanged -> StatusGlyph(Icons.Rounded.Check, colors.onSurfaceVariant)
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
                    LyricsOutcome.FoundSynced -> R.string.lyrics_status_synced
                    LyricsOutcome.FoundPlain -> R.string.lyrics_status_plain
                    LyricsOutcome.Unchanged -> R.string.lyrics_status_same
                    LyricsOutcome.Instrumental -> R.string.lyrics_status_instrumental
                    LyricsOutcome.KeptSynced -> R.string.lyrics_status_kept_synced
                    LyricsOutcome.NotFound -> R.string.lyrics_status_not_found
                    LyricsOutcome.Offline -> R.string.lyrics_status_offline
                    is LyricsOutcome.Failed -> R.string.lyrics_status_failed
                    LyricsOutcome.HasLyrics ->
                        if (entry.target.existing == ExistingLyrics.Synced) {
                            R.string.lyrics_status_has_synced
                        } else {
                            R.string.lyrics_status_has_lyrics
                        }
                    LyricsOutcome.MissingInfo -> R.string.lyrics_status_missing_info
                    LyricsOutcome.NotSearched -> R.string.lyrics_status_not_searched
                }
        }
    )
